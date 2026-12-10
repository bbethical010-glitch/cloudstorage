import type { ReactNode } from 'react';
import { Status, type Tone } from './ui';

export function relayTone(status: string): Tone {
  return status === 'ready' ? 'good' : status === 'degraded' ? 'warn' : status === 'down' ? 'crit' : 'neutral';
}

export const RELAY_LABEL: Record<string, string> = { ready: 'Ready', degraded: 'Degraded', down: 'Not answering', unknown: 'No probe yet' };

export function CiStatus({ status, conclusion }: { status: string; conclusion: string | null }): ReactNode {
  if (status !== 'completed') return <Status tone="info">{status === 'queued' ? 'Queued' : 'Running'}</Status>;
  switch (conclusion) {
    case 'success':
      return <Status tone="good">Passed</Status>;
    case 'failure':
    case 'timed_out':
    case 'startup_failure':
      return <Status tone="crit">{conclusion === 'timed_out' ? 'Timed out' : 'Failed'}</Status>;
    case 'cancelled':
      return <Status tone="neutral">Cancelled</Status>;
    case 'skipped':
      return <Status tone="neutral">Skipped</Status>;
    default:
      return <Status tone="warn">{conclusion ?? 'Unknown'}</Status>;
  }
}
