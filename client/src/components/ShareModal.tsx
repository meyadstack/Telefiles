import { useEffect, useRef, useState } from 'react';
import { Check, Copy, Loader2, Search, Send, Share2, X } from 'lucide-react';
import { toast } from 'sonner';
import type { FileItem, TelegramChatTarget } from '../../../shared/types';
import { telegramDrive } from '../lib/telegramDrive';
import { animateModalIn } from '../lib/motion';

interface ShareModalProps {
  targetType: 'file' | 'folder';
  targetId: string;
  targetName: string;
  singleFile?: FileItem;
  onClose: () => void;
}

export function ShareModal({ targetType, targetId, targetName, singleFile, onClose }: ShareModalProps) {
  const [chats, setChats] = useState<TelegramChatTarget[]>([]);
  const [loading, setLoading] = useState(true);
  const [sendingTo, setSendingTo] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [copiedLink, setCopiedLink] = useState(false);

  const backdropRef = useRef<HTMLDivElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const ctx = animateModalIn(backdropRef.current, panelRef.current);
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => {
      ctx?.revert();
      window.removeEventListener('keydown', onKey);
    };
  }, [onClose]);

  useEffect(() => {
    telegramDrive
      .listTelegramChats()
      .then(setChats)
      .catch(() => setChats([]))
      .finally(() => setLoading(false));
  }, []);

  const targetFiles = singleFile ? [singleFile] : telegramDrive.getFilesInFolderSubtree(targetId);
  const filteredChats = query.trim()
    ? chats.filter((c) => c.title.toLowerCase().includes(query.trim().toLowerCase()))
    : chats;

  async function handleForward(chat: TelegramChatTarget) {
    if (targetFiles.length === 0) {
      toast.error('This folder has no files to share yet.');
      return;
    }
    setSendingTo(chat.id);
    try {
      await telegramDrive.forwardFilesToChat(
        chat.id,
        targetFiles.map((f) => f.telegramMessageId),
      );
      toast.success(
        targetFiles.length === 1
          ? `Sent "${targetName}" to ${chat.title}`
          : `Sent ${targetFiles.length} files from "${targetName}" to ${chat.title}`,
      );
      onClose();
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to send via Telegram');
    } finally {
      setSendingTo(null);
    }
  }

  async function handleCopyTelegramLink() {
    if (!singleFile) return;
    const link = telegramDrive.getTelegramMessageLink(singleFile.telegramMessageId);
    try {
      await navigator.clipboard.writeText(link);
      setCopiedLink(true);
      toast.success('Telegram message link copied');
      setTimeout(() => setCopiedLink(false), 1800);
    } catch {
      toast.error('Could not copy link');
    }
  }

  async function handleNativeShare() {
    if (!singleFile || !navigator.share) return;
    try {
      const blob = await telegramDrive.downloadFileBlob(singleFile);
      const nativeFile = new File([blob], singleFile.name, { type: singleFile.mimeType });
      if (navigator.canShare && navigator.canShare({ files: [nativeFile] })) {
        await navigator.share({ title: singleFile.name, files: [nativeFile] });
      } else {
        await navigator.share({
          title: singleFile.name,
          url: telegramDrive.getTelegramMessageLink(singleFile.telegramMessageId),
        });
      }
    } catch {
      // user cancelled
    }
  }

  return (
    <div
      ref={backdropRef}
      className="fixed inset-0 z-50 bg-slate-900/40 flex items-center justify-center p-4"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
    >
      <div
        ref={panelRef}
        className="w-full max-w-md rounded-xl border border-slate-200 bg-white shadow-[0_20px_50px_rgba(15,23,42,0.18)] overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="px-5 py-3.5 border-b border-slate-200 flex items-center justify-between">
          <div className="flex items-center gap-2 min-w-0">
            <Share2 className="w-4 h-4 text-sky-600 shrink-0" />
            <h2 className="text-sm font-semibold text-slate-900 truncate">Share "{targetName}"</h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="p-1 rounded-md text-slate-400 hover:text-slate-700 hover:bg-slate-100 cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-5 space-y-4">
          <p className="text-xs text-slate-600">
            Send directly via Telegram to any contact, group, or Saved Messages — zero external server needed.
          </p>

          {singleFile && (
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={handleCopyTelegramLink}
                className="btn-press flex-1 inline-flex items-center justify-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 hover:bg-slate-100 px-3 py-2 text-xs font-medium text-slate-700 cursor-pointer"
              >
                {copiedLink ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
                {copiedLink ? 'Link Copied' : 'Copy Telegram Link'}
              </button>
              {typeof navigator !== 'undefined' && typeof navigator.share === 'function' && (
                <button
                  type="button"
                  onClick={handleNativeShare}
                  className="btn-press inline-flex items-center justify-center gap-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 px-3 py-2 text-xs font-medium text-slate-700 cursor-pointer"
                >
                  <Share2 className="w-3.5 h-3.5 text-sky-600" />
                  OS Share
                </button>
              )}
            </div>
          )}

          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search Telegram chats..."
              className="w-full rounded-lg border border-slate-200 bg-slate-50 pl-9 pr-3 py-2 text-xs text-slate-900 focus:bg-white focus:border-sky-600 focus:outline-none"
            />
          </div>

          <div className="max-h-60 overflow-y-auto divide-y divide-slate-100 rounded-lg border border-slate-200">
            {loading ? (
              <div className="py-8 flex items-center justify-center gap-2 text-xs text-slate-500">
                <Loader2 className="w-4 h-4 animate-spin text-sky-600" />
                Loading Telegram chats...
              </div>
            ) : filteredChats.length === 0 ? (
              <p className="py-6 text-center text-xs text-slate-400">No Telegram chats found.</p>
            ) : (
              filteredChats.map((chat) => (
                <div key={chat.id} className="px-3 py-2.5 flex items-center justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-xs font-medium text-slate-900 truncate">{chat.title}</p>
                    <p className="text-[11px] text-slate-500 truncate">{chat.subtitle}</p>
                  </div>
                  <button
                    type="button"
                    disabled={sendingTo !== null}
                    onClick={() => void handleForward(chat)}
                    className="btn-press inline-flex items-center gap-1 rounded-md bg-sky-600 hover:bg-sky-700 disabled:opacity-50 px-2.5 py-1.5 text-xs font-medium text-white cursor-pointer shrink-0"
                  >
                    {sendingTo === chat.id ? (
                      <Loader2 className="w-3.5 h-3.5 animate-spin" />
                    ) : (
                      <Send className="w-3 h-3" />
                    )}
                    Send
                  </button>
                </div>
              ))
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
