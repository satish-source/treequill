import type { PlantingPhotoRow } from '@/lib/supabase';

interface Props {
  photos: PlantingPhotoRow[];
  urlsByPath: Record<string, string>;
  onDelete?: (photo: PlantingPhotoRow) => void;
  deletingId?: string | null;
}

export function PhotoThumbnails({ photos, urlsByPath, onDelete, deletingId = null }: Props) {
  if (photos.length === 0) return null;

  return (
    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
      {photos.map((photo) => {
        const url = urlsByPath[photo.storage_path];
        return (
          <div
            key={photo.id}
            className="group relative overflow-hidden rounded-lg border border-[var(--border-color)] bg-[var(--bg-subtle)]"
          >
            {url ? (
              <a
                href={url}
                target="_blank"
                rel="noopener noreferrer"
                title="Open full-size photo"
                className="block aspect-video w-full overflow-hidden"
              >
                <img
                  src={url}
                  alt={photo.caption || 'Tree planting progress photo'}
                  loading="lazy"
                  className="h-full w-full object-cover transition-transform group-hover:scale-105"
                />
              </a>
            ) : (
              <div className="aspect-video w-full flex items-center justify-center text-[11px] text-[var(--text-secondary)]">
                Loading photo...
              </div>
            )}
            {onDelete && (
              <button
                type="button"
                disabled={deletingId === photo.id}
                onClick={() => onDelete(photo)}
                aria-label="Remove photo"
                className="absolute top-1.5 right-1.5 rounded bg-black/70 px-1.5 py-0.5 text-[10px] font-semibold text-white hover:bg-red-700 disabled:opacity-50"
              >
                {deletingId === photo.id ? '...' : 'Remove'}
              </button>
            )}
          </div>
        );
      })}
    </div>
  );
}
