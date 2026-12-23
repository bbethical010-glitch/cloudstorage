import React from 'react';
import { ErrorStateV2 } from './ErrorStateV2';

/**
 * Shown instead of a blank page when a part of the page breaks while drawing. Loading the page again is the only fix:
 * the parts that broke can't be trusted to go on. Nothing is sent anywhere; the reason is there to copy for support.
 */
export class PageProblemV2 extends React.Component<{ children: React.ReactNode }, { reason: string | null }> {
  state = { reason: null as string | null };

  static getDerivedStateFromError(error: unknown) {
    return { reason: error instanceof Error ? `${error.name}: ${error.message}` : 'Unknown problem' };
  }

  render() {
    if (this.state.reason === null) return this.props.children;
    return (
      <main className="flex min-h-dvh items-center justify-center bg-gs-bg">
        <ErrorStateV2
          title="This page stopped working"
          message="Your files are safe. Load the page again to go on. If files were uploading, add them again."
          details={this.state.reason}
          onRetry={() => window.location.reload()}
        />
      </main>
    );
  }
}
