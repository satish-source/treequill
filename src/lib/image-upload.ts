const ALLOWED_MIME_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
const MAX_DIMENSION = 1600;

export function validateImageFile(file: File): string | null {
  if (!ALLOWED_MIME_TYPES.has(file.type)) {
    return 'Only JPEG, PNG, or WebP images are allowed.';
  }
  if (file.size > MAX_UPLOAD_BYTES) {
    return 'Image file size must be 5 MB or less.';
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

  const bitmap = await createImageBitmap(file);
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

  const blob = await new Promise<Blob>((resolve, reject) => {
    canvas.toBlob(
      (result) => {
        if (!result) reject(new Error('Failed to encode image.'));
        else resolve(result);
      },
      targetMime,
      0.86
    );
  });

  if (blob.size > MAX_UPLOAD_BYTES) {
    throw new Error('Processed image still exceeds 5 MB limit.');
  }

  return { blob, mimeType: targetMime, ext };
}
