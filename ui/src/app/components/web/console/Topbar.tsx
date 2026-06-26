import { Menu, Cloud, Search, Sun, Moon, User, Trash2 } from "lucide-react";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "../../ui/dropdown-menu";
import type { ImperativePanelHandle } from "react-resizable-panels";

export interface TopbarProps {
  isMobileMenuOpen: boolean;
  setIsMobileMenuOpen: (val: boolean) => void;
  sidebarPanelRef: React.RefObject<ImperativePanelHandle | null>;
  searchQuery: string;
  setSearchQuery: (val: string) => void;
  nodeStatus: { label: string; className: string };
  theme: "light" | "dark";
  setTheme: (val: "light" | "dark") => void;
  handleLogout: () => void;
}

export function Topbar({
  isMobileMenuOpen,
  setIsMobileMenuOpen,
  sidebarPanelRef,
  searchQuery,
  setSearchQuery,
  nodeStatus,
  theme,
  setTheme,
  handleLogout
}: TopbarProps) {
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
          <Cloud className="w-[18px] h-[18px]" style={{ color: 'var(--color-frost-white)' }} />
        </div>
        <span style={{ fontSize: "15px", fontWeight: 600, color: 'var(--color-charcoal-ink)' }}>
          Easy Storage
        </span>
      </div>

      <div className="topbar-search-section">
        <div style={{ position: "relative", width: "100%", maxWidth: "400px" }}>
          <Search
            style={{
              position: "absolute",
              left: "10px",
              top: "50%",
              transform: "translateY(-50%)",
              color: 'var(--color-pencil-gray)',
              width: "16px",
              height: "16px",
            }}
          />
          <input className="topbar-search-input" placeholder="Search files..." value={searchQuery} onChange={(e) => setSearchQuery(e.target.value)} />
        </div>
      </div>

      <div className="topbar-actions-section">
        <div className={`node-status-indicator ${nodeStatus.className}`}>
          <span className="status-dot" />
          <span>{nodeStatus.label}</span>
        </div>
        <button className="topbar-icon-btn" onClick={() => setTheme(theme === "dark" ? "light" : "dark")}>
          {theme === "dark" ? <Sun className="w-[18px] h-[18px]" /> : <Moon className="w-[18px] h-[18px]" />}
        </button>
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <div className="topbar-avatar">
              <User className="w-[18px] h-[18px]" />
            </div>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="bg-[var(--color-frost-white)] border-charcoal-ink text-charcoal-ink w-48">
            <div className="px-3 py-2 text-xs text-[var(--color-pencil-gray)] font-mono border-b border-charcoal-ink mb-1">{"Admin Session"}</div>
            <DropdownMenuItem className="gap-2" style={{ color: 'var(--color-coral-sketch)' }} onClick={handleLogout}>
              <Trash2 className="w-4 h-4" /> Disconnect
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
    </header>
  );
}
