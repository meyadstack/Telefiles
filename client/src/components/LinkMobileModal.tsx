import { useEffect, useRef, useState } from 'react';
import { CheckCircle2, KeyRound, QrCode, Smartphone, X } from 'lucide-react';
import QRCode from 'qrcode';
import { toast } from 'sonner';
import { telegramDrive } from '../lib/telegramDrive';
import { animateModalIn } from '../lib/motion';

interface LinkMobileModalProps {
  onClose: () => void;
}

export function LinkMobileModal({ onClose }: LinkMobileModalProps) {
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [liveCode, setLiveCode] = useState<string | null>(null);
  const [mobileTokenInput, setMobileTokenInput] = useState('');
  const [approving, setApproving] = useState(false);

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
    try {
      const pairUrl = telegramDrive.getMobilePairQrUrl();
      void QRCode.toDataURL(pairUrl, {
        width: 230,
        margin: 2,
        color: { dark: '#0f172a', light: '#ffffff' },
      }).then(setQrDataUrl);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to generate pairing QR');
    }

    // Watch for Telegram's official 5-digit login code when mobile scans this QR
    const unwatch = telegramDrive.watchTelegramLoginCode((code) => {
      setLiveCode(code);
      toast.success(`Telegram login code received: ${code}`);
    });
    return unwatch;
  }, []);

  async function handleApproveToken() {
    if (!mobileTokenInput.trim()) return;
    setApproving(true);
    try {
      await telegramDrive.approveMobileQrToken(mobileTokenInput);
      toast.success('Mobile login authorized!');
      setMobileTokenInput('');
      onClose();
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Could not authorize mobile token');
    } finally {
      setApproving(false);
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
          <div className="flex items-center gap-2">
            <Smartphone className="w-4 h-4 text-sky-600" />
            <h2 className="text-sm font-semibold text-slate-900">Link Mobile via QR Code</h2>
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
          <p className="text-xs text-slate-600 leading-relaxed">
            Open <strong>Telefiles</strong> on your Android phone, tap <strong>Scan QR from PC</strong>, and scan this QR code. Your phone will configure Telegram and request sign-in automatically.
          </p>

          <div className="flex flex-col items-center justify-center rounded-xl border border-slate-200 bg-slate-50/70 p-4">
            {qrDataUrl ? (
              <img
                src={qrDataUrl}
                alt="Link Mobile QR Code"
                className="w-[220px] h-[220px] rounded-lg border border-slate-200 bg-white p-1"
              />
            ) : (
              <div className="w-[220px] h-[220px] flex items-center justify-center">
                <QrCode className="w-10 h-10 text-slate-300" />
              </div>
            )}

            {liveCode ? (
              <div className="mt-3 w-full rounded-lg border border-emerald-200 bg-emerald-50 px-3.5 py-2.5 text-center">
                <div className="flex items-center justify-center gap-1.5 text-xs font-medium text-emerald-800">
                  <CheckCircle2 className="w-4 h-4 text-emerald-600" />
                  Enter this Telegram code on your phone:
                </div>
                <p className="mt-1 text-2xl font-bold tracking-[0.25em] text-emerald-950 tabular-nums">
                  {liveCode}
                </p>
              </div>
            ) : (
              <p className="mt-3 text-[11px] text-slate-500 flex items-center gap-1.5">
                <KeyRound className="w-3.5 h-3.5 text-sky-600" />
                Waiting for mobile scan — login code will appear here automatically.
              </p>
            )}
          </div>

          {/* Optional direct tg://login approval */}
          <div className="pt-3 border-t border-slate-100 space-y-2">
            <label className="block text-[11px] font-medium text-slate-500">
              Or paste a mobile <code className="bg-slate-100 px-1 rounded">tg://login?token=...</code> link to approve directly:
            </label>
            <div className="flex items-center gap-2">
              <input
                type="text"
                value={mobileTokenInput}
                onChange={(e) => setMobileTokenInput(e.target.value)}
                placeholder="tg://login?token=..."
                className="flex-1 rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-800 focus:border-sky-600 focus:outline-none"
              />
              <button
                type="button"
                disabled={approving || !mobileTokenInput.trim()}
                onClick={handleApproveToken}
                className="btn-press rounded-lg bg-slate-900 hover:bg-slate-800 disabled:opacity-50 px-3 py-1.5 text-xs font-medium text-white cursor-pointer"
              >
                Approve
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
