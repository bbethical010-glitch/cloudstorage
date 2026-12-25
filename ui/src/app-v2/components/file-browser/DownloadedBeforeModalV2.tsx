import React from 'react';
import { Button } from '../../components/ui/controls';
import { Dialog } from '../../components/ui/overlays';

export interface DownloadChoice<T> { all: readonly T[]; fresh: readonly T[] }

/** Asked before several files are downloaded, when some of them were downloaded before and haven't changed since. */
export function DownloadedBeforeModalV2<T>({ choice, onDownload, onClose }: {
  choice: DownloadChoice<T> | null;
  onDownload: (items: readonly T[]) => void;
  onClose: () => void;
}) {
  if (!choice) return null;
  const { all, fresh } = choice;
  const before = all.length - fresh.length;
  const pick = (items: readonly T[]) => { onClose(); onDownload(items); };
  return (
    <Dialog open icon="download" onClose={onClose}
      title={fresh.length === 0 ? `You already downloaded ${all.length === 1 ? 'this file' : `all ${all.length.toLocaleString()} files`}`
        : `You already downloaded ${before.toLocaleString()} of these ${all.length.toLocaleString()}`}
      description={`${before === 1 ? 'It was' : 'They were'} saved in this browser before and ${before === 1 ? "hasn't" : "haven't"} changed since. If you deleted ${before === 1 ? 'it' : 'some'} from this device, download ${before === 1 ? 'it' : 'them'} again.`}
      actions={<>
        {fresh.length === 0 ? <Button onClick={onClose}>Cancel</Button> : <Button onClick={() => pick(all)}>Download all again</Button>}
        {fresh.length === 0 ? <Button variant="primary" icon="download" onClick={() => pick(all)}>Download again</Button>
          : <Button variant="primary" icon="download" onClick={() => pick(fresh)}>Download the other {fresh.length.toLocaleString()}</Button>}
      </>}
    />
  );
}
