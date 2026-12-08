import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Folder, HardDrive, Loader2, X } from 'lucide-react';
import type { FolderItem } from '../../../shared/types';
import { animateModalIn } from '../lib/motion';

interface ModalShellProps {
  title: string;
  onClose: () => void;
  children: React.ReactNode;
}

function ModalShell({ title, onClose, children }: ModalShellProps) {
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
          <h2 className="text-sm font-semibold text-slate-900">{title}</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="p-1 rounded-md text-slate-400 hover:text-slate-700 hover:bg-slate-100 cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
        <div className="p-5">{children}</div>
      </div>
    </div>
  );
}

export function NamePromptModal({
  title,
  label,
  initialValue = '',
  placeholder,
  submitLabel,
  onClose,
  onSubmit,
}: {
  title: string;
  label: string;
  initialValue?: string;
  placeholder?: string;
  submitLabel: string;
  onClose: () => void;
  onSubmit: (value: string) => Promise<void>;
}) {
  const [value, setValue] = useState(initialValue);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (!value.trim()) {
      setError('Please enter a name.');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await onSubmit(value.trim());
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Action failed');
    } finally {
      setBusy(false);
    }
  }

  return (
    <ModalShell title={title} onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label className="block text-xs font-medium text-slate-700 mb-1.5">{label}</label>
          <input
            type="text"
            autoFocus
            value={value}
            onChange={(e) => setValue(e.target.value)}
            placeholder={placeholder}
            className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-sky-600 focus:ring-2 focus:ring-sky-600/15 focus:outline-none"
          />
        </div>
        {error && (
          <p className="text-xs text-red-600 bg-red-50 border border-red-200 rounded-lg px-3 py-2">{error}</p>
        )}
        <div className="flex items-center justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="btn-press rounded-lg border border-slate-200 px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={busy}
            className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 disabled:opacity-50 px-4 py-2 text-sm font-medium text-white cursor-pointer"
          >
            {busy && <Loader2 className="w-4 h-4 animate-spin" />}
            {submitLabel}
          </button>
        </div>
      </form>
    </ModalShell>
  );
}

export function MoveModal({
  itemName,
  currentParentId,
  excludeFolderId,
  allFolders,
  onClose,
  onMove,
}: {
  itemName: string;
  currentParentId: string | null;
  excludeFolderId?: string;
  allFolders: FolderItem[];
  onClose: () => void;
  onMove: (targetFolderId: string | null) => Promise<void>;
}) {
  const [selectedId, setSelectedId] = useState<string | null>(currentParentId);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Exclude the folder itself and its descendants when moving a folder
  const excludedIds = new Set<string>();
  if (excludeFolderId) {
    excludedIds.add(excludeFolderId);
    let added = true;
    while (added) {
      added = false;
      for (const f of allFolders) {
        if (f.parentId && excludedIds.has(f.parentId) && !excludedIds.has(f.id)) {
          excludedIds.add(f.id);
          added = true;
        }
      }
    }
  }

  const childrenMap = new Map<string | null, FolderItem[]>();
  for (const f of allFolders) {
    if (excludedIds.has(f.id)) continue;
    const list = childrenMap.get(f.parentId) || [];
    list.push(f);
    childrenMap.set(f.parentId, list);
  }

  function renderOptions(parentId: string | null, depth: number): React.ReactNode {
    const items = childrenMap.get(parentId) || [];
    return items.map((folder) => (
      <div key={folder.id}>
        <button
          type="button"
          onClick={() => setSelectedId(folder.id)}
          style={{ paddingLeft: `${12 + depth * 18}px` }}
          className={`w-full flex items-center gap-2 pr-3 py-2 text-sm rounded-lg cursor-pointer transition-colors duration-100 ${
            selectedId === folder.id
              ? 'bg-sky-50 text-sky-800 font-medium'
              : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          <Folder className={`w-4 h-4 shrink-0 ${selectedId === folder.id ? 'text-sky-600' : 'text-slate-400'}`} />
          <span className="truncate">{folder.name}</span>
        </button>
        {renderOptions(folder.id, depth + 1)}
      </div>
    ));
  }

  async function handleConfirm() {
    setBusy(true);
    setError(null);
    try {
      await onMove(selectedId);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Move failed');
    } finally {
      setBusy(false);
    }
  }

  return (
    <ModalShell title={`Move "${itemName}"`} onClose={onClose}>
      <div className="space-y-4">
        <div className="max-h-64 overflow-y-auto rounded-lg border border-slate-200 p-1.5 space-y-0.5">
          <button
            type="button"
            onClick={() => setSelectedId(null)}
            className={`w-full flex items-center gap-2 px-3 py-2 text-sm rounded-lg cursor-pointer ${
              selectedId === null ? 'bg-sky-50 text-sky-800 font-medium' : 'text-slate-700 hover:bg-slate-100'
            }`}
          >
            <HardDrive className={`w-4 h-4 ${selectedId === null ? 'text-sky-600' : 'text-slate-400'}`} />
            My Drive (Root)
          </button>
          {renderOptions(null, 1)}
        </div>
        {error && (
          <p className="text-xs text-red-600 bg-red-50 border border-red-200 rounded-lg px-3 py-2">{error}</p>
        )}
        <div className="flex items-center justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="btn-press rounded-lg border border-slate-200 px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={handleConfirm}
            className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 disabled:opacity-50 px-4 py-2 text-sm font-medium text-white cursor-pointer"
          >
            {busy && <Loader2 className="w-4 h-4 animate-spin" />}
            Move Here
          </button>
        </div>
      </div>
    </ModalShell>
  );
}

export function ConfirmDeleteModal({
  title,
  description,
  onClose,
  onConfirm,
}: {
  title: string;
  description: string;
  onClose: () => void;
  onConfirm: () => Promise<void>;
}) {
  const [busy, setBusy] = useState(false);

  async function handleConfirm() {
    setBusy(true);
    try {
      await onConfirm();
      onClose();
    } finally {
      setBusy(false);
    }
  }

  return (
    <ModalShell title={title} onClose={onClose}>
      <div className="space-y-4">
        <p className="text-sm text-slate-600 leading-relaxed">{description}</p>
        <div className="flex items-center justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="btn-press rounded-lg border border-slate-200 px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={handleConfirm}
            className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-red-600 hover:bg-red-700 disabled:opacity-50 px-4 py-2 text-sm font-medium text-white cursor-pointer"
          >
            {busy && <Loader2 className="w-4 h-4 animate-spin" />}
            Delete
          </button>
        </div>
      </div>
    </ModalShell>
  );
}
