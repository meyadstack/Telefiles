import { useEffect, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, Download, Loader2, Share2, X } from 'lucide-react';
import type { FileItem } from '../../../shared/types';
import { telegramDrive } from '../lib/telegramDrive';
import { formatBytes, formatDate } from '../lib/format';
import { animateModalIn } from '../lib/motion';
import { FileTypeIcon } from './BrandMark';

interface PreviewModalProps {
  file: FileItem | null;
  items: FileItem[];
  onClose: () => void;
  onSelectFile: (file: FileItem) => void;
  onDownloadFile: (file: FileItem) => void;
  onShareFile?: (file: FileItem) => void;
}

export function PreviewModal({
  file,
  items,
  onClose,
  onSelectFile,
  onDownloadFile,
  onShareFile,
}: PreviewModalProps) {
  const currentIndex = file ? items.findIndex((item) => item.id === file.id) : -1;
  const hasPrev = currentIndex > 0;
  const hasNext = currentIndex >= 0 && currentIndex < items.length - 1;
  const backdropRef = useRef<HTMLDivElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);
  const isOpen = Boolean(file);

  const [mediaUrl, setMediaUrl] = useState<string | null>(null);
  const [loadingPct, setLoadingPct] = useState<number>(0);
  const [loadError, setLoadError] = useState<string | null>(null);

  useEffect(() => {
    if (!isOpen) return;
    const ctx = animateModalIn(backdropRef.current, contentRef.current);
    return () => {
      ctx?.revert();
    };
  }, [isOpen]);

  useEffect(() => {
    if (!file) return;
    function onKeyDown(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        onClose();
      } else if (e.key === 'ArrowLeft' && hasPrev) {
        onSelectFile(items[currentIndex - 1]!);
      } else if (e.key === 'ArrowRight' && hasNext) {
        onSelectFile(items[currentIndex + 1]!);
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [file, items, currentIndex, hasPrev, hasNext, onClose, onSelectFile]);

  useEffect(() => {
    if (!file) return;
    const canPreview =
      file.mediaKind === 'image' ||
      file.mediaKind === 'video' ||
      file.mediaKind === 'audio' ||
      file.mimeType === 'application/pdf';
    if (!canPreview) {
      setMediaUrl(null);
      setLoadError(null);
      return;
    }

    let cancelled = false;
    setMediaUrl(null);
    setLoadingPct(5);
    setLoadError(null);

    telegramDrive
      .getFullMediaObjectUrl(file, (pct) => {
        if (!cancelled) setLoadingPct(pct);
      })
      .then((url) => {
        if (!cancelled) setMediaUrl(url);
      })
      .catch((err) => {
        if (!cancelled) setLoadError(err instanceof Error ? err.message : 'Failed to load media from Telegram');
      });

    return () => {
      cancelled = true;
    };
  }, [file?.id]);

  if (!file) return null;

  const isPdf = file.mimeType === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf');
  const isPreviewable =
    file.mediaKind === 'image' || file.mediaKind === 'video' || file.mediaKind === 'audio' || isPdf;

  return (
    <div
      ref={backdropRef}
      className="fixed inset-0 z-50 bg-slate-950/96 backdrop-blur-sm flex flex-col"
      role="dialog"
      aria-modal="true"
      aria-label={`Preview ${file.name}`}
      onClick={onClose}
    >
      <div
        className="h-14 px-4 sm:px-6 flex items-center justify-between gap-4 border-b border-white/10 bg-slate-950 shrink-0"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="min-w-0">
          <p className="text-sm font-medium text-white truncate">{file.name}</p>
          <p className="text-xs text-slate-400 tabular-nums">
            {formatBytes(file.size)}
            {file.width && file.height ? ` · ${file.width} × ${file.height}` : ''}
            {' · '}
            {formatDate(file.createdAt)}
            {items.length > 1 && currentIndex >= 0 ? ` · ${currentIndex + 1} / ${items.length}` : ''}
          </p>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {onShareFile && (
            <button
              type="button"
              onClick={() => onShareFile(file)}
              className="btn-press inline-flex items-center gap-1.5 rounded-lg border border-white/15 bg-white/10 hover:bg-white/20 px-3 py-1.5 text-sm font-medium text-white cursor-pointer"
            >
              <Share2 className="w-4 h-4" />
              <span className="hidden sm:inline">Share</span>
            </button>
          )}
          <button
            type="button"
            onClick={() => onDownloadFile(file)}
            className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-500 px-3.5 py-1.5 text-sm font-medium text-white cursor-pointer"
          >
            <Download className="w-4 h-4" />
            <span>Download</span>
          </button>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close preview"
            className="btn-press p-2 rounded-lg text-slate-300 hover:text-white hover:bg-white/10 cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>
      </div>

      <div className="relative flex-1 flex items-center justify-center p-4 sm:p-8 overflow-hidden">
        {hasPrev && (
          <button
            type="button"
            aria-label="Previous file"
            onClick={(e) => {
              e.stopPropagation();
              onSelectFile(items[currentIndex - 1]!);
            }}
            className="btn-press absolute left-3 sm:left-6 z-10 p-2.5 rounded-full bg-slate-900/80 hover:bg-slate-800 text-white border border-white/15 cursor-pointer"
          >
            <ChevronLeft className="w-5 h-5" />
          </button>
        )}

        <div
          ref={contentRef}
          className="max-w-full max-h-full flex items-center justify-center"
          onClick={(e) => e.stopPropagation()}
        >
          {isPreviewable && !mediaUrl && !loadError ? (
            <div className="flex flex-col items-center gap-3 text-slate-300">
              <Loader2 className="w-7 h-7 animate-spin text-sky-400" />
              <p className="text-xs tabular-nums">Loading from Telegram ({loadingPct}%)...</p>
            </div>
          ) : loadError ? (
            <div className="rounded-xl bg-slate-900 border border-white/10 p-6 text-center max-w-sm">
              <p className="text-sm text-red-400">{loadError}</p>
            </div>
          ) : file.mediaKind === 'image' && mediaUrl ? (
            <img
              key={file.id}
              src={mediaUrl}
              alt={file.name}
              className="max-w-[90vw] max-h-[80vh] object-contain rounded-lg shadow-2xl"
            />
          ) : file.mediaKind === 'video' && mediaUrl ? (
            <video
              key={file.id}
              src={mediaUrl}
              controls
              autoPlay
              playsInline
              className="max-w-[90vw] max-h-[80vh] rounded-lg shadow-2xl bg-black"
            />
          ) : file.mediaKind === 'audio' && mediaUrl ? (
            <div className="w-full max-w-md rounded-2xl bg-slate-900 border border-white/10 p-8 text-center">
              <div className="w-14 h-14 mx-auto rounded-xl bg-white/10 flex items-center justify-center mb-4">
                <FileTypeIcon kind="audio" className="w-7 h-7" />
              </div>
              <p className="text-sm font-medium text-white mb-4 truncate">{file.name}</p>
              <audio key={file.id} src={mediaUrl} controls className="w-full" />
            </div>
          ) : isPdf && mediaUrl ? (
            <iframe key={file.id} src={mediaUrl} title={file.name} className="w-[88vw] h-[80vh] rounded-lg bg-white" />
          ) : (
            <div className="w-full max-w-sm rounded-2xl bg-slate-900 border border-white/10 p-8 text-center">
              <div className="w-14 h-14 mx-auto rounded-xl bg-white/10 flex items-center justify-center mb-4">
                <FileTypeIcon kind={file.mediaKind} className="w-7 h-7" />
              </div>
              <p className="text-sm font-medium text-white truncate">{file.name}</p>
              <p className="mt-1 text-xs text-slate-400 tabular-nums">
                {file.mimeType} · {formatBytes(file.size)}
              </p>
              <button
                type="button"
                onClick={() => onDownloadFile(file)}
                className="btn-press mt-5 inline-flex items-center gap-2 rounded-lg bg-sky-600 hover:bg-sky-500 px-4 py-2 text-sm font-medium text-white cursor-pointer"
              >
                <Download className="w-4 h-4" />
                Download Original File
              </button>
            </div>
          )}
        </div>

        {hasNext && (
          <button
            type="button"
            aria-label="Next file"
            onClick={(e) => {
              e.stopPropagation();
              onSelectFile(items[currentIndex + 1]!);
            }}
            className="btn-press absolute right-3 sm:right-6 z-10 p-2.5 rounded-full bg-slate-900/80 hover:bg-slate-800 text-white border border-white/15 cursor-pointer"
          >
            <ChevronRight className="w-5 h-5" />
          </button>
        )}
      </div>
    </div>
  );
}
