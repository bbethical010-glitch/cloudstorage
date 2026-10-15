import React from 'react';
import { Menu } from 'lucide-react';
import { RolePill } from '../common/Badge';

interface TopBarProps {
  title: string;
  subtitle?: string;
  userRole?: string;
  onOpenMobileMenu?: () => void;
  actions?: React.ReactNode;
}

export const TopBar: React.FC<TopBarProps> = ({
  title,
  subtitle,
  userRole = 'OWNER',
  onOpenMobileMenu,
  actions,
}) => {
  return (
    <header
      style={{
        height: '70px',
        backgroundColor: 'var(--esc-surface, #FFFFFF)',
        borderBottom: '1.5px solid var(--esc-border, #E5E1D8)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        padding: '0 32px',
        position: 'sticky',
        top: 0,
        zIndex: 40,
        boxShadow: 'var(--shadow-sm)',
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: '16px' }}>
        {onOpenMobileMenu && (
          <button
            type="button"
            onClick={onOpenMobileMenu}
            className="pressable"
            style={{
              display: 'none', // Shown on mobile media query
              background: 'none',
              border: 'none',
              cursor: 'pointer',
              padding: '8px',
              borderRadius: 'var(--radius-sm, 8px)',
              color: 'var(--esc-ink, #202A35)',
            }}
            aria-label="Open navigation menu"
          >
            <Menu size={24} />
          </button>
        )}
        <div>
          <h2
            style={{
              fontSize: '20px',
              fontWeight: 700,
              color: 'var(--esc-ink, #202A35)',
              fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
              margin: 0,
            }}
          >
            {title}
          </h2>
          {subtitle && (
            <p style={{ margin: 0, fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
              {subtitle}
            </p>
          )}
        </div>
      </div>

      <div style={{ display: 'flex', alignItems: 'center', gap: '16px' }}>
        {actions}
        <RolePill role={userRole} />
      </div>
    </header>
  );
};
