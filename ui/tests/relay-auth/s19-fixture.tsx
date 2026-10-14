import React, { useCallback, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ContextMenu } from '../../src/app/components/web/components/ui/context-menu';
import { FileListView } from '../../src/app/components/web/components/ui/FileListView';
import { ShareLinkModal } from '../../src/app/components/web/components/ui/share-link-modal';
import { DataTable } from '../../src/app/components/web/components/ui/table';
import { useFileActions } from '../../src/app/hooks/console/useFileActions';
import { useNodeStatus } from '../../src/app/hooks/console/useNodeStatus';
import type { FileNode } from '../../src/app/components/web/console/types';

type S19Mode = 'files' | 'table' | 'empty-table' | 'context-menu' | 'share' | 'status' | 'download-relay' | 'download-p2p' | 'download-p2p-empty';

declare global {
  interface Window {
    mountS19: (mode: string) => void;
  }
}

const root = createRoot(document.getElementById('root')!);
const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: false },
    mutations: { retry: false },
  },
});

function FilesProbe() {
  const files = [{
    id: 'note',
    name: 'note.txt',
    path: '/note.txt',
    isDirectory: false,
    size: 4,
    modifiedAt: 1,
    mimeType: 'text/plain',
  }];
  const [selectedIds, setSelectedIds] = useState<string[]>([]);

  return (
    <>
      <FileListView
        files={files}
        selectedIds={selectedIds}
        onSelect={(file) => {
          const id = file.id || file.path;
          setSelectedIds((current) => current.includes(id)
            ? current.filter((value) => value !== id)
            : [...current, id]);
        }}
      />
      <output data-testid="selected-files">{selectedIds.join(',')}</output>
    </>
  );
}

type TableRow = { id: number; name: string };
const tableRows: TableRow[] = [
  { id: 1, name: 'one' },
  { id: 2, name: 'two' },
];
const tableColumns = [
  { accessorKey: 'id' as const, header: 'ID' },
  { accessorKey: 'name' as const, header: 'Name' },
];

function TableProbe({ empty = false }: { empty?: boolean }) {
  const rows = empty ? [] : tableRows;
  const [selectedRows, setSelectedRows] = useState<Set<number>>(new Set(empty ? [] : [1]));

  return (
    <DataTable
      columns={tableColumns}
      data={rows}
      selectedRows={selectedRows}
      onRowSelect={(row, selected) => {
        setSelectedRows((current) => {
          const next = new Set(current);
          if (selected) next.add(row.id);
          else next.delete(row.id);
          return next;
        });
      }}
      onSelectAll={(selected) => setSelectedRows(selected ? new Set(rows.map((row) => row.id)) : new Set())}
    />
  );
}

function ContextMenuProbe() {
  const anchorRef = useRef<HTMLButtonElement>(null);
  const [action, setAction] = useState('none');

  return (
    <>
      <button ref={anchorRef} type="button">Context anchor</button>
      <ContextMenu
        anchorEl={anchorRef}
        file={{ id: 'note', name: 'note.txt', isDirectory: false }}
        onAction={setAction}
      />
      <output data-testid="context-action">{action}</output>
    </>
  );
}

function ShareProbe() {
  return (
    <ShareLinkModal
      isOpen
      onClose={() => {}}
      shareUrl="https://example.test/share/abc"
      isGenerating={false}
      isCopied={false}
      onGenerate={() => {}}
    />
  );
}

function StatusProbe() {
  const status = useNodeStatus('NODE_STATUS');
  return (
    <>
      <output data-testid="node-status">{status.statusState}</output>
      <button type="button" onClick={() => void status.checkStatus()}>Force status check</button>
    </>
  );
}

function DownloadProbe({ p2p, empty = false }: { p2p: boolean; empty?: boolean }) {
  const apiFetch = useCallback(async (endpoint: string, options?: RequestInit) => {
    const headers = new Headers(options?.headers);
    headers.set('X-S19-Authorized', 'yes');
    return fetch(endpoint, { ...options, headers });
  }, []);
  const file: FileNode = {
    id: 'note',
    name: 'note.bin',
    path: '/note.bin',
    isDirectory: false,
    size: 4,
    lastModified: 1,
  };
  const actions = useFileActions({
    apiFetch,
    currentPath: '/',
    refreshFiles: () => {},
    loadStorageStats: () => {},
    selectedFile: null,
    setSelectedFile: () => {},
    clearSelection: () => {},
    filteredAndSortedFiles: [file],
    selectedFiles: new Set(),
    webrtc: p2p
      ? {
          isDataChannelReady: true,
          transport: {
            ready: true,
            downloadFile: async () => empty ? null : new Blob([new Uint8Array([0, 255, 1, 0])], { type: 'application/octet-stream' }),
          },
        }
      : { isDataChannelReady: false, transport: null },
    isLocalSession: false,
  });

  return <button type="button" onClick={() => void actions.handleDownload(file)}>Download file</button>;
}

function renderMode(mode: S19Mode) {
  switch (mode) {
    case 'files':
      root.render(<FilesProbe />);
      break;
    case 'table':
      root.render(<TableProbe />);
      break;
    case 'empty-table':
      root.render(<TableProbe empty />);
      break;
    case 'context-menu':
      root.render(<ContextMenuProbe />);
      break;
    case 'share':
      root.render(<ShareProbe />);
      break;
    case 'status':
      root.render(<StatusProbe />);
      break;
    case 'download-relay':
      root.render(<QueryClientProvider client={queryClient}><DownloadProbe p2p={false} /></QueryClientProvider>);
      break;
    case 'download-p2p':
      root.render(<QueryClientProvider client={queryClient}><DownloadProbe p2p /></QueryClientProvider>);
      break;
    case 'download-p2p-empty':
      root.render(<QueryClientProvider client={queryClient}><DownloadProbe p2p empty /></QueryClientProvider>);
      break;
  }
}

Object.assign(window, { mountS19: (mode: string) => renderMode(mode as S19Mode) });
