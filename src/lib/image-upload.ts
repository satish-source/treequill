import { getSupabaseClient, type PlantingPhotoRow } from './supabase';

const ALLOWED_MIME_TYPES = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
  'image/avif',
  'image/heic',
  'image/heif'
]);
const MAX_INPUT_BYTES = 20 * 1024 * 1024;
const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
const MAX_DIMENSION = 1600;

export function validateImageFile(file: File): string | null {
  if (!ALLOWED_MIME_TYPES.has(file.type)) {
    return 'Only JPEG, PNG, WebP, or camera image formats are allowed.';
  }
  if (file.size > MAX_INPUT_BYTES) {
    return 'Selected photo file is too large (max 20 MB before automatic compression).';
  }
  return null;
}

/**
 * Re-encodes images client-side on an HTML canvas to strip EXIF metadata (including raw phone GPS)
 * and cap dimensions at 1600px before uploading to Supabase Storage.
 */
export async function sanitizeImageForUpload(file: File): Promise<{ blob: Blob; mimeType: string; ext: string }> {
  const err = validateImageFile(file);
  if (err) throw new Error(err);

  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file);
  } catch {
    throw new Error('Could not decode this photo format in your browser. Please use the in-app camera button or a JPEG/PNG/WebP image.');
  }

  const scale = Math.min(1, MAX_DIMENSION / Math.max(bitmap.width, bitmap.height));
  const width = Math.max(1, Math.round(bitmap.width * scale));
  const height = Math.max(1, Math.round(bitmap.height * scale));

  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext('2d');
  if (!ctx) {
    bitmap.close();
    throw new Error('Could not initialize image processor.');
  }
  ctx.drawImage(bitmap, 0, 0, width, height);
  bitmap.close();

  const targetMime = file.type === 'image/png' ? 'image/png' : 'image/webp';
  const ext = targetMime === 'image/png' ? 'png' : 'webp';

  const encode = (quality: number) =>
    new Promise<Blob>((resolve, reject) => {
      canvas.toBlob(
        (result) => {
          if (!result) reject(new Error('Failed to encode image.'));
          else resolve(result);
        },
        targetMime,
        quality
      );
    });

  let blob = await encode(0.86);
  if (blob.size > MAX_UPLOAD_BYTES && targetMime === 'image/webp') {
    blob = await encode(0.7);
  }

  if (blob.size > MAX_UPLOAD_BYTES) {
    throw new Error('Processed image still exceeds 5 MB limit.');
  }

  return { blob, mimeType: targetMime, ext };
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
