import { useEffect, useRef, useState } from 'react';
import {
  ChevronDown,
  ChevronRight,
  Cloud,
  Folder,
  FolderOpen,
  FolderPlus,
  HardDrive,
  Images,
  LogOut,
  RefreshCw,
  Smartphone,
  X,
} from 'lucide-react';
import type { FolderItem, StorageStats, UserProfile } from '../../../shared/types';
import { formatBytes, formatCount, formatFileLimit, getInitials } from '../lib/format';
import { prefersReducedMotion } from '../lib/motion';
import gsap from 'gsap';
import { BrandMark } from './BrandMark';

export type ActiveSection = 'files' | 'gallery';

interface SidebarProps {
  user: UserProfile;
  stats: StorageStats;
  allFolders: FolderItem[];
  activeSection: ActiveSection;
  currentFolderId: string | null;
  mobileOpen: boolean;
  onCloseMobile: () => void;
  onSelectSection: (section: ActiveSection) => void;
  onSelectFolder: (folderId: string | null) => void;
  onCreateRootFolder: () => void;
  onLinkMobile: () => void;
  onSyncCloud: () => void;
  onLogout: () => void;
}

export function Sidebar({
  user,
  stats,
  allFolders,
  activeSection,
  currentFolderId,
  mobileOpen,
  onCloseMobile,
  onSelectSection,
  onSelectFolder,
  onCreateRootFolder,
  onLinkMobile,
  onSyncCloud,
  onLogout,
}: SidebarProps) {
  const [expanded, setExpanded] = useState<Set<string>>(() => new Set());
  const mobileDrawerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!mobileOpen || !mobileDrawerRef.current) return;
    const tween = prefersReducedMotion()
      ? gsap.fromTo(mobileDrawerRef.current, { opacity: 0 }, { opacity: 1, duration: 0.16, clearProps: 'opacity' })
      : gsap.fromTo(
          mobileDrawerRef.current,
          { x: -28, opacity: 0 },
          { x: 0, opacity: 1, duration: 0.24, ease: 'power3.out', clearProps: 'transform,opacity' },
        );
    return () => {
      tween.kill();
    };
  }, [mobileOpen]);

  const childrenMap = new Map<string | null, FolderItem[]>();
  for (const f of allFolders) {
    const list = childrenMap.get(f.parentId) || [];
    list.push(f);
    childrenMap.set(f.parentId, list);
  }

  function toggleExpand(folderId: string) {
    setExpanded((prev) => {
      const next = new Set(prev);
      if (next.has(folderId)) next.delete(folderId);
      else next.add(folderId);
      return next;
    });
  }

  function renderTree(parentId: string | null, depth: number) {
    const items = childrenMap.get(parentId) || [];
    return items.map((folder) => {
      const kids = childrenMap.get(folder.id) || [];
      const hasKids = kids.length > 0;
      const isExpanded = expanded.has(folder.id);
      const isActive = currentFolderId === folder.id;
      const countBadge = activeSection === 'gallery' ? folder.mediaCount : folder.fileCount;

      return (
        <div key={folder.id}>
          <div
            className={`group flex items-center gap-1 rounded-md pr-2 py-1.5 text-sm cursor-pointer select-none transition-colors duration-150 ${
              isActive
                ? 'bg-sky-50 text-sky-800 font-medium'
                : 'text-slate-700 hover:bg-slate-100/90 hover:text-slate-900'
            }`}
            style={{ paddingLeft: `${8 + depth * 14}px` }}
            onClick={() => {
              onSelectFolder(folder.id);
              onCloseMobile();
            }}
          >
            <button
              type="button"
              aria-label={isExpanded ? 'Collapse folder' : 'Expand folder'}
              onClick={(e) => {
                e.stopPropagation();
                if (hasKids) toggleExpand(folder.id);
              }}
              className={`w-4 h-4 flex items-center justify-center rounded text-slate-400 hover:text-slate-700 shrink-0 ${
                hasKids ? 'visible' : 'invisible'
              }`}
            >
              {isExpanded ? <ChevronDown className="w-3.5 h-3.5" /> : <ChevronRight className="w-3.5 h-3.5" />}
            </button>
            {isActive ? (
              <FolderOpen className="w-4 h-4 text-sky-600 shrink-0" />
            ) : (
              <Folder className="w-4 h-4 text-slate-400 group-hover:text-slate-500 shrink-0" />
            )}
            <span className="truncate flex-1 ml-1">{folder.name}</span>
            {countBadge > 0 && (
              <span
                className={`text-[11px] tabular-nums px-1.5 py-0.5 rounded-full ${
                  isActive ? 'bg-sky-100 text-sky-700' : 'text-slate-400'
                }`}
              >
                {countBadge}
              </span>
            )}
          </div>
          {hasKids && isExpanded && <div>{renderTree(folder.id, depth + 1)}</div>}
        </div>
      );
    });
  }

  const content = (
    <aside className="h-full w-64 bg-slate-50 border-r border-slate-200 flex flex-col">
      {/* Brand header */}
      <div className="h-14 px-4 flex items-center justify-between border-b border-slate-200/80 shrink-0">
        <button
          type="button"
          onClick={() => {
            onSelectFolder(null);
            onCloseMobile();
          }}
          className="flex items-center gap-2.5 cursor-pointer text-left"
        >
          <BrandMark className="w-7 h-7 shrink-0" />
          <span className="text-[15px] font-semibold tracking-tight text-slate-900">Telefiles</span>
        </button>
        <button
          type="button"
          onClick={onCloseMobile}
          aria-label="Close sidebar"
          className="lg:hidden p-1.5 rounded-md text-slate-500 hover:bg-slate-200/70"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      {/* Primary views */}
      <div className="p-3 space-y-1 shrink-0">
        <button
          type="button"
          onClick={() => {
            onSelectSection('files');
            onCloseMobile();
          }}
          className={`btn-press w-full flex items-center justify-between rounded-lg px-3 py-2 text-sm font-medium cursor-pointer ${
            activeSection === 'files'
              ? 'bg-sky-600 text-white shadow-xs'
              : 'text-slate-700 hover:bg-slate-200/60 hover:text-slate-900'
          }`}
        >
          <span className="flex items-center gap-2.5">
            <HardDrive className="w-4 h-4" />
            All Files
          </span>
          <span
            className={`text-xs tabular-nums ${
              activeSection === 'files' ? 'text-sky-100' : 'text-slate-400'
            }`}
          >
            {stats.totalFiles}
          </span>
        </button>

        <button
          type="button"
          onClick={() => {
            onSelectSection('gallery');
            onCloseMobile();
          }}
          className={`btn-press w-full flex items-center justify-between rounded-lg px-3 py-2 text-sm font-medium cursor-pointer ${
            activeSection === 'gallery'
              ? 'bg-sky-600 text-white shadow-xs'
              : 'text-slate-700 hover:bg-slate-200/60 hover:text-slate-900'
          }`}
        >
          <span className="flex items-center gap-2.5">
            <Images className="w-4 h-4" />
            Folder Gallery
          </span>
          <span
            className={`text-xs tabular-nums ${
              activeSection === 'gallery' ? 'text-sky-100' : 'text-slate-400'
            }`}
          >
            {stats.imageCount + stats.videoCount}
          </span>
        </button>
      </div>

      {/* Folders tree */}
      <div className="flex-1 overflow-y-auto px-3 pt-2 pb-4">
        <div className="flex items-center justify-between px-2 mb-1.5">
          <span className="text-xs font-medium text-slate-500">Folders</span>
          <button
            type="button"
            onClick={onCreateRootFolder}
            title="New folder"
            className="btn-press p-1 rounded text-slate-500 hover:text-slate-800 hover:bg-slate-200/70 cursor-pointer"
          >
            <FolderPlus className="w-3.5 h-3.5" />
          </button>
        </div>

        <button
          type="button"
          onClick={() => {
            onSelectFolder(null);
            onCloseMobile();
          }}
          className={`w-full flex items-center gap-2 rounded-md px-2.5 py-1.5 text-sm cursor-pointer mb-0.5 transition-colors duration-150 ${
            currentFolderId === null
              ? 'bg-sky-50 text-sky-800 font-medium'
              : 'text-slate-700 hover:bg-slate-100/90'
          }`}
        >
          <HardDrive className={`w-4 h-4 shrink-0 ${currentFolderId === null ? 'text-sky-600' : 'text-slate-400'}`} />
          <span className="truncate flex-1 text-left">My Drive</span>
        </button>

        {allFolders.length === 0 ? (
          <p className="px-2.5 py-2 text-xs text-slate-400">No folders created yet.</p>
        ) : (
          <div className="space-y-0.5">{renderTree(null, 0)}</div>
        )}
      </div>

      {/* Storage summary + Account footer */}
      <div className="border-t border-slate-200 p-3 space-y-2.5 shrink-0 bg-slate-50">
        <button
          type="button"
          onClick={() => {
            onLinkMobile();
            onCloseMobile();
          }}
          className="btn-press w-full flex items-center justify-center gap-2 rounded-lg border border-sky-200 bg-sky-50 hover:bg-sky-100 px-3 py-2 text-xs font-medium text-sky-800 cursor-pointer"
        >
          <Smartphone className="w-3.5 h-3.5 text-sky-600" />
          Link Mobile via QR Code
        </button>

        <div className="rounded-lg border border-slate-200/90 bg-white px-3 py-2.5">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-xs font-medium text-slate-800 min-w-0">
              <Cloud className="w-3.5 h-3.5 text-sky-600 shrink-0" />
              <span className="truncate">{user.storageChannelTitle || 'Telefiles Cloud'}</span>
            </div>
            <button
              type="button"
              onClick={onSyncCloud}
              title="Sync from Telegram"
              aria-label="Sync from Telegram"
              className="p-1 rounded text-slate-400 hover:text-sky-600 hover:bg-slate-100 cursor-pointer shrink-0"
            >
              <RefreshCw className="w-3.5 h-3.5" />
            </button>
          </div>
          <div className="mt-1.5 flex items-center justify-between text-[11px] text-slate-500 tabular-nums">
            <span>{formatBytes(stats.totalBytes)} stored</span>
            <span>{formatCount(stats.totalFolders, 'folder')}</span>
          </div>
          <div className="mt-1.5 pt-1.5 border-t border-slate-100 flex items-center justify-between text-[11px] text-slate-500 tabular-nums">
            <span>Telegram limit</span>
            <span className="font-medium text-slate-700">
              {formatFileLimit(user.maxFileSizeBytes)} / file{user.isPremium ? ' · Premium' : ''}
            </span>
          </div>
        </div>

        <div className="flex items-center gap-2.5 px-1">
          <div className="w-8 h-8 rounded-full bg-sky-100 text-sky-800 font-semibold text-xs flex items-center justify-center shrink-0">
            {getInitials(user.firstName, user.lastName)}
          </div>
          <div className="min-w-0 flex-1">
            <p className="text-xs font-medium text-slate-900 truncate">
              {user.firstName}
              {user.lastName ? ` ${user.lastName}` : ''}
            </p>
            <p className="text-[11px] text-slate-500 truncate tabular-nums">{user.phone}</p>
          </div>
          <button
            type="button"
            onClick={onLogout}
            title="Sign out"
            aria-label="Sign out"
            className="btn-press p-1.5 rounded-md text-slate-500 hover:text-red-600 hover:bg-red-50 cursor-pointer"
          >
            <LogOut className="w-4 h-4" />
          </button>
        </div>
      </div>
    </aside>
  );

  return (
    <>
      <div className="hidden lg:block h-full shrink-0">{content}</div>
      {mobileOpen && (
        <div className="lg:hidden fixed inset-0 z-40 flex">
          <div className="fixed inset-0 bg-slate-900/35" onClick={onCloseMobile} />
          <div ref={mobileDrawerRef} className="relative z-10 h-full">
            {content}
          </div>
        </div>
      )}
    </>
  );
}
