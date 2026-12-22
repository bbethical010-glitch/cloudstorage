import React from 'react';
import { Button } from '../ui/controls';
import { EmptyStateV2 } from '../states/EmptyStateV2';
import { ShareLinksListV2 } from './ShareLinksListV2';
import type { RequestState } from '../../lib/requestState';
import type { ShareRecord } from '../../lib/shareApi';

interface SharedLinksViewV2Props {
  /** Only the owner and managers can see and stop links (the phone enforces this too). */
  canManage: boolean;
  shares: readonly ShareRecord[];
  sharesState?: RequestState<readonly ShareRecord[]>;
  onRefresh: () => void;
  onRevoke: (token: string) => Promise<void>;
}

/** Every share link that works right now: what it opens, what people can do, until when, with copy and stop. */
export const SharedLinksViewV2: React.FC<SharedLinksViewV2Props> = ({ canManage, shares, sharesState, onRefresh, onRevoke }) => (
  <section className="flex w-full flex-col gap-6 p-7" aria-labelledby="shared-links-title">
    <header className="flex flex-col gap-3 md:flex-row md:items-start md:justify-between">
      <div className="max-w-2xl">
        <h1 id="shared-links-title" className="text-[40px] leading-[44px] font-bold text-gs-text">Shared links</h1>
        <p className="mt-1.5 text-[15px] leading-[22px] text-gs-text-2">
          Links you made with Share. Anyone with a link can open what it points to until it runs out or you stop it.
        </p>
      </div>
      {canManage && <Button size="sm" variant="secondary" icon="refresh-cw" onClick={onRefresh}>Refresh</Button>}
    </header>
    {canManage ? (
      <div className="flex flex-col gap-3">
        <ShareLinksListV2
          shares={shares}
          sharesState={sharesState}
          onRefresh={onRefresh}
          onRevoke={onRevoke}
          onCopy={share => navigator.clipboard.writeText(share.shareUrl)}
        />
      </div>
    ) : (
      <EmptyStateV2
        icon="link"
        title="Only the owner can see share links"
        description="The owner and managers make and stop share links. Ask them if you need one."
        showActions={false}
      />
    )}
  </section>
);
