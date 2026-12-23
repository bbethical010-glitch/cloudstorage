import React from 'react';
import { AppIcon } from '../ui/AppIcon';
import { Button, TextField } from '../ui/controls';
import { WeatherElement } from '../ui/Weather';
import { plainTransportError } from '../../lib/requestState';

/** A centred card on the page background: the frame shared by the screens shown before the console. */
export const EntryFrame: React.FC<{ children: React.ReactNode; wide?: boolean }> = ({ children, wide }) => (
  <div className="min-h-screen bg-gs-bg text-gs-text flex flex-col items-center justify-center p-6">
    <main className={`w-full ${wide ? 'max-w-lg' : 'max-w-md'} rounded-gs-dialog gs-lift-lg border-2 border-gs-outline bg-gs-surface p-6 sm:p-8 flex flex-col gap-5`}>
      {children}
    </main>
  </div>
);

/** Approved P5 wording for the phone not being set up yet (was "Local owner setup required"). */
export const OwnerSetupRequiredV2: React.FC<{ onCheckAgain: () => void }> = ({ onCheckAgain }) => (
  <EntryFrame>
    <div className="flex flex-col items-center gap-3 text-center">
      <WeatherElement state="off" size={120} />
      <h2 className="text-[28px] leading-[34px] font-bold text-gs-text">Finish setting up first</h2>
      <p className="text-sm text-gs-text-2 leading-relaxed">
        Open the Enablit app on the phone or computer your drive is connected to, and set your name and password. Then come back here.
      </p>
    </div>
    <Button variant="primary" onClick={onCheckAgain} icon="refresh-cw" className="w-full">Check again</Button>
  </EntryFrame>
);

interface SignInV2Props {
  inviteCode?: string | null;
  username: string;
  password: string;
  onUsernameChange: (value: string) => void;
  onPasswordChange: (value: string) => void;
  onSubmit: (e: React.FormEvent) => void;
  /** The last sign-in check failed for a reason other than a wrong password; offer to check again. */
  canRetryValidation: boolean;
  onRetryValidation: () => void;
  onDropInvite: () => void;
  errors: Array<string | null | undefined>;
}

/**
 * Sign in (approved mockup W1): the link already carries the phone, so only the name and password are asked.
 * Same form, field names and handler as before; plain words instead of "Node Locked / Unlock Node Bridge".
 */
export const SignInV2: React.FC<SignInV2Props> = ({
  inviteCode, username, password, onUsernameChange, onPasswordChange, onSubmit,
  canRetryValidation, onRetryValidation, onDropInvite, errors,
}) => (
  <EntryFrame>
    <div className="flex flex-col items-center gap-2 text-center">
      <span className="flex h-12 w-12 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-tint-blue text-gs-text">
        <AppIcon name="lock" size={22} />
      </span>
      <h2 className="text-[28px] leading-[34px] font-bold text-gs-text">Sign in to your cloud</h2>
      <p className="text-sm text-gs-text-2 leading-relaxed">
        {inviteCode
          ? 'This invite needs the owner’s name and password. If you have your own sign-in, use your own link instead.'
          : 'Use the name and password you set in the Enablit app, or the ones the owner gave you.'}
      </p>
    </div>

    {[...new Set(errors.filter((e): e is string => Boolean(e)).map(plainTransportError))].map((message) => (
      <div key={message} role="alert" className="flex gap-2 rounded-gs-input border-2 border-gs-error bg-gs-error-bg p-3 text-sm text-gs-error">
        <AppIcon name="circle-alert" size={16} className="mt-0.5 shrink-0" />
        <span>{message}</span>
      </div>
    ))}

    <form onSubmit={onSubmit} className="flex flex-col gap-4">
      <TextField
        id="host-username"
        name="username"
        label="Username"
        autoComplete="username"
        autoCapitalize="none"
        spellCheck={false}
        type="text"
        placeholder="Username"
        value={username}
        onChange={(e) => onUsernameChange(e.target.value)}
      />
      <TextField
        id="host-password"
        name="password"
        label="Password"
        autoComplete="current-password"
        type="password"
        placeholder="Password"
        value={password}
        onChange={(e) => onPasswordChange(e.target.value)}
      />
      <Button type="submit" variant="primary" disabled={canRetryValidation} className="w-full">Sign in</Button>
    </form>

    {canRetryValidation && (
      <Button variant="secondary" onClick={onRetryValidation} icon="refresh-cw" className="w-full">Check again</Button>
    )}
    {inviteCode && (
      <Button variant="tertiary" onClick={onDropInvite} className="w-full">Sign in without the invite</Button>
    )}
    <p className="text-xs text-gs-text-2 text-center">Forgot your password? Open the Enablit app where your cloud runs, then More.</p>
  </EntryFrame>
);

/** While the saved sign-in is being checked. */
export const CheckingSignInV2: React.FC = () => (
  <div role="status" className="min-h-screen bg-gs-bg flex flex-col items-center justify-center gap-3 p-8 text-gs-text-2">
    <WeatherElement state="starting" size={96} />
    <span className="text-sm">Checking your sign-in…</span>
  </div>
);
