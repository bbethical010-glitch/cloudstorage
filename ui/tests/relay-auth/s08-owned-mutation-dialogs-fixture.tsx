import React, { useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { NewFolderModalV2 } from '../../src/app-v2/components/file-browser/NewFolderModalV2';
import { RenameModalV2 } from '../../src/app-v2/components/file-browser/RenameModalV2';
import { DeleteConfirmModalV2 } from '../../src/app-v2/components/file-browser/DeleteConfirmModalV2';
import { MoveModalV2 } from '../../src/app-v2/components/file-browser/MoveModalV2';
import '../../src/app-v2/styles/v2-theme.css';

function Fixture() {
  const params = new URLSearchParams(window.location.search);
  const kind = params.get('kind');
  const [open, setOpen] = useState(true);
  const [target, setTarget] = useState('Shared');
  const [calls, setCalls] = useState(0);
  const [closes, setCloses] = useState(0);
  const [args, setArgs] = useState<unknown[]>([]);
  const [foldersAvailable, setFoldersAvailable] = useState(params.get('folders') !== 'none');
  const [, rerender] = useState(0);
  const pending = useRef<{ resolve: () => void; reject: (error: unknown) => void } | null>(null);
  // Fresh objects on each render intentionally exercise stable target identity.
  const item = { id: target, path: `${target}/notes.txt`,
    name: kind === 'delete' && target === 'Other' ? 'Other-notes.txt' : 'notes.txt', isDirectory: false, size: 12 };
  const folders = foldersAvailable ? [
    { path: target, name: 'Current folder' },
    { path: 'Archive', name: 'Archive' },
    { path: 'Review', name: 'Review' },
  ] : undefined;
  const mutate = (...submitted: unknown[]) => {
    setCalls(value => value + 1);
    setArgs(submitted);
    if (params.get('failure') === 'sync') throw new Error('Synchronous mutation denied.');
    return new Promise<void>((resolve, reject) => { pending.current = { resolve, reject }; });
  };
  const onClose = () => { setCloses(value => value + 1); setOpen(false); };
  return <>
    <button onClick={() => setOpen(true)}>Open fixture dialog</button>
    <button onClick={() => setOpen(false)}>Hide fixture dialog</button>
    <button onClick={() => setTarget(value => value === 'Shared' ? 'Other' : 'Shared')}>Change fixture target</button>
    <button onClick={() => rerender(value => value + 1)}>Rerender same target</button>
    <button onClick={() => setFoldersAvailable(false)}>Remove fixture destinations</button>
    <button onClick={() => pending.current?.reject(new Error('Server denied this mutation.'))}>Reject fixture operation</button>
    <button onClick={() => pending.current?.reject(null)}>Reject without message</button>
    <button onClick={() => pending.current?.resolve()}>Resolve fixture operation</button>
    <output data-testid="calls">{calls}</output>
    <output data-testid="closes">{closes}</output>
    <output data-testid="args">{JSON.stringify(args)}</output>
    {kind === 'folder' && <NewFolderModalV2 currentPath={target} isOpen={open} onClose={onClose} onCreateFolder={mutate} />}
    {kind === 'rename' && <RenameModalV2 item={item} isOpen={open} onClose={onClose} onRename={mutate} />}
    {kind === 'delete' && <DeleteConfirmModalV2 items={[item]} isOpen={open} onClose={onClose} onConfirmDelete={mutate} />}
    {kind === 'move' && <MoveModalV2 items={[item]} currentPath={target} availableFolders={folders}
      isOpen={open} onClose={onClose} onMoveItems={mutate} />}
  </>;
}

createRoot(document.getElementById('root')!).render(<React.StrictMode><Fixture /></React.StrictMode>);
