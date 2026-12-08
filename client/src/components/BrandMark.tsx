import {
  File as FileIcon,
  FileArchive,
  FileAudio,
  FileImage,
  FileText,
  FileVideo,
} from 'lucide-react';
import type { MediaKind } from '../../../shared/types';

export function BrandMark({ className = 'w-8 h-8' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 36 36"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
      aria-hidden="true"
    >
      <rect width="36" height="36" rx="9" fill="#0284C7" />
      <path
        d="M9.5 18.2L25.4 11.4C26.2 11.05 26.95 11.78 26.64 12.6L21.95 25.05C21.66 25.82 20.68 25.97 20.17 25.32L16.72 20.92L13.1 22.85C12.56 23.14 11.91 22.75 11.91 22.14V19.65L21.4 14.3L14.5 18.9L9.82 19.62C9.04 19.74 8.78 18.51 9.5 18.2Z"
        fill="white"
      />
    </svg>
  );
}

export function FileTypeIcon({
  kind,
  className = 'w-5 h-5',
}: {
  kind: MediaKind;
  className?: string;
}) {
  switch (kind) {
    case 'image':
      return <FileImage className={`${className} text-sky-600`} />;
    case 'video':
      return <FileVideo className={`${className} text-indigo-600`} />;
    case 'audio':
      return <FileAudio className={`${className} text-emerald-600`} />;
    case 'document':
      return <FileText className={`${className} text-amber-600`} />;
    case 'archive':
      return <FileArchive className={`${className} text-slate-600`} />;
    default:
      return <FileIcon className={`${className} text-slate-500`} />;
  }
}
