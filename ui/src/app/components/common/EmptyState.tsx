import React from 'react';
import { Button } from './Button';

export interface EmptyStateProps {
  icon: React.ReactNode;
  title: string;
  description: string;
  actionLabel?: string;
  onAction?: () => void;
  accentColor?: string;
  style?: React.CSSProperties;
}

export const EmptyState: React.FC<EmptyStateProps> = ({
  icon,
  title,
  description,
  actionLabel,
  onAction,
  accentColor = 'var(--esc-ice-blue, #D9EAF7)',
  style,
}) => {
  return (
    <div
      style={{
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '48px 24px',
        textAlign: 'center',
        maxWidth: '440px',
        margin: '0 auto',
        ...style,
      }}
    >
      {/* Bauhaus geometric motif background */}
      <div
        style={{
          position: 'relative',
          width: '100px',
          height: '100px',
          marginBottom: '24px',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        {/* Geometric circle behind */}
        <div
          style={{
            position: 'absolute',
            width: '88px',
            height: '88px',
            borderRadius: '50%',
            backgroundColor: accentColor,
            top: '6px',
            left: '6px',
          }}
        />
        {/* Geometric coral dot */}
        <div
          style={{
            position: 'absolute',
            width: '24px',
            height: '24px',
            borderRadius: '50%',
            backgroundColor: 'var(--esc-coral-flame, #FF6B57)',
            top: '0',
            right: '0',
            opacity: 0.85,
          }}
        />
        {/* Main icon container */}
        <div
          style={{
            position: 'relative',
            zIndex: 1,
            color: 'var(--esc-midnight, #254B73)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          {icon}
        </div>
      </div>

      <h2
        style={{
          fontSize: '20px',
          fontWeight: 700,
          color: 'var(--esc-ink, #202A35)',
          marginBottom: '8px',
          fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
        }}
      >
        {title}
      </h2>
      <p
        style={{
          fontSize: '15px',
          color: 'var(--esc-ink-muted, #6B7280)',
          lineHeight: '1.5',
          margin: '0 0 24px 0',
        }}
      >
        {description}
      </p>

      {actionLabel && onAction && (
        <Button variant="primary" onClick={onAction}>
          {actionLabel}
        </Button>
      )}
    </div>
  );
};
