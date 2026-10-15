import React from 'react';

export interface SkeletonProps {
  width?: string | number;
  height?: string | number;
  borderRadius?: string;
  className?: string;
  style?: React.CSSProperties;
}

export const Skeleton: React.FC<SkeletonProps> = ({
  width = '100%',
  height = '20px',
  borderRadius = 'var(--radius-xs, 4px)',
  className = '',
  style,
}) => {
  return (
    <div
      className={`skeleton-shimmer ${className}`}
      style={{
        width,
        height,
        borderRadius,
        ...style,
      }}
      aria-hidden="true"
    />
  );
};

export const SkeletonRow: React.FC = () => {
  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        padding: '12px 16px',
        gap: '16px',
        borderBottom: '1px solid var(--esc-divider, #F0EDE6)',
      }}
    >
      <Skeleton width={36} height={36} borderRadius="8px" />
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: '6px' }}>
        <Skeleton width="45%" height={16} />
        <Skeleton width="25%" height={12} />
      </div>
      <Skeleton width={60} height={14} />
    </div>
  );
};

export const SkeletonCard: React.FC = () => {
  return (
    <div
      style={{
        backgroundColor: 'var(--esc-surface, #FFFFFF)',
        border: '1.5px solid var(--esc-border, #E5E1D8)',
        borderRadius: 'var(--radius-md, 16px)',
        padding: '20px',
        display: 'flex',
        flexDirection: 'column',
        gap: '12px',
      }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <Skeleton width={120} height={18} />
        <Skeleton width={32} height={32} borderRadius="50%" />
      </div>
      <Skeleton width="80%" height={28} />
      <Skeleton width="60%" height={14} />
    </div>
  );
};
