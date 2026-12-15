import React, { useState } from 'react';
import { createRoot } from 'react-dom/client';
import {
  AppIcon, Button, Card, Checkbox, ConfirmDialog, EmptyState, ErrorCard, IconButton, Menu, ProgressBar, Segmented,
  StatusBadge, Switch, TextField, Toast, Tooltip, statusStyles, type StatusKind, WeatherElement,
} from '../../src/app-v2/components/ui';
import { WEATHER_COPY, type WeatherState } from '../../src/app-v2/lib/weather';
import '../../src/app-v2/styles/v2-theme.css';

function Gallery() {
  const [dialogOpen, setDialogOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [confirmed, setConfirmed] = useState(0);
  const [selected, setSelected] = useState<'system' | 'light' | 'dark'>('light');
  const [shareModel, setShareModel] = useState(false);
  const [keepCopy, setKeepCopy] = useState(false);
  const [lastMenu, setLastMenu] = useState('');
  return (
    <main className="min-h-screen bg-gs-bg p-6 text-gs-text">
      <div className="mx-auto flex max-w-3xl flex-col gap-6">
        <h1 className="text-2xl font-bold">Graphite components</h1>
        <section aria-label="Buttons" className="flex flex-wrap items-center gap-2">
          <Button variant="primary" icon="upload">Upload</Button>
          <Button icon="folder-plus">New folder</Button>
          <Button variant="tertiary">Cancel</Button>
          <Button variant="signal" icon="pin">Pin</Button>
          <Button variant="destructive" icon="trash-2" onClick={() => setDialogOpen(true)}>Delete</Button>
          <Button variant="quiet-destructive" icon="link-2-off">Revoke link</Button>
          <Button variant="primary" loading>Uploading</Button>
          <Button variant="primary" disabled>Disabled</Button>
          <IconButton icon="share-2" label="Share file" />
          <Tooltip text="IMG_2048_long_holiday_name_from_camera.jpg"><button type="button" className="text-sm underline">Hover name</button></Tooltip>
          <Menu
            label="More actions for notes.txt"
            items={[
              { label: 'Delete', icon: 'trash-2', destructive: true, onSelect: () => setLastMenu('delete') },
              { label: 'Download', icon: 'download', onSelect: () => setLastMenu('download') },
              { label: 'Rename', icon: 'pencil', onSelect: () => setLastMenu('rename'), shortcut: 'F2' },
            ]}
          />
          <output data-testid="menu-result">{lastMenu}</output>
        </section>
        <section aria-label="Inputs" className="grid gap-4 sm:grid-cols-2">
          <TextField label="Folder name" placeholder="For example, Invoices 2026" helper="Letters, numbers and spaces" />
          <TextField label="Password" type="password" defaultValue="short" error="Use at least 8 characters" icon="lock" />
          <TextField label="Phone ID" defaultValue="node-7f3a" disabled />
          <div className="flex flex-col gap-2">
            <Switch label="Share phone model" description="Helps fix device problems" checked={shareModel} onChange={setShareModel} />
            <Checkbox label="Keep a copy on this computer" checked={keepCopy} onChange={setKeepCopy} />
          </div>
          <Segmented label="Appearance" value={selected} onChange={setSelected} options={[
            { value: 'system', label: 'System', icon: 'monitor' },
            { value: 'light', label: 'Light', icon: 'sun' },
            { value: 'dark', label: 'Dark', icon: 'moon' },
          ]} />
        </section>
        <section aria-label="Status" className="flex flex-col gap-3">
          <div className="flex flex-wrap gap-2">
            {(Object.keys(statusStyles) as StatusKind[]).map((kind) => <StatusBadge key={kind} kind={kind} />)}
          </div>
          <ProgressBar value={42} tone="upload" label="trip-photos.zip upload" />
          <ProgressBar value={71} tone="download" label="Q4-report.pdf download" />
          <ProgressBar tone="download" label="Reconnecting" />
        </section>
        <section aria-label="Feedback" className="flex flex-col gap-3">
          <ErrorCard level="quiet" title="Reconnecting" why="The connection dropped. Enablit is trying again." selfFixing />
          <ErrorCard level="stop" title="Can't find your folder" why="The folder was moved or the drive was unplugged." fixLabel="Choose folder" onFix={() => undefined} supportDetails="SAF_GRANT_REVOKED" />
          <Toast kind="success" title="Upload complete" message="trip-photos.zip is on your phone." />
          <Card><p className="text-sm">A plain card.</p></Card>
          <EmptyState icon="folder-open" title="This folder is empty" message="Upload from this computer." action={<Button variant="primary" icon="upload">Upload files</Button>} />
          <div className="flex gap-3 text-gs-text"><AppIcon name="cloud" /><AppIcon name="smartphone" /><AppIcon name="shield" /><AppIcon name="hard-drive" /></div>
        </section>
        <section aria-label="Weather" className="grid grid-cols-3 gap-4">
          {(Object.keys(WEATHER_COPY) as WeatherState[]).map((state) => (
            <figure key={state} className="flex flex-col items-center gap-1">
              <WeatherElement state={state} size={112} still={new URLSearchParams(location.search).has('still')} />
              <figcaption className="text-[13px] font-medium text-gs-text">{WEATHER_COPY[state].title}</figcaption>
            </figure>
          ))}
        </section>
        <output data-testid="confirmed">{confirmed}</output>
      </div>
      <ConfirmDialog
        open={dialogOpen}
        title='Delete "Q4-report.pdf"?'
        description="It will be removed from your phone. This can't be undone."
        confirmLabel="Delete file"
        destructive
        busy={busy}
        onCancel={() => setDialogOpen(false)}
        onConfirm={() => { setBusy(true); setTimeout(() => { setBusy(false); setConfirmed((v) => v + 1); setDialogOpen(false); }, 300); }}
      />
    </main>
  );
}

createRoot(document.getElementById('root')!).render(<Gallery />);
