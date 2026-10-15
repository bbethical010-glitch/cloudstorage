import React from 'react';

export interface ProgressBarProps {
  progress: number; // 0 to 100
  height?: number;
  color?: 'mint' | 'midnight' | 'coral';
  showLabel?: boolean;
  style?: React.CSSProperties;
}

export const ProgressBar: React.FC<ProgressBarProps> = ({
  progress,
  height = 8,
  color = 'mint',
  showLabel = false,
  style,
}) => {
  const clamped = Math.min(100, Math.max(0, progress));

  const getGradient = () => {
    switch (color) {
      case 'midnight':
        return 'linear-gradient(90deg, #254B73 0%, #3D6A99 100%)';
      case 'coral':
        return 'linear-gradient(90deg, #FF6B57 0%, #FF8F80 100%)';
      case 'mint':
      default:
        return 'linear-gradient(90deg, #2EC4B6 0%, #46DFC8 100%)';
    }
  };

  return (
    <div style={{ width: '100%', ...style }}>
      {showLabel && (
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            fontSize: '13px',
            fontWeight: 600,
            marginBottom: '6px',
            fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
            color: 'var(--esc-ink, #202A35)',
          }}
        >
          <span>Progress</span>
          <span>{Math.round(clamped)}%</span>
        </div>
      )}
      <div
        style={{
          width: '100%',
          height: `${height}px`,
          backgroundColor: 'rgba(37, 75, 115, 0.08)',
          borderRadius: 'var(--radius-full, 9999px)',
          overflow: 'hidden',
          position: 'relative',
        }}
        role="progressbar"
        aria-valuenow={Math.round(clamped)}
        aria-valuemin={0}
        aria-valuemax={100}
      >
        <div
          style={{
            height: '100%',
            width: `${clamped}%`,
            background: getGradient(),
            borderRadius: 'var(--radius-full, 9999px)',
            transition: 'width 0.3s cubic-bezier(0.34, 1.56, 0.64, 1)',
          }}
        />
      </div>
    </div>
  );
};
