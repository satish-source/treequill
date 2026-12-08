import { UserFacingError } from './errors';
import { getSupabaseClient, type PlantingPhotoRow } from './supabase';

const ALLOWED_MIME_TYPES = new Set([
  'image/jpeg',
  'image/jpg',
  'image/png',
  'image/webp',
  'image/avif',
  'image/heic',
  'image/heif'
]);
const ALLOWED_EXTENSIONS = /\.(jpe?g|png|webp|avif|heic|heif)$/i;
const MAX_INPUT_BYTES = 20 * 1024 * 1024;
const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
const MAX_DIMENSION = 1600;

export function validateImageFile(file: File): string | null {
  const mime = (file.type || '').toLowerCase();
  if (!ALLOWED_MIME_TYPES.has(mime) && !(mime === '' && ALLOWED_EXTENSIONS.test(file.name))) {
    return 'Only JPEG, PNG, WebP, or camera image formats are allowed.';
  }
  if (file.size <= 0) {
    return 'Selected photo is empty. Please capture or choose another photo.';
  }
  if (file.size > MAX_INPUT_BYTES) {
    return 'Selected photo file is too large (max 20 MB before automatic compression).';
  }
  return null;
}

function decodeViaImageElement(file: File): Promise<{ width: number; height: number; draw: (ctx: CanvasRenderingContext2D, w: number, h: number) => void }> {
  return new Promise((resolve, reject) => {
    const objectUrl = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      const width = img.naturalWidth || img.width;
      const height = img.naturalHeight || img.height;
      resolve({
        width,
        height,
        draw: (ctx, w, h) => {
          ctx.drawImage(img, 0, 0, w, h);
          URL.revokeObjectURL(objectUrl);
        }
      });
    };
    img.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      reject(new Error('Image element decode failed'));
    };
    img.src = objectUrl;
  });
}

function encodeCanvasBlob(canvas: HTMLCanvasElement, mime: string, quality?: number): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (result) => {
        if (!result) reject(new UserFacingError('Failed to encode photo in this browser. Try a JPEG or PNG photo.'));
        else resolve(result);
      },
      mime,
      quality
    );
  });
}

/**
 * Re-encodes images client-side on an HTML canvas to strip EXIF metadata (including raw phone GPS)
 * and cap dimensions at 1600px before uploading to Supabase Storage.
 */
export async function sanitizeImageForUpload(file: File): Promise<{ blob: Blob; mimeType: string; ext: string }> {
  const err = validateImageFile(file);
  if (err) throw new UserFacingError(err);

  let width = 0;
  let height = 0;
  let drawSource: ((ctx: CanvasRenderingContext2D, w: number, h: number) => void) | null = null;

  try {
    const bitmap = await createImageBitmap(file);
    width = bitmap.width;
    height = bitmap.height;
    drawSource = (ctx, w, h) => {
      ctx.drawImage(bitmap, 0, 0, w, h);
      bitmap.close();
    };
  } catch {
    try {
      const decoded = await decodeViaImageElement(file);
      width = decoded.width;
      height = decoded.height;
      drawSource = decoded.draw;
    } catch {
      throw new UserFacingError(
        'Could not decode this photo format in your browser. Use the in-app camera button or a JPEG/PNG/WebP image.'
      );
    }
  }

  if (!width || !height || !drawSource) {
    throw new UserFacingError('Selected photo has invalid dimensions.');
  }

  const scale = Math.min(1, MAX_DIMENSION / Math.max(width, height));
  const targetWidth = Math.max(1, Math.round(width * scale));
  const targetHeight = Math.max(1, Math.round(height * scale));

  const canvas = document.createElement('canvas');
  canvas.width = targetWidth;
  canvas.height = targetHeight;
  const ctx = canvas.getContext('2d');
  if (!ctx) {
    throw new UserFacingError('Could not initialize image processor in this browser.');
  }
  drawSource(ctx, targetWidth, targetHeight);

  const isPng = file.type.toLowerCase() === 'image/png' || /\.png$/i.test(file.name);
  let targetMime: 'image/png' | 'image/webp' | 'image/jpeg' = isPng ? 'image/png' : 'image/webp';
  let blob = await encodeCanvasBlob(canvas, targetMime, 0.86);

  // Some mobile WebViews/browsers silently fall back to huge uncompressed PNG when WebP encoding isn't supported.
  if (targetMime === 'image/webp' && blob.type && blob.type !== 'image/webp') {
    targetMime = 'image/jpeg';
    blob = await encodeCanvasBlob(canvas, targetMime, 0.86);
  }

  if (blob.size > MAX_UPLOAD_BYTES) {
    if (targetMime === 'image/png') {
      targetMime = 'image/jpeg';
      blob = await encodeCanvasBlob(canvas, 'image/jpeg', 0.82);
    } else {
      blob = await encodeCanvasBlob(canvas, targetMime, 0.7);
    }
  }

  if (blob.size > MAX_UPLOAD_BYTES) {
    throw new UserFacingError('Processed image still exceeds 5 MB limit.');
  }

  const outputMime =
    blob.type === 'image/png' || blob.type === 'image/jpeg' || blob.type === 'image/webp'
      ? blob.type
      : targetMime;
  const ext = outputMime === 'image/png' ? 'png' : outputMime === 'image/jpeg' ? 'jpg' : 'webp';

  return { blob, mimeType: outputMime, ext };
}

/**
 * Generates short-lived signed URLs for private `planting-photos` thumbnails.
 */
export async function signPlantingPhotoUrls(
  photos: PlantingPhotoRow[]
): Promise<Record<string, string>> {
  if (photos.length === 0) return {};
  const paths = photos.map((p) => p.storage_path);
  const { data, error } = await getSupabaseClient()
    .storage.from('planting-photos')
    .createSignedUrls(paths, 3600);

  if (error || !data) return {};

  const urlsByPath: Record<string, string> = {};
  for (let i = 0; i < data.length; i++) {
    const entry = data[i];
    const orig = photos[i];
    if (entry?.signedUrl && orig) {
      urlsByPath[orig.storage_path] = entry.signedUrl;
    }
  }
  return urlsByPath;
}

/**
 * Removes both the storage object and DB metadata row for a planting photo.
 */
export async function deletePlantingPhoto(photo: PlantingPhotoRow): Promise<void> {
  const supabase = getSupabaseClient();
  const { error: dbErr } = await supabase.from('planting_photos').delete().eq('id', photo.id);
  if (dbErr) throw dbErr;
  await supabase.storage.from('planting-photos').remove([photo.storage_path]);
}
