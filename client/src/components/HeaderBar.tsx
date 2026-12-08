import { useRef } from 'react';
import {
  ChevronRight,
  FolderPlus,
  FolderUp,
  Images,
  LayoutGrid,
  List,
  Menu,
  Search,
  Upload,
  X,
} from 'lucide-react';
import type { BreadcrumbItem } from '../../../shared/types';
import { entriesFromFileList, type UploadEntry } from '../lib/folderUpload';
import type { ActiveSection } from './Sidebar';

export type FilesLayout = 'list' | 'grid';

interface HeaderBarProps {
  breadcrumbs: BreadcrumbItem[];
  activeSection: ActiveSection;
  filesLayout: FilesLayout;
  searchQuery: string;
  onOpenMobileSidebar: () => void;
  onNavigateFolder: (folderId: string | null) => void;
  onChangeSection: (section: ActiveSection) => void;
  onChangeLayout: (layout: FilesLayout) => void;
  onSearchChange: (q: string) => void;
  onNewFolder: () => void;
  onEntriesSelected: (entries: UploadEntry[]) => void;
}

export function HeaderBar({
  breadcrumbs,
  activeSection,
  filesLayout,
  searchQuery,
  onOpenMobileSidebar,
  onNavigateFolder,
  onChangeSection,
  onChangeLayout,
  onSearchChange,
  onNewFolder,
  onEntriesSelected,
}: HeaderBarProps) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const folderInputRef = useRef<HTMLInputElement>(null);

  return (
    <header className="h-14 border-b border-slate-200 bg-white px-3 sm:px-5 flex items-center justify-between gap-3 shrink-0">
      {/* Left: mobile toggle + breadcrumbs */}
      <div className="flex items-center gap-2 min-w-0 flex-1">
        <button
          type="button"
          onClick={onOpenMobileSidebar}
          aria-label="Open navigation"
          className="lg:hidden btn-press p-2 -ml-1 rounded-lg text-slate-600 hover:bg-slate-100 cursor-pointer"
        >
          <Menu className="w-5 h-5" />
        </button>

        <nav aria-label="Breadcrumb" className="flex items-center gap-1 min-w-0 overflow-x-auto no-scrollbar">
          {breadcrumbs.map((crumb, idx) => {
            const isLast = idx === breadcrumbs.length - 1;
            return (
              <div key={crumb.id ?? 'root'} className="flex items-center gap-1 shrink-0">
                {idx > 0 && <ChevronRight className="w-3.5 h-3.5 text-slate-400 shrink-0" />}
                <button
                  type="button"
                  onClick={() => onNavigateFolder(crumb.id)}
                  className={`rounded-md px-2 py-1 text-sm max-w-[180px] truncate cursor-pointer transition-colors duration-150 ${
                    isLast
                      ? 'font-semibold text-slate-900 bg-slate-100/80'
                      : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100'
                  }`}
                >
                  {crumb.name}
                </button>
              </div>
            );
          })}
        </nav>
      </div>

      {/* Right: search, view toggle, actions */}
      <div className="flex items-center gap-2 shrink-0">
        {activeSection === 'files' && (
          <div className="relative hidden md:block w-52 xl:w-64">
            <Search className="w-4 h-4 text-slate-400 absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => onSearchChange(e.target.value)}
              placeholder="Search files & folders..."
              className="w-full rounded-lg border border-slate-200 bg-slate-50 pl-8 pr-7 py-1.5 text-sm text-slate-900 placeholder:text-slate-400 focus:bg-white focus:border-sky-600 focus:outline-none transition-colors duration-150"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => onSearchChange('')}
                aria-label="Clear search"
                className="absolute right-2 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        )}

        {/* Quick switch between Files & Gallery in current folder */}
        <div className="hidden sm:flex items-center rounded-lg border border-slate-200 bg-slate-50 p-0.5">
          {activeSection === 'files' ? (
            <>
              <button
                type="button"
                onClick={() => onChangeLayout('list')}
                title="List view"
                aria-label="List view"
                className={`p-1.5 rounded-md cursor-pointer transition-colors duration-150 ${
                  filesLayout === 'list'
                    ? 'bg-white text-slate-900 shadow-xs'
                    : 'text-slate-500 hover:text-slate-800'
                }`}
              >
                <List className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={() => onChangeLayout('grid')}
                title="Grid view"
                aria-label="Grid view"
                className={`p-1.5 rounded-md cursor-pointer transition-colors duration-150 ${
                  filesLayout === 'grid'
                    ? 'bg-white text-slate-900 shadow-xs'
                    : 'text-slate-500 hover:text-slate-800'
                }`}
              >
                <LayoutGrid className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={() => onChangeSection('gallery')}
                title="Open Folder Gallery"
                className="flex items-center gap-1.5 px-2 py-1 rounded-md text-xs font-medium text-slate-600 hover:text-sky-700 hover:bg-white/70 cursor-pointer"
              >
                <Images className="w-3.5 h-3.5" />
                Gallery
              </button>
            </>
          ) : (
            <button
              type="button"
              onClick={() => onChangeSection('files')}
              className="flex items-center gap-1.5 px-2.5 py-1 rounded-md text-xs font-medium text-slate-700 hover:bg-white cursor-pointer"
            >
              <List className="w-3.5 h-3.5" />
              All Files
            </button>
          )}
        </div>

        <button
          type="button"
          onClick={onNewFolder}
          className="btn-press inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 px-3 py-1.5 text-sm font-medium text-slate-700 cursor-pointer"
        >
          <FolderPlus className="w-4 h-4 text-slate-500" />
          <span className="hidden sm:inline">New Folder</span>
        </button>

        <input
          ref={folderInputRef}
          type="file"
          multiple
          webkitdirectory=""
          className="hidden"
          onChange={(e) => {
            if (e.target.files && e.target.files.length > 0) {
              onEntriesSelected(entriesFromFileList(e.target.files));
              e.target.value = '';
            }
          }}
        />
        <button
          type="button"
          onClick={() => folderInputRef.current?.click()}
          title="Upload an entire folder with its subfolders"
          className="btn-press inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 px-3 py-1.5 text-sm font-medium text-slate-700 cursor-pointer"
        >
          <FolderUp className="w-4 h-4 text-slate-500" />
          <span className="hidden xl:inline">Upload Folder</span>
        </button>

        <input
          ref={fileInputRef}
          type="file"
          multiple
          className="hidden"
          onChange={(e) => {
            if (e.target.files && e.target.files.length > 0) {
              onEntriesSelected(entriesFromFileList(e.target.files));
              e.target.value = '';
            }
          }}
        />
        <button
          type="button"
          onClick={() => fileInputRef.current?.click()}
          className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 px-3.5 py-1.5 text-sm font-medium text-white shadow-xs cursor-pointer"
        >
          <Upload className="w-4 h-4" />
          <span>Upload</span>
        </button>
      </div>
    </header>
  );
}
