import React, { useState } from 'react';
import { consoleRouteFor, parseConsoleTarget } from '../../lib/consoleTarget';
import { AppIcon } from '../ui/AppIcon';
import { Button, TextField } from '../ui/controls';
import { WeatherElement } from '../ui/Weather';
import { EntryFrame } from './SignInScreensV2';

export interface ConnectScreenV2Props {
  /** Kept for callers; this screen only picks the phone. Signing in happens on the next screen. */
  onConnect?: (code: string, password?: string) => Promise<void> | void;
  defaultConnectCode?: string;
  phoneName?: string;
  storageInfo?: string;
}

/**
 * Open your cloud (G4, approved mockup W1). The one thing this screen can really do: take the link (or phone
 * code) from the Enablit app and open that phone's sign-in. The old screen also had a password tab that could
 * never sign in here (no phone chosen yet), a "switch phone" box that only renamed a label, and QR help that
 * described a six-digit code no phone shows; they are gone.
 */
export const ConnectScreenV2: React.FC<ConnectScreenV2Props> = () => {
  const [target, setTarget] = useState('');
  const [error, setError] = useState<string | null>(null);

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const nodeId = parseConsoleTarget(target);
    if (!nodeId) {
      setError('That doesn’t look like a link from the Enablit app. Copy it from “Your link” on the phone’s Home screen.');
      return;
    }
    setError(null);
    // Picks the phone only; the next screen asks for the name and password.
    window.location.hash = consoleRouteFor(nodeId);
  };

  return (
    <EntryFrame wide>
      <div className="flex flex-col items-center gap-2 text-center">
        <WeatherElement state="on" size={104} decorative />
        <h2 className="text-[28px] leading-[34px] font-bold text-gs-text">Open your cloud</h2>
        <p className="text-sm text-gs-text-2 leading-relaxed">
          Paste the link from the Enablit app on your phone. Then sign in with your name and password.
        </p>
      </div>
      <form onSubmit={submit} className="flex flex-col gap-4">
        <TextField
          label="Your link or phone code"
          aria-label="Your link or phone code"
          icon="link"
          value={target}
          onChange={(e) => { setTarget(e.target.value); if (error) setError(null); }}
          placeholder="Paste your link here"
          autoComplete="off"
          spellCheck={false}
        />
        {error && (
          <p role="alert" className="flex gap-1.5 text-sm text-gs-error">
            <AppIcon name="circle-alert" size={16} className="mt-0.5 shrink-0" />
            {error}
          </p>
        )}
        <Button type="submit" variant="primary" className="w-full" icon="arrow-right">Continue</Button>
      </form>
      <div className="flex gap-3 rounded-gs-input bg-gs-surface-2 p-3 text-left">
        <AppIcon name="smartphone" size={20} className="mt-0.5 shrink-0 text-gs-text-2" />
        <p className="text-xs text-gs-text-2 leading-relaxed">
          Can’t find it? Open Enablit on your phone. Your link is on the Home screen, under the weather. Your cloud needs to be on.
        </p>
      </div>
    </EntryFrame>
  );
};
