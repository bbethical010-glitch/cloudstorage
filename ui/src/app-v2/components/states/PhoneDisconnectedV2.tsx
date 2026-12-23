import React, { useEffect, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { WeatherElement } from '../ui/Weather';

interface PhoneDisconnectedV2Props {
  onRetry: () => void;
  onOpenDiagnostics?: () => void;
}

const RETRY_SECONDS = 12;

/**
 * The phone stopped answering (P5 "stop"). Says it plainly, lists the three things to check, and keeps trying by
 * itself every 12 seconds, as before. It no longer claims a USB drive was unplugged when it can't know that.
 */
export const PhoneDisconnectedV2: React.FC<PhoneDisconnectedV2Props> = ({ onRetry, onOpenDiagnostics }) => {
  const [countdown, setCountdown] = useState(RETRY_SECONDS);
  const [retrying, setRetrying] = useState(false);

  const retry = () => {
    setRetrying(true);
    setCountdown(RETRY_SECONDS);
    onRetry();
    setTimeout(() => setRetrying(false), 2000);
  };

  useEffect(() => {
    if (countdown <= 0) { retry(); return; }
    const timer = setInterval(() => setCountdown((c) => c - 1), 1000);
    return () => clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [countdown]);

  return (
    <div className="w-full flex-1 flex flex-col items-center justify-center p-4 sm:p-8 bg-gs-bg">
      <div className="w-full max-w-xl rounded-gs-dialog gs-lift-lg border-2 border-gs-outline bg-gs-surface p-6 sm:p-8 flex flex-col gap-5">
        <div className="flex flex-col items-center gap-2 text-center">
          <WeatherElement state="waiting" size={120} />
          <h1 className="text-[28px] leading-[34px] font-bold text-gs-text">Can’t reach your cloud</h1>
          <p className="text-sm text-gs-text-2 leading-relaxed">Your files are safe on your drive. Check these, and Enablit will keep trying.</p>
        </div>
        <ol className="flex flex-col gap-2">
          {[
            ['power', 'Your cloud is on. The Enablit app’s Home screen says so.'],
            ['wifi-off', 'The phone or computer it runs on is awake and has internet.'],
            ['hard-drive', 'Your drive is plugged in.'],
          ].map(([icon, text]) => (
            <li key={text} className="flex items-center gap-3 rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text">
              <AppIcon name={icon as 'power'} size={18} className="shrink-0 text-gs-text-2" />
              {text}
            </li>
          ))}
        </ol>
        <p role="status" aria-live="polite" className="text-center text-xs text-gs-text-2">
          {retrying ? 'Trying now…' : `Trying again in ${countdown} s`}
        </p>
        <div className="flex flex-col sm:flex-row justify-center gap-2">
          <Button variant="primary" icon="refresh-cw" onClick={retry} loading={retrying}>Try now</Button>
          {onOpenDiagnostics && <Button variant="tertiary" onClick={onOpenDiagnostics}>What’s going on?</Button>}
        </div>
      </div>
    </div>
  );
};
