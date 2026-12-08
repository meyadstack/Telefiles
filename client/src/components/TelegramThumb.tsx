import { useEffect, useState } from 'react';
import type { FileItem } from '../../../shared/types';
import { telegramDrive } from '../lib/telegramDrive';
import { FileTypeIcon } from './BrandMark';

interface TelegramThumbProps {
  file: FileItem;
  className?: string;
  alt?: string;
}

export function TelegramThumb({ file, className = 'w-full h-full object-cover', alt = '' }: TelegramThumbProps) {
  const [src, setSrc] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    if (file.mediaKind !== 'image') return;
    telegramDrive.getThumbnailObjectUrl(file).then((url) => {
      if (active && url) setSrc(url);
    });
    return () => {
      active = false;
    };
  }, [file.telegramMessageId, file.mediaKind]);

  if (src) {
    return <img src={src} alt={alt} loading="lazy" className={className} />;
  }

  return (
    <div className="w-full h-full flex items-center justify-center bg-slate-100 text-slate-400">
      <FileTypeIcon kind={file.mediaKind} className="w-5 h-5" />
    </div>
  );
}
