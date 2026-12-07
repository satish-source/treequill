import { useEffect, useRef, useState } from 'react';

interface CameraProofPickerProps {
  inputId: string;
  selectedFile: File | null;
  onSelectFile: (file: File | null) => void;
}

export function CameraProofPicker({ inputId, selectedFile, onSelectFile }: CameraProofPickerProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const nativeCameraInputRef = useRef<HTMLInputElement | null>(null);

  const [cameraOpen, setCameraOpen] = useState(false);
  const [startingCamera, setStartingCamera] = useState(false);
  const [facingMode, setFacingMode] = useState<'environment' | 'user'>('environment');
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);

  useEffect(() => {
    if (!selectedFile) {
      setPreviewUrl(null);
      return;
    }
    const url = URL.createObjectURL(selectedFile);
    setPreviewUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [selectedFile]);

  function stopStream() {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
  }

  useEffect(() => {
    return () => stopStream();
  }, []);

  async function startCamera(nextFacing: 'environment' | 'user' = facingMode) {
    setCameraError(null);
    if (!navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== 'function') {
      setCameraError('Live browser camera is not available here. Use "Open phone camera" or pick a photo file below.');
      return;
    }

    stopStream();
    setStartingCamera(true);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: { ideal: nextFacing },
          width: { ideal: 1280 },
          height: { ideal: 960 }
        },
        audio: false
      });
      streamRef.current = stream;
      setCameraOpen(true);
      requestAnimationFrame(() => {
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          videoRef.current.play().catch(() => {});
        }
      });
    } catch {
      setCameraOpen(false);
      setCameraError('Could not access camera permission. Allow camera access in your browser, or use "Open phone camera" / file upload.');
    } finally {
      setStartingCamera(false);
    }
  }

  function handleCaptureFrame() {
    const video = videoRef.current;
    if (!video || !video.videoWidth || !video.videoHeight) {
      setCameraError('Camera is still warming up. Wait one second and click capture again.');
      return;
    }

    const canvas = document.createElement('canvas');
    const maxDim = 1600;
    const scale = Math.min(1, maxDim / Math.max(video.videoWidth, video.videoHeight));
    canvas.width = Math.max(1, Math.round(video.videoWidth * scale));
    canvas.height = Math.max(1, Math.round(video.videoHeight * scale));

    const ctx = canvas.getContext('2d');
    if (!ctx) {
      setCameraError('Could not capture frame from camera.');
      return;
    }
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);

    canvas.toBlob(
      (blob) => {
        if (!blob) {
          setCameraError('Failed to save captured image.');
          return;
        }
        const captured = new File([blob], `treequill-proof-${Date.now()}.jpg`, {
          type: 'image/jpeg'
        });
        onSelectFile(captured);
        stopStream();
        setCameraOpen(false);
        setCameraError(null);
      },
      'image/jpeg',
      0.9
    );
  }

  function handleFlipCamera() {
    const next = facingMode === 'environment' ? 'user' : 'environment';
    setFacingMode(next);
    startCamera(next);
  }

  return (
    <div className="space-y-2.5">
      <div className="flex flex-wrap items-center gap-2">
        <button
          type="button"
          onClick={() => (cameraOpen ? (stopStream(), setCameraOpen(false)) : startCamera(facingMode))}
          disabled={startingCamera}
          className="inline-flex items-center gap-1.5 rounded-md bg-[#163020] dark:bg-[#52b788] px-3 py-1.5 text-xs font-semibold text-white dark:text-[#0f1a13] hover:opacity-90 disabled:opacity-50"
        >
          {startingCamera ? 'Opening camera...' : cameraOpen ? 'Close camera' : 'Take photo with camera'}
        </button>

        <button
          type="button"
          onClick={() => nativeCameraInputRef.current?.click()}
          className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-1.5 text-xs font-semibold text-[var(--text-primary)] hover:bg-[var(--bg-subtle)]"
        >
          Open phone camera
        </button>

        <input
          ref={nativeCameraInputRef}
          type="file"
          accept="image/*"
          capture="environment"
          aria-label="Open device rear camera"
          onChange={(e) => {
            onSelectFile(e.target.files?.[0] || null);
            e.target.value = '';
          }}
          className="hidden"
        />
      </div>

      {cameraError && (
        <p role="alert" className="text-xs text-amber-800 dark:text-amber-300">
          {cameraError}
        </p>
      )}

      {cameraOpen && (
        <div className="rounded-lg border border-[#2E6F40]/50 bg-black p-2.5 space-y-2">
          <video
            ref={videoRef}
            autoPlay
            playsInline
            muted
            className="w-full max-h-64 rounded object-cover bg-black"
          />
          <div className="flex flex-wrap items-center justify-between gap-2">
            <button
              type="button"
              onClick={handleCaptureFrame}
              className="rounded-md bg-[#74C69D] px-4 py-1.5 text-xs font-bold text-[#0f1a13] hover:opacity-90"
            >
              Click photo &amp; attach proof
            </button>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={handleFlipCamera}
                className="rounded-md border border-white/30 px-2.5 py-1 text-[11px] font-medium text-white hover:bg-white/10"
              >
                Flip camera
              </button>
              <button
                type="button"
                onClick={() => {
                  stopStream();
                  setCameraOpen(false);
                }}
                className="rounded-md border border-white/30 px-2.5 py-1 text-[11px] font-medium text-white hover:bg-white/10"
              >
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}

      {previewUrl && (
        <div className="flex items-center justify-between gap-3 rounded-md border border-[#2E6F40]/35 bg-[var(--bg-page)] p-2">
          <div className="flex items-center gap-2.5 min-w-0">
            <img
              src={previewUrl}
              alt="Captured planting proof preview"
              className="h-14 w-20 shrink-0 rounded object-cover"
            />
            <div className="min-w-0">
              <p className="text-xs font-semibold text-[#2E6F40] dark:text-[#74C69D]">
                Ready to upload on save
              </p>
              <p className="text-[11px] text-[var(--text-secondary)] truncate">{selectedFile?.name}</p>
            </div>
          </div>
          <button
            type="button"
            onClick={() => onSelectFile(null)}
            className="shrink-0 rounded border border-[var(--border-color)] px-2 py-1 text-[11px] font-medium text-[var(--text-secondary)] hover:bg-[var(--bg-subtle)]"
          >
            Retake
          </button>
        </div>
      )}

      <div>
        <span className="block text-[11px] text-[var(--text-secondary)] mb-1">
          Or choose existing gallery image (JPEG/PNG/WebP):
        </span>
        <input
          id={inputId}
          type="file"
          accept="image/jpeg,image/png,image/webp"
          onChange={(e) => onSelectFile(e.target.files?.[0] || null)}
          className="block w-full text-xs text-[var(--text-secondary)]"
        />
      </div>
    </div>
  );
}
