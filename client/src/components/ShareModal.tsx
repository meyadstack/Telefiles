import { useEffect, useRef, useState } from 'react';
import { Check, Copy, ExternalLink, Link2, Loader2, Trash2, X } from 'lucide-react';
import { toast } from 'sonner';
import type { ShareLinkItem, ShareTargetType } from '../../../shared/types';
import { api } from '../lib/api';
import { animateModalIn } from '../lib/motion';

interface ShareModalProps {
  targetType: ShareTargetType;
  targetId: string;
  targetName: string;
  onClose: () => void;
}

const EXPIRY_OPTIONS: { label: string; hours: number | null }[] = [
  { label: 'Never expires', hours: null },
  { label: '24 hours', hours: 24 },
  { label: '7 days', hours: 24 * 7 },
  { label: '30 days', hours: 24 * 30 },
];

export function ShareModal({ targetType, targetId, targetName, onClose }: ShareModalProps) {
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [share, setShare] = useState<ShareLinkItem | null>(null);
  const [selectedHours, setSelectedHours] = useState<number | null>(null);
  const [copied, setCopied] = useState(false);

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
    setLoading(true);
    api.shares
      .getForTarget(targetType, targetId)
      .then((res) => setShare(res.share))
      .catch(() => setShare(null))
      .finally(() => setLoading(false));
  }, [targetType, targetId]);

  const shareUrl = share ? `${window.location.origin}/s/${share.token}` : '';

  async function handleCreateOrUpdate() {
    setBusy(true);
    try {
      const res = await api.shares.create(targetType, targetId, selectedHours);
      setShare(res.share);
      toast.success('Share link ready');
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to create share link');
    } finally {
      setBusy(false);
    }
  }

  async function handleRevoke() {
    if (!share) return;
    setBusy(true);
    try {
      await api.shares.remove(share.id);
      setShare(null);
      toast.success('Share link revoked');
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to revoke link');
    } finally {
      setBusy(false);
    }
  }

  async function handleCopy() {
    if (!shareUrl) return;
    try {
      await navigator.clipboard.writeText(shareUrl);
      setCopied(true);
      toast.success('Share link copied to clipboard');
      setTimeout(() => setCopied(false), 1800);
    } catch {
      toast.error('Copy failed — select the link manually');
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
            <Link2 className="w-4 h-4 text-sky-600 shrink-0" />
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
          {loading ? (
            <div className="py-6 flex items-center justify-center gap-2 text-sm text-slate-500">
              <Loader2 className="w-4 h-4 animate-spin text-sky-600" />
              Checking share link...
            </div>
          ) : (
            <>
              <p className="text-xs text-slate-600 leading-relaxed">
                Anyone with this link can {targetType === 'folder' ? 'browse this folder and download files inside it' : 'preview and download this file'} without signing in.
              </p>

              {/* Expiration selector */}
              <div>
                <label className="block text-xs font-medium text-slate-700 mb-1.5">Link expiration</label>
                <div className="grid grid-cols-2 gap-2">
                  {EXPIRY_OPTIONS.map((opt) => (
                    <button
                      key={opt.label}
                      type="button"
                      onClick={() => setSelectedHours(opt.hours)}
                      className={`btn-press rounded-lg border px-3 py-1.5 text-xs font-medium cursor-pointer ${
                        selectedHours === opt.hours
                          ? 'border-sky-600 bg-sky-50 text-sky-800'
                          : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50'
                      }`}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>

              {share ? (
                <div className="space-y-3">
                  <div className="flex items-center gap-2">
                    <input
                      type="text"
                      readOnly
                      value={shareUrl}
                      onFocus={(e) => e.currentTarget.select()}
                      className="flex-1 rounded-lg border border-slate-300 bg-slate-50 px-3 py-2 text-xs text-slate-800 font-mono focus:outline-none"
                    />
                    <button
                      type="button"
                      onClick={handleCopy}
                      className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 px-3 py-2 text-xs font-medium text-white cursor-pointer shrink-0"
                    >
                      {copied ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                      {copied ? 'Copied' : 'Copy'}
                    </button>
                  </div>

                  <div className="flex items-center justify-between text-[11px] text-slate-500 tabular-nums">
                    <span>
                      {share.downloadCount} download{share.downloadCount === 1 ? '' : 's'}
                      {share.expiresAt
                        ? ` · Expires ${new Date(share.expiresAt).toLocaleDateString()}`
                        : ' · Never expires'}
                    </span>
                    <a
                      href={shareUrl}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex items-center gap-1 text-sky-700 font-medium hover:underline"
                    >
                      Open link
                      <ExternalLink className="w-3 h-3" />
                    </a>
                  </div>

                  <div className="pt-2 border-t border-slate-100 flex items-center justify-between gap-2">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={handleRevoke}
                      className="btn-press inline-flex items-center gap-1.5 rounded-lg border border-red-200 bg-red-50 hover:bg-red-100 px-3 py-1.5 text-xs font-medium text-red-700 cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                      Revoke link
                    </button>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={handleCreateOrUpdate}
                      className="btn-press inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 px-3 py-1.5 text-xs font-medium text-slate-700 cursor-pointer"
                    >
                      {busy && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
                      Update expiry
                    </button>
                  </div>
                </div>
              ) : (
                <button
                  type="button"
                  disabled={busy}
                  onClick={handleCreateOrUpdate}
                  className="btn-press w-full inline-flex items-center justify-center gap-2 rounded-lg bg-sky-600 hover:bg-sky-700 disabled:opacity-50 px-4 py-2.5 text-sm font-medium text-white cursor-pointer"
                >
                  {busy ? <Loader2 className="w-4 h-4 animate-spin" /> : <Link2 className="w-4 h-4" />}
                  Create Public Share Link
                </button>
              )}
            </>
          )}
        </div>
      </div>
    </div>
  );
}
