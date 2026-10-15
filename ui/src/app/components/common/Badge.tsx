import React from 'react';

export type ConnectionStatus = 'direct' | 'relay' | 'connecting' | 'offline';

interface ConnectionBadgeProps {
  status: ConnectionStatus;
  className?: string;
  style?: React.CSSProperties;
}

export const ConnectionBadge: React.FC<ConnectionBadgeProps> = ({ status, className = '', style }) => {
  const getConfig = () => {
    switch (status) {
      case 'direct':
        return {
          label: 'Direct Connection (fast)',
          dotColor: 'var(--esc-fresh-mint, #2EC4B6)',
          bgColor: 'rgba(46, 196, 182, 0.12)',
          textColor: '#1A7A70',
        };
      case 'relay':
        return {
          label: 'Backup Connection',
          dotColor: 'var(--esc-amber, #F2A541)',
          bgColor: 'rgba(242, 165, 65, 0.12)',
          textColor: '#A86615',
        };
      case 'connecting':
        return {
          label: 'Connecting…',
          dotColor: 'var(--esc-amber, #F2A541)',
          bgColor: 'rgba(242, 165, 65, 0.12)',
          textColor: '#A86615',
        };
      case 'offline':
      default:
        return {
          label: 'Cloud is Off',
          dotColor: 'var(--esc-ink-subtle, #9CA3AF)',
          bgColor: 'rgba(156, 163, 175, 0.15)',
          textColor: 'var(--esc-ink-muted, #6B7280)',
        };
    }
  };

  const config = getConfig();

  return (
    <div
      className={className}
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        gap: '8px',
        padding: '6px 12px',
        borderRadius: 'var(--radius-full, 9999px)',
        backgroundColor: config.bgColor,
        color: config.textColor,
        fontSize: '13px',
        fontWeight: 600,
        fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
        ...style,
      }}
      aria-label={`Connection status: ${config.label}`}
    >
      <span
        style={{
          width: '8px',
          height: '8px',
          borderRadius: '50%',
          backgroundColor: config.dotColor,
          display: 'inline-block',
          boxShadow: status === 'direct' ? '0 0 6px rgba(46, 196, 182, 0.6)' : 'none',
        }}
      />
      <span>{config.label}</span>
    </div>
  );
};

export type UserRoleType = 'VIEWER' | 'EDITOR' | 'CONTRIBUTOR' | 'MANAGER' | 'OWNER' | 'ADMIN';

interface RolePillProps {
  role: UserRoleType | string;
  className?: string;
  style?: React.CSSProperties;
}

export const RolePill: React.FC<RolePillProps> = ({ role, className = '', style }) => {
  const getRoleLabel = (r: string) => {
    const normalized = r.toUpperCase();
    switch (normalized) {
      case 'OWNER':
      case 'ADMIN':
        return 'Full control';
      case 'MANAGER':
        return 'Can organize files';
      case 'EDITOR':
      case 'CONTRIBUTOR':
        return 'Can add files';
      case 'VIEWER':
      default:
        return 'Can view & download';
    }
  };

  return (
    <span
      className={className}
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        padding: '4px 10px',
        borderRadius: 'var(--radius-full, 9999px)',
        backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
        color: 'var(--esc-midnight, #254B73)',
        fontSize: '12px',
        fontWeight: 600,
        fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
        border: '1px solid rgba(37, 75, 115, 0.15)',
        ...style,
      }}
    >
      {getRoleLabel(role)}
    </span>
  );
};

interface BadgeProps {
  children: React.ReactNode;
  variant?: 'mint' | 'amber' | 'red' | 'blue' | 'ice' | 'gray';
  className?: string;
  style?: React.CSSProperties;
}

export const Badge: React.FC<BadgeProps> = ({ children, variant = 'ice', className = '', style }) => {
  const getStyles = () => {
    switch (variant) {
      case 'mint':
        return { bg: 'rgba(46, 196, 182, 0.15)', text: '#1A7A70', border: 'rgba(46, 196, 182, 0.3)' };
      case 'amber':
        return { bg: 'rgba(242, 165, 65, 0.15)', text: '#A86615', border: 'rgba(242, 165, 65, 0.3)' };
      case 'red':
        return { bg: 'rgba(230, 57, 70, 0.12)', text: '#C12735', border: 'rgba(230, 57, 70, 0.25)' };
      case 'blue':
        return { bg: 'var(--esc-midnight, #254B73)', text: '#FFFFFF', border: 'transparent' };
      case 'gray':
        return { bg: 'rgba(107, 114, 128, 0.15)', text: '#4B5563', border: 'rgba(107, 114, 128, 0.2)' };
      case 'ice':
      default:
        return { bg: 'var(--esc-ice-blue, #D9EAF7)', text: 'var(--esc-midnight, #254B73)', border: 'rgba(37, 75, 115, 0.15)' };
    }
  };

  const s = getStyles();

  return (
    <span
      className={className}
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        padding: '3px 8px',
        borderRadius: 'var(--radius-full, 9999px)',
        backgroundColor: s.bg,
        color: s.text,
        fontSize: '12px',
        fontWeight: 600,
        fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
        border: `1px solid ${s.border}`,
        ...style,
      }}
    >
      {children}
    </span>
  );
};
