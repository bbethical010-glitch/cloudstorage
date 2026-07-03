import { Menu, Cloud, Search, Sun, Moon, User, Trash2 } from "lucide-react";
import {
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuContent,
  DropdownMenuItem,
} from "../../ui/dropdown-menu";
import { RefObject } from "react";

export interface TopBarProps {
  isMobileMenuOpen: boolean;
  setIsMobileMenuOpen: (v: boolean) => void;
  sidebarPanelRef: RefObject<any>;
  searchQuery: string;
  setSearchQuery: (v: string) => void;
  nodeStatus: { label: string; className: string };
  theme: string;
  toggleTheme: () => void;
  role: string;
  handleLogoutClick: () => void;
}

export function TopBar({
  isMobileMenuOpen,
  setIsMobileMenuOpen,
  sidebarPanelRef,
  searchQuery,
  setSearchQuery,
  nodeStatus,
  theme,
  toggleTheme,
  role,
  handleLogoutClick,
}: TopBarProps) {
  const getNodeStatusStyle = () => {
    switch (nodeStatus.className) {
      case 'is-online':
        return { backgroundColor: 'var(--color-mint-sketch)', color: 'var(--color-mint-sketch)' };
      case 'is-offline':
        return { backgroundColor: 'var(--color-coral-sketch)/20', color: 'var(--color-coral-sketch)' };
      case 'is-relay':
        return { backgroundColor: 'var(--color-duck-bill-orange)', color: 'var(--color-duck-bill-orange)' };
      default:
        return { backgroundColor: 'var(--color-chalk-gray)', color: 'var(--color-charcoal-ink)' };
    }
  };

  return (
      <header className="topbar">
        <div className="topbar-logo-section">
          <button className="mobile-menu-btn md:hidden" onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}>
            <Menu className="w-5 h-5" />
          </button>
          <button className="mobile-menu-btn hidden md:flex" onClick={() => {
            const panel = sidebarPanelRef.current;
            if (panel) {
              if (panel.isExpanded()) panel.collapse();
              else panel.expand();
            }
          }}>
            <Menu className="w-5 h-5" />
          </button>
          <div className="topbar-logo">
            <Cloud className="w-[18px] h-[18px] text-[var(--color-charcoal-ink)]" />
          </div>
          <span style={{ fontSize: "15px", fontWeight: 600, color: "var(--color-charcoal-ink)" }}>
            Easy Storage
          </span>
        </div>

        <div className="topbar-search-section">
          <div style={{ position: "relative", width: "100%", maxWidth: "400px" }}>
            <Search
              style={{
                position: "absolute",
                left: "12px",
                top: "50%",
                transform: "translateY(-50%)",
                color: "var(--color-pencil-gray)",
                width: "20px",
                height: "20px",
              }}
            />
            <input
              className="topbar-search-input"
              placeholder="Search files..."
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
          </div>
        </div>

        <div className="topbar-actions-section">
          {role && (
            <div className={`px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-widest border border-[var(--color-charcoal-ink)] ${
              role === 'VIEWER' ? 'bg-[var(--color-chalk-gray)] text-[var(--color-charcoal-ink)]' :
              role === 'EDITOR' ? 'bg-[var(--color-sky-crayon)] text-[var(--color-charcoal-ink)]' :
              role === 'MANAGER' ? 'bg-[var(--color-duck-bill-orange)] text-[var(--color-charcoal-ink)]' :
              'bg-[var(--color-mint-sketch)] text-[var(--color-charcoal-ink)]'
            }`}>
              {role}
            </div>
          )}
          <div className="node-status-indicator" style={getNodeStatusStyle()}>
            <span className="status-dot" style={{ backgroundColor: 'var(--color-charcoal-ink)' }} />
            <span>{nodeStatus.label}</span>
          </div>
          <button className="topbar-icon-btn" onClick={toggleTheme}>
            {theme === "dark" ? <Sun className="w-5 h-5" /> : <Moon className="w-5 h-5" />}
          </button>
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <div className="topbar-avatar">
                <User className="w-5 h-5" />
              </div>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="bg-[var(--color-frost-white)] border-[var(--color-charcoal-ink)] text-[var(--color-charcoal-ink)] w-48">
              <div className="px-3 py-2 text-xs font-mono border-b border-border mb-1">{"Admin Session"}</div>
              <DropdownMenuItem className="gap-2 text-[var(--color-coral-sketch)]" onClick={handleLogoutClick}>
                <Trash2 className="w-4 h-4" /> Disconnect
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </header>
  );
}