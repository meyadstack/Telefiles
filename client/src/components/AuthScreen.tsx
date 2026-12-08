import { useEffect, useRef, useState, type FormEvent } from 'react';
import {
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  ExternalLink,
  FolderLock,
  KeyRound,
  Loader2,
  Lock,
  Phone,
  QrCode,
  RefreshCw,
  Settings2,
  ShieldCheck,
  TestTube2,
} from 'lucide-react';
import QRCode from 'qrcode';
import { toast } from 'sonner';
import {
  TELEGRAM_MAX_FILE_SIZE_PREMIUM,
  TELEGRAM_MAX_FILE_SIZE_STANDARD,
  type AuthConfigResponse,
  type StorageMode,
  type StorageStats,
  type UserProfile,
} from '../../../shared/types';
import { api, ApiError } from '../lib/api';
import { animateCardEntrance, animateStepTransition } from '../lib/motion';
import { BrandMark } from './BrandMark';

interface AuthScreenProps {
  onAuthenticated: (user: UserProfile, stats: StorageStats) => void;
}

type AuthStep = 'phone' | 'code' | 'password';
type LoginMethod = 'phone' | 'qr';

export function AuthScreen({ onAuthenticated }: AuthScreenProps) {
  const [config, setConfig] = useState<AuthConfigResponse | null>(null);
  const [mode, setMode] = useState<StorageMode>('telegram');
  const [loginMethod, setLoginMethod] = useState<LoginMethod>('phone');
  const [step, setStep] = useState<AuthStep>('phone');

  // QR Code sign-in state
  const [qrId, setQrId] = useState<string | null>(null);
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [qrLoading, setQrLoading] = useState(false);
  const [qrStatusText, setQrStatusText] = useState('');

  const [phone, setPhone] = useState('');
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [loginToken, setLoginToken] = useState('');
  const [normalizedPhone, setNormalizedPhone] = useState('');
  const [isCodeViaApp, setIsCodeViaApp] = useState(true);
  const [sandboxHint, setSandboxHint] = useState<string | null>(null);
  const [passwordHint, setPasswordHint] = useState<string | null>(null);

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Server API credentials setup state
  const [showCredsForm, setShowCredsForm] = useState(false);
  const [apiIdInput, setApiIdInput] = useState('');
  const [apiHashInput, setApiHashInput] = useState('');
  const [savingCreds, setSavingCreds] = useState(false);

  const cardRef = useRef<HTMLDivElement>(null);
  const stepContainerRef = useRef<HTMLDivElement>(null);
  const stepDirectionRef = useRef<1 | -1>(1);
  const didMountRef = useRef(false);

  useEffect(() => {
    if (!cardRef.current) return;
    const tween = animateCardEntrance(cardRef.current);
    return () => {
      tween.kill();
    };
  }, []);

  useEffect(() => {
    if (!didMountRef.current) {
      didMountRef.current = true;
      return;
    }
    if (!stepContainerRef.current) return;
    const tween = animateStepTransition(stepContainerRef.current, stepDirectionRef.current);
    return () => {
      tween.kill();
    };
  }, [step, loginMethod]);

  async function initQrLogin(targetMode: StorageMode) {
    setError(null);
    setQrLoading(true);
    setQrDataUrl(null);
    setQrId(null);
    try {
      const started = await api.auth.qrStart(targetMode);
      setQrId(started.qrId);
      const dataUrl = await QRCode.toDataURL(started.qrUrl, {
        width: 224,
        margin: 2,
        color: { dark: '#0f172a', light: '#ffffff' },
      });
      setQrDataUrl(dataUrl);
      setQrStatusText(
        targetMode === 'sandbox'
          ? 'Ready to simulate Telegram QR scan'
          : 'Waiting for scan from Telegram mobile app...',
      );
    } catch (err) {
      if (err instanceof ApiError && err.needsCredentials) {
        setShowCredsForm(true);
      }
      setError(err instanceof Error ? err.message : 'Failed to start QR sign-in');
    } finally {
      setQrLoading(false);
    }
  }

  // Trigger QR generation whenever user selects QR method (and credentials exist for telegram mode)
  useEffect(() => {
    if (step !== 'phone' || loginMethod !== 'qr') return;
    if (mode === 'telegram' && (!config || !config.telegramConfigured)) return;
    void initQrLogin(mode);
  }, [step, loginMethod, mode, config?.telegramConfigured]);

  // Poll QR status every 2 seconds while QR login is active
  useEffect(() => {
    if (step !== 'phone' || loginMethod !== 'qr' || !qrId) return;
    let cancelled = false;

    const timer = window.setInterval(async () => {
      try {
        const status = await api.auth.qrStatus(qrId);
        if (cancelled) return;

        if (status.status === 'authenticated' && status.user && status.stats) {
          window.clearInterval(timer);
          toast.success(`Signed in as ${status.user.firstName}`);
          onAuthenticated(status.user, status.stats);
          return;
        }
        if (status.status === 'password_required' && status.loginToken) {
          window.clearInterval(timer);
          setLoginToken(status.loginToken);
          setPasswordHint(status.passwordHint ?? null);
          setPassword('');
          stepDirectionRef.current = 1;
          setStep('password');
          return;
        }
        if (status.status === 'expired') {
          window.clearInterval(timer);
          setQrStatusText('QR code expired. Generating a fresh code...');
          void initQrLogin(mode);
          return;
        }
        if (status.status === 'pending' && status.qrUrl) {
          const dataUrl = await QRCode.toDataURL(status.qrUrl, {
            width: 224,
            margin: 2,
            color: { dark: '#0f172a', light: '#ffffff' },
          });
          if (!cancelled) setQrDataUrl(dataUrl);
        }
      } catch {
        // Keep polling transiently unless expired
      }
    }, 2000);

    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [step, loginMethod, qrId, mode, onAuthenticated]);

  async function handleSandboxQrApprove() {
    if (!qrId) return;
    try {
      await api.auth.qrSandboxApprove(qrId);
      setQrStatusText('Scan confirmed — signing you in...');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not approve sandbox QR');
    }
  }

  useEffect(() => {
    api.auth
      .getConfig()
      .then((cfg) => {
        setConfig(cfg);
        if (!cfg.telegramConfigured) {
          setShowCredsForm(true);
        }
      })
      .catch(() => {
        setConfig({
          telegramConfigured: false,
          apiIdPreview: null,
          sandboxAvailable: true,
          maxFileSizeStandardBytes: TELEGRAM_MAX_FILE_SIZE_STANDARD,
          maxFileSizePremiumBytes: TELEGRAM_MAX_FILE_SIZE_PREMIUM,
        });
      });
  }, []);

  async function handleSaveCredentials(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSavingCreds(true);
    try {
      const res = await api.auth.setupCredentials(Number(apiIdInput.trim()), apiHashInput.trim());
      setConfig({
        telegramConfigured: res.telegramConfigured,
        apiIdPreview: res.apiIdPreview,
        sandboxAvailable: true,
        maxFileSizeStandardBytes: TELEGRAM_MAX_FILE_SIZE_STANDARD,
        maxFileSizePremiumBytes: TELEGRAM_MAX_FILE_SIZE_PREMIUM,
      });
      setShowCredsForm(false);
      setApiIdInput('');
      setApiHashInput('');
      toast.success('Telegram API credentials saved');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save credentials');
    } finally {
      setSavingCreds(false);
    }
  }

  async function handleSendCode(e: FormEvent) {
    e.preventDefault();
    setError(null);
    if (!phone.trim()) {
      setError('Enter your Telegram phone number with country code.');
      return;
    }
    setLoading(true);
    try {
      const res = await api.auth.sendCode(phone.trim(), mode);
      setLoginToken(res.loginToken);
      setNormalizedPhone(res.phoneNumber);
      setIsCodeViaApp(res.isCodeViaApp);
      setSandboxHint(res.sandboxHint ?? null);
      setCode('');
      stepDirectionRef.current = 1;
      setStep('code');
      toast.success(
        mode === 'sandbox'
          ? 'Sandbox code ready (123456)'
          : res.isCodeViaApp
            ? 'Code sent to your Telegram app'
            : 'Verification code sent',
      );
    } catch (err) {
      if (err instanceof ApiError && err.needsCredentials) {
        setShowCredsForm(true);
      }
      setError(err instanceof Error ? err.message : 'Could not send verification code');
    } finally {
      setLoading(false);
    }
  }

  async function handleVerifyCode(e: FormEvent) {
    e.preventDefault();
    setError(null);
    if (!code.trim()) {
      setError('Enter the verification code.');
      return;
    }
    setLoading(true);
    try {
      const res = await api.auth.verifyCode(loginToken, code.trim());
      if (res.status === 'password_required') {
        setPasswordHint(res.passwordHint);
        setPassword('');
        stepDirectionRef.current = 1;
        setStep('password');
      } else {
        toast.success(`Signed in as ${res.user.firstName}`);
        onAuthenticated(res.user, res.stats);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Verification failed');
    } finally {
      setLoading(false);
    }
  }

  async function handleVerifyPassword(e: FormEvent) {
    e.preventDefault();
    setError(null);
    if (!password) {
      setError('Enter your two-step verification password.');
      return;
    }
    setLoading(true);
    try {
      const res = await api.auth.verifyPassword(loginToken, password);
      toast.success(`Signed in as ${res.user.firstName}`);
      onAuthenticated(res.user, res.stats);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Invalid two-step password');
    } finally {
      setLoading(false);
    }
  }

  function resetToPhone() {
    stepDirectionRef.current = -1;
    setStep('phone');
    setError(null);
    setCode('');
    setPassword('');
  }

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col justify-between px-4 py-8 sm:py-12">
      <div className="w-full max-w-md mx-auto my-auto">
        <div className="flex items-center gap-3 mb-7">
          <BrandMark className="w-9 h-9 shrink-0 shadow-xs" />
          <div>
            <h1 className="text-xl font-semibold tracking-tight text-slate-900">Telefiles</h1>
            <p className="text-sm text-slate-500">Private Telegram-backed cloud storage</p>
          </div>
        </div>

        <div
          ref={cardRef}
          className="bg-white border border-slate-200 rounded-xl shadow-[0_4px_20px_rgba(15,23,42,0.06)] overflow-hidden"
        >
          {/* Storage mode tabs */}
          {step === 'phone' && (
            <div className="grid grid-cols-2 border-b border-slate-200 bg-slate-50/80 p-1.5 gap-1.5">
              <button
                type="button"
                onClick={() => {
                  setMode('telegram');
                  setError(null);
                }}
                className={`btn-press flex items-center justify-center gap-2 rounded-lg px-3 py-2 text-xs font-medium cursor-pointer ${
                  mode === 'telegram'
                    ? 'bg-white text-slate-900 shadow-xs border border-slate-200'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                <Phone className="w-3.5 h-3.5 text-sky-600" />
                Telegram Account
              </button>
              <button
                type="button"
                onClick={() => {
                  setMode('sandbox');
                  setError(null);
                }}
                className={`btn-press flex items-center justify-center gap-2 rounded-lg px-3 py-2 text-xs font-medium cursor-pointer ${
                  mode === 'sandbox'
                    ? 'bg-white text-slate-900 shadow-xs border border-slate-200'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                <TestTube2 className="w-3.5 h-3.5 text-amber-600" />
                Local Sandbox
              </button>
            </div>
          )}

          <div ref={stepContainerRef} className="p-6 sm:p-7">
            {step === 'phone' && (
              <>
                <div className="mb-4">
                  <div className="flex items-center justify-between gap-2">
                    <h2 className="text-lg font-semibold text-slate-900">
                      {mode === 'telegram' ? 'Sign in with Telegram' : 'Sign in to Local Sandbox'}
                    </h2>
                    <div className="inline-flex items-center rounded-lg border border-slate-200 bg-slate-50 p-0.5 text-xs font-medium">
                      <button
                        type="button"
                        onClick={() => {
                          stepDirectionRef.current = -1;
                          setLoginMethod('phone');
                          setError(null);
                        }}
                        className={`inline-flex items-center gap-1 rounded-md px-2 py-1 cursor-pointer ${
                          loginMethod === 'phone' ? 'bg-white text-slate-900 shadow-xs' : 'text-slate-500 hover:text-slate-800'
                        }`}
                      >
                        <Phone className="w-3 h-3" />
                        Phone
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          stepDirectionRef.current = 1;
                          setLoginMethod('qr');
                          setError(null);
                        }}
                        className={`inline-flex items-center gap-1 rounded-md px-2 py-1 cursor-pointer ${
                          loginMethod === 'qr' ? 'bg-white text-slate-900 shadow-xs' : 'text-slate-500 hover:text-slate-800'
                        }`}
                      >
                        <QrCode className="w-3 h-3" />
                        QR Code
                      </button>
                    </div>
                  </div>
                  <p className="mt-1 text-sm text-slate-600 leading-relaxed">
                    {loginMethod === 'qr'
                      ? 'Scan with Telegram on your phone to link your private Telefiles Cloud channel instantly.'
                      : mode === 'telegram'
                        ? 'Enter your Telegram phone number. Files are stored untouched in your own private Telefiles Cloud channel.'
                        : 'Test multi-user folders, uploads, folder gallery, and downloads locally without Telegram API keys.'}
                  </p>
                </div>

                {/* Telegram API Credentials Status Banner */}
                {mode === 'telegram' && config && (
                  <div className="mb-5">
                    {config.telegramConfigured && !showCredsForm ? (
                      <div className="flex items-center justify-between gap-2 rounded-lg border border-emerald-200 bg-emerald-50/70 px-3 py-2 text-xs text-emerald-800">
                        <span className="flex items-center gap-2 font-medium">
                          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
                          Telegram API connected (ID {config.apiIdPreview})
                        </span>
                        <button
                          type="button"
                          onClick={() => setShowCredsForm(true)}
                          className="text-emerald-700 hover:text-emerald-900 underline underline-offset-2 cursor-pointer"
                        >
                          Edit
                        </button>
                      </div>
                    ) : (
                      <div className="rounded-lg border border-slate-200 bg-slate-50 p-3.5">
                        <div className="flex items-center justify-between gap-2 mb-2">
                          <span className="flex items-center gap-1.5 text-xs font-semibold text-slate-800">
                            <Settings2 className="w-3.5 h-3.5 text-sky-600" />
                            Server Telegram API Credentials
                          </span>
                          {config.telegramConfigured && (
                            <button
                              type="button"
                              onClick={() => setShowCredsForm(false)}
                              className="text-xs text-slate-500 hover:text-slate-700 cursor-pointer"
                            >
                              Cancel
                            </button>
                          )}
                        </div>
                        <p className="text-xs text-slate-600 mb-3 leading-relaxed">
                          Get your <code className="bg-slate-200/70 px-1 py-0.5 rounded text-slate-800">api_id</code> and{' '}
                          <code className="bg-slate-200/70 px-1 py-0.5 rounded text-slate-800">api_hash</code> once from{' '}
                          <a
                            href="https://my.telegram.org/apps"
                            target="_blank"
                            rel="noreferrer"
                            className="inline-flex items-center gap-0.5 text-sky-700 font-medium hover:underline"
                          >
                            my.telegram.org/apps
                            <ExternalLink className="w-3 h-3" />
                          </a>
                          . Saved to <code className="bg-slate-200/70 px-1 py-0.5 rounded text-slate-800">.env</code>.
                        </p>
                        <form onSubmit={handleSaveCredentials} className="space-y-2.5">
                          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                            <input
                              type="text"
                              inputMode="numeric"
                              value={apiIdInput}
                              onChange={(e) => setApiIdInput(e.target.value)}
                              placeholder="API ID (e.g. 24159821)"
                              className="w-full rounded-md border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900 placeholder:text-slate-400 focus:border-sky-600 focus:outline-none"
                              required
                            />
                            <input
                              type="password"
                              value={apiHashInput}
                              onChange={(e) => setApiHashInput(e.target.value)}
                              placeholder="API Hash (32-char hex)"
                              className="w-full rounded-md border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900 placeholder:text-slate-400 focus:border-sky-600 focus:outline-none"
                              required
                            />
                          </div>
                          <button
                            type="submit"
                            disabled={savingCreds}
                            className="btn-press w-full inline-flex items-center justify-center gap-1.5 rounded-md bg-slate-900 hover:bg-slate-800 disabled:opacity-60 px-3 py-1.5 text-xs font-medium text-white cursor-pointer"
                          >
                            {savingCreds && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
                            Save Telegram API Credentials
                          </button>
                        </form>
                      </div>
                    )}
                  </div>
                )}

                {loginMethod === 'phone' ? (
                  <form onSubmit={handleSendCode} className="space-y-4">
                    <div>
                      <label htmlFor="phone-input" className="block text-sm font-medium text-slate-700 mb-1.5">
                        Phone number
                      </label>
                      <div className="relative">
                        <Phone className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                        <input
                          id="phone-input"
                          type="tel"
                          autoComplete="tel"
                          value={phone}
                          onChange={(e) => setPhone(e.target.value)}
                          placeholder="+1 415 555 0199"
                          className="w-full rounded-lg border border-slate-300 bg-white pl-9 pr-3 py-2.5 text-sm text-slate-900 placeholder:text-slate-400 focus:border-sky-600 focus:ring-2 focus:ring-sky-600/15 focus:outline-none tabular-nums"
                          required
                        />
                      </div>
                      <p className="mt-1.5 text-xs text-slate-500">
                        Include country code (e.g. +1, +44, +880, +91). Each phone number gets its own isolated drive.
                      </p>
                    </div>

                    {error && (
                      <div
                        role="alert"
                        className="rounded-lg border border-red-200 bg-red-50 px-3 py-2.5 text-xs text-red-700"
                      >
                        {error}
                      </div>
                    )}

                    <button
                      type="submit"
                      disabled={loading || (mode === 'telegram' && config !== null && !config.telegramConfigured)}
                      className="btn-press w-full inline-flex items-center justify-center gap-2 rounded-lg bg-sky-600 hover:bg-sky-700 disabled:opacity-50 disabled:cursor-not-allowed px-4 py-2.5 text-sm font-medium text-white cursor-pointer"
                    >
                      {loading ? (
                        <>
                          <Loader2 className="w-4 h-4 animate-spin" />
                          Sending verification code...
                        </>
                      ) : (
                        <>
                          Continue
                          <ArrowRight className="w-4 h-4" />
                        </>
                      )}
                    </button>
                  </form>
                ) : (
                  <div className="space-y-4">
                    <div className="flex flex-col items-center justify-center rounded-xl border border-slate-200 bg-slate-50/70 p-5">
                      {qrLoading ? (
                        <div className="w-[224px] h-[224px] flex flex-col items-center justify-center gap-2 text-xs text-slate-500">
                          <Loader2 className="w-5 h-5 animate-spin text-sky-600" />
                          Generating Telegram QR...
                        </div>
                      ) : qrDataUrl ? (
                        <img
                          src={qrDataUrl}
                          alt="Telegram login QR code"
                          className="w-[224px] h-[224px] rounded-lg border border-slate-200 bg-white p-1 shadow-xs"
                        />
                      ) : (
                        <div className="w-[224px] h-[224px] flex flex-col items-center justify-center gap-2 text-center text-xs text-slate-500 px-4">
                          <QrCode className="w-8 h-8 text-slate-300" />
                          <span>
                            {mode === 'telegram' && !config?.telegramConfigured
                              ? 'Save Telegram API credentials above to generate a QR code.'
                              : 'Click Refresh to generate a QR code.'}
                          </span>
                        </div>
                      )}
                      {qrStatusText && (
                        <p className="mt-3 text-xs text-slate-600 text-center">{qrStatusText}</p>
                      )}
                    </div>

                    <ol className="text-xs text-slate-600 space-y-1 pl-4 list-decimal">
                      <li>Open Telegram on your phone</li>
                      <li>Go to <strong>Settings → Devices → Link Desktop Device</strong></li>
                      <li>Point your camera at this QR code to sign in</li>
                    </ol>

                    {error && (
                      <div
                        role="alert"
                        className="rounded-lg border border-red-200 bg-red-50 px-3 py-2.5 text-xs text-red-700"
                      >
                        {error}
                      </div>
                    )}

                    <div className="flex items-center gap-2">
                      {mode === 'sandbox' && qrId && (
                        <button
                          type="button"
                          onClick={handleSandboxQrApprove}
                          className="btn-press flex-1 inline-flex items-center justify-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 px-3.5 py-2.5 text-xs font-medium text-white cursor-pointer"
                        >
                          <CheckCircle2 className="w-4 h-4" />
                          Simulate Telegram QR Scan
                        </button>
                      )}
                      <button
                        type="button"
                        disabled={qrLoading || (mode === 'telegram' && !config?.telegramConfigured)}
                        onClick={() => void initQrLogin(mode)}
                        className="btn-press inline-flex items-center justify-center gap-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 disabled:opacity-50 px-3.5 py-2.5 text-xs font-medium text-slate-700 cursor-pointer"
                      >
                        <RefreshCw className="w-3.5 h-3.5" />
                        Refresh QR
                      </button>
                    </div>
                  </div>
                )}
              </>
            )}

            {step === 'code' && (
              <form onSubmit={handleVerifyCode} className="space-y-4">
                <button
                  type="button"
                  onClick={resetToPhone}
                  className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 hover:text-slate-800 cursor-pointer"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  Change number
                </button>

                <div>
                  <h2 className="text-lg font-semibold text-slate-900">Enter verification code</h2>
                  <p className="mt-1 text-sm text-slate-600">
                    {sandboxHint
                      ? sandboxHint
                      : isCodeViaApp
                        ? `We sent a login code to your Telegram app for ${normalizedPhone}.`
                        : `We sent a verification code to ${normalizedPhone}.`}
                  </p>
                </div>

                <div>
                  <label htmlFor="otp-input" className="block text-sm font-medium text-slate-700 mb-1.5">
                    Verification code
                  </label>
                  <div className="relative">
                    <KeyRound className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <input
                      id="otp-input"
                      type="text"
                      inputMode="numeric"
                      autoComplete="one-time-code"
                      autoFocus
                      value={code}
                      onChange={(e) => setCode(e.target.value)}
                      placeholder={mode === 'sandbox' ? '123456' : '5-digit Telegram code'}
                      className="w-full rounded-lg border border-slate-300 bg-white pl-9 pr-3 py-2.5 text-base tracking-widest font-medium text-slate-900 placeholder:tracking-normal placeholder:font-normal placeholder:text-sm placeholder:text-slate-400 focus:border-sky-600 focus:ring-2 focus:ring-sky-600/15 focus:outline-none tabular-nums"
                      required
                    />
                  </div>
                </div>

                {error && (
                  <div
                    role="alert"
                    className="rounded-lg border border-red-200 bg-red-50 px-3 py-2.5 text-xs text-red-700"
                  >
                    {error}
                  </div>
                )}

                <button
                  type="submit"
                  disabled={loading}
                  className="btn-press w-full inline-flex items-center justify-center gap-2 rounded-lg bg-sky-600 hover:bg-sky-700 disabled:opacity-50 px-4 py-2.5 text-sm font-medium text-white cursor-pointer"
                >
                  {loading ? (
                    <>
                      <Loader2 className="w-4 h-4 animate-spin" />
                      Verifying & connecting storage...
                    </>
                  ) : (
                    <>
                      Verify & Open Drive
                      <ArrowRight className="w-4 h-4" />
                    </>
                  )}
                </button>
              </form>
            )}

            {step === 'password' && (
              <form onSubmit={handleVerifyPassword} className="space-y-4">
                <button
                  type="button"
                  onClick={resetToPhone}
                  className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 hover:text-slate-800 cursor-pointer"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  Start over
                </button>

                <div>
                  <h2 className="text-lg font-semibold text-slate-900">Two-step verification</h2>
                  <p className="mt-1 text-sm text-slate-600">
                    Your Telegram account is protected by a cloud password.
                    {passwordHint && (
                      <span className="block mt-1 text-xs text-slate-500">
                        Password hint: <strong className="text-slate-700">{passwordHint}</strong>
                      </span>
                    )}
                  </p>
                </div>

                <div>
                  <label htmlFor="pw-input" className="block text-sm font-medium text-slate-700 mb-1.5">
                    Cloud password
                  </label>
                  <div className="relative">
                    <Lock className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <input
                      id="pw-input"
                      type="password"
                      autoFocus
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      placeholder="Enter your Telegram 2FA password"
                      className="w-full rounded-lg border border-slate-300 bg-white pl-9 pr-3 py-2.5 text-sm text-slate-900 placeholder:text-slate-400 focus:border-sky-600 focus:ring-2 focus:ring-sky-600/15 focus:outline-none"
                      required
                    />
                  </div>
                </div>

                {error && (
                  <div
                    role="alert"
                    className="rounded-lg border border-red-200 bg-red-50 px-3 py-2.5 text-xs text-red-700"
                  >
                    {error}
                  </div>
                )}

                <button
                  type="submit"
                  disabled={loading}
                  className="btn-press w-full inline-flex items-center justify-center gap-2 rounded-lg bg-sky-600 hover:bg-sky-700 disabled:opacity-50 px-4 py-2.5 text-sm font-medium text-white cursor-pointer"
                >
                  {loading ? (
                    <>
                      <Loader2 className="w-4 h-4 animate-spin" />
                      Unlocking account...
                    </>
                  ) : (
                    <>
                      Unlock & Open Drive
                      <ArrowRight className="w-4 h-4" />
                    </>
                  )}
                </button>
              </form>
            )}
          </div>
        </div>

        <div className="mt-5 grid grid-cols-2 gap-3 text-xs text-slate-500">
          <div className="flex items-start gap-2">
            <FolderLock className="w-4 h-4 text-slate-400 shrink-0 mt-0.5" />
            <span>Auto-creates your private Telefiles Cloud channel</span>
          </div>
          <div className="flex items-start gap-2">
            <ShieldCheck className="w-4 h-4 text-slate-400 shrink-0 mt-0.5" />
            <span>AES-256 encrypted sessions isolated per account</span>
          </div>
        </div>
      </div>

      <p className="text-center text-xs text-slate-400 mt-8">
        Original quality preserved · Up to 2 GB per file (4 GB Telegram Premium) · Folder-wise Gallery & streaming downloads
      </p>
    </div>
  );
}
