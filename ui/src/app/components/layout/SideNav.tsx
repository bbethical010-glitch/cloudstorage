import React from 'react';
import {
  LayoutDashboard,
  Folder,
  ArrowDownUp,
  Share2,
  History,
  Lock,
  Users,
  Settings,
  LogOut,
  Smartphone,
} from 'lucide-react';
import { ConnectionBadge, ConnectionStatus } from '../common/Badge';

export type NavTab = 'dashboard' | 'files' | 'transfers' | 'shares' | 'activity' | 'vault' | 'profiles' | 'settings';

interface SideNavProps {
  currentTab: NavTab;
  onSelectTab: (tab: NavTab) => void;
  activeTransfersCount?: number;
  connectionStatus: ConnectionStatus;
  phoneName?: string;
  onLogout?: () => void;
}

export const SideNav: React.FC<SideNavProps> = ({
  currentTab,
  onSelectTab,
  activeTransfersCount = 0,
  connectionStatus,
  phoneName = "Your Phone",
  onLogout,
}) => {
  const navItems: { id: NavTab; label: string; icon: React.ReactNode; badge?: number }[] = [
    { id: 'dashboard', label: 'Dashboard', icon: <LayoutDashboard size={20} /> },
    { id: 'files', label: 'Files', icon: <Folder size={20} /> },
    { id: 'transfers', label: 'Transfers', icon: <ArrowDownUp size={20} />, badge: activeTransfersCount },
    { id: 'shares', label: 'Shared', icon: <Share2 size={20} /> },
    { id: 'activity', label: 'Activity', icon: <History size={20} /> },
    { id: 'vault', label: 'Private Vault', icon: <Lock size={20} /> },
    { id: 'profiles', label: 'People & Access', icon: <Users size={20} /> },
    { id: 'settings', label: 'Settings', icon: <Settings size={20} /> },
  ];

  return (
    <aside
      style={{
        width: '260px',
        minWidth: '260px',
        backgroundColor: 'var(--esc-midnight, #254B73)',
        color: '#FFFFFF',
        display: 'flex',
        flexDirection: 'column',
        height: '100vh',
        position: 'sticky',
        top: 0,
        boxShadow: 'var(--shadow-md)',
        zIndex: 50,
      }}
    >
      {/* Brand Header */}
      <div style={{ padding: '24px 20px 20px 20px', borderBottom: '1px solid rgba(255, 255, 255, 0.1)' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
          <div
            style={{
              width: '38px',
              height: '38px',
              borderRadius: '10px',
              backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
              color: 'var(--esc-midnight, #254B73)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              boxShadow: '0 2px 8px rgba(0,0,0,0.15)',
            }}
          >
            <Smartphone size={22} />
          </div>
          <div>
            <h1
              style={{
                fontSize: '17px',
                fontWeight: 700,
                color: '#FFFFFF',
                fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                lineHeight: 1.2,
                margin: 0,
              }}
            >
              Easy Storage
            </h1>
            <span style={{ fontSize: '12px', color: 'rgba(217, 234, 247, 0.8)', fontWeight: 500 }}>
              Personal Cloud
            </span>
          </div>
        </div>
      </div>

      {/* Nav List */}
      <nav
        style={{
          flex: 1,
          padding: '16px 12px',
          overflowY: 'auto',
          display: 'flex',
          flexDirection: 'column',
          gap: '4px',
        }}
        aria-label="Main Navigation"
      >
        {navItems.map((item) => {
          const isActive = currentTab === item.id;
          return (
            <button
              key={item.id}
              onClick={() => onSelectTab(item.id)}
              className="pressable"
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: '12px',
                width: '100%',
                padding: '11px 14px',
                borderRadius: 'var(--radius-sm, 8px)',
                border: 'none',
                cursor: 'pointer',
                textAlign: 'left',
                backgroundColor: isActive ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
                color: isActive ? 'var(--esc-midnight, #254B73)' : 'rgba(255, 255, 255, 0.85)',
                fontWeight: isActive ? 700 : 500,
                fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                fontSize: '15px',
                transition: 'background-color 0.15s ease, color 0.15s ease',
              }}
              aria-current={isActive ? 'page' : undefined}
            >
              <span style={{ display: 'flex', alignItems: 'center' }}>{item.icon}</span>
              <span style={{ flex: 1 }}>{item.label}</span>
              {item.badge !== undefined && item.badge > 0 && (
                <span
                  style={{
                    backgroundColor: isActive ? 'var(--esc-midnight, #254B73)' : 'var(--esc-coral-flame, #FF6B57)',
                    color: '#FFFFFF',
                    borderRadius: 'var(--radius-full, 9999px)',
                    fontSize: '11px',
                    fontWeight: 700,
                    padding: '2px 7px',
                  }}
                >
                  {item.badge}
                </span>
              )}
            </button>
          );
        })}
      </nav>

      {/* Phone info & Connection Footer */}
      <div
        style={{
          padding: '16px 20px',
          borderTop: '1px solid rgba(255, 255, 255, 0.1)',
          display: 'flex',
          flexDirection: 'column',
          gap: '12px',
          backgroundColor: 'rgba(0, 0, 0, 0.12)',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <Smartphone size={16} color="rgba(255, 255, 255, 0.7)" />
            <span style={{ fontSize: '13px', fontWeight: 600, color: '#FFFFFF' }}>{phoneName}</span>
          </div>
          {onLogout && (
            <button
              onClick={onLogout}
              className="pressable"
              style={{
                background: 'none',
                border: 'none',
                color: 'rgba(255, 255, 255, 0.7)',
                cursor: 'pointer',
                padding: '4px',
                display: 'flex',
                alignItems: 'center',
              }}
              title="Disconnect"
              aria-label="Disconnect from phone"
            >
              <LogOut size={16} />
            </button>
          )}
        </div>

        <ConnectionBadge status={connectionStatus} style={{ width: '100%', justifyContent: 'center' }} />
      </div>
    </aside>
  );
};
