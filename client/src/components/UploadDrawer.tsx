import { useEffect, useRef } from 'react';
import { AlertCircle, CheckCircle2, Loader2, X } from 'lucide-react';
import { formatBytes } from '../lib/format';
import { animateDrawerIn, animateProgressScaleX } from '../lib/motion';

export interface UploadJob {
  id: string;
  fileName: string;
  size: number;
  folderName: string;
  progress: number;
  status: 'uploading' | 'done' | 'error';
  error?: string;
}

interface UploadDrawerProps {
  jobs: UploadJob[];
  onClearDone: () => void;
}

function ProgressBar({ progress }: { progress: number }) {
  const barRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    animateProgressScaleX(barRef.current, progress);
  }, [progress]);

  return (
    <div className="mt-1.5 h-1.5 w-full rounded-full bg-slate-100 overflow-hidden">
      <div
        ref={barRef}
        className="h-full w-full bg-sky-600 rounded-full origin-left"
        style={{ transform: `scaleX(${Math.max(0.04, progress / 100)})` }}
      />
    </div>
  );
}

export function UploadDrawer({ jobs, onClearDone }: UploadDrawerProps) {
  const drawerRef = useRef<HTMLDivElement>(null);
  const visible = jobs.length > 0;

  useEffect(() => {
    if (!visible) return;
    const tween = animateDrawerIn(drawerRef.current);
    return () => {
      tween?.kill();
    };
  }, [visible]);

  if (!visible) return null;

  const activeCount = jobs.filter((j) => j.status === 'uploading').length;

  return (
    <div
      ref={drawerRef}
      className="fixed bottom-4 right-4 z-40 w-[340px] max-w-[calc(100vw-2rem)] rounded-xl border border-slate-200 bg-white shadow-[0_12px_32px_rgba(15,23,42,0.14)] overflow-hidden"
    >
      <div className="px-3.5 py-2.5 bg-slate-50 border-b border-slate-200 flex items-center justify-between">
        <span className="text-xs font-semibold text-slate-800 tabular-nums">
          {activeCount > 0 ? `Uploading ${activeCount} file${activeCount === 1 ? '' : 's'}...` : 'Uploads finished'}
        </span>
        {activeCount === 0 && (
          <button
            type="button"
            onClick={onClearDone}
            aria-label="Dismiss upload tray"
            className="p-1 rounded text-slate-400 hover:text-slate-700 cursor-pointer"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        )}
      </div>

      <div className="max-h-60 overflow-y-auto divide-y divide-slate-100">
        {jobs.map((job) => (
          <div key={job.id} className="px-3.5 py-2.5">
            <div className="flex items-center justify-between gap-2">
              <p className="text-xs font-medium text-slate-900 truncate">{job.fileName}</p>
              {job.status === 'uploading' && (
                <Loader2 className="w-3.5 h-3.5 text-sky-600 animate-spin shrink-0" />
              )}
              {job.status === 'done' && (
                <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
              )}
              {job.status === 'error' && (
                <AlertCircle className="w-3.5 h-3.5 text-red-600 shrink-0" />
              )}
            </div>
            <div className="mt-1 flex items-center justify-between gap-2 text-[11px] text-slate-500 tabular-nums">
              <span className={job.status === 'error' ? 'text-red-600 leading-snug' : 'truncate'}>
                {job.status === 'error' ? job.error : `${formatBytes(job.size)} · ${job.folderName}`}
              </span>
              {job.status === 'uploading' && <span className="shrink-0">{job.progress}%</span>}
            </div>
            {job.status === 'uploading' && <ProgressBar progress={job.progress} />}
          </div>
        ))}
      </div>
    </div>
  );
}
