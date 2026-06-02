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
            <Cloud className="w-[18px] h-[18px] text-white" />
          </div>
          <span style={{ fontSize: "15px", fontWeight: 600, color: "#E2E5F0" }}>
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
                color: "#7A8099",
                width: "16px",
                height: "16px",
              }}
            />
            <input className="topbar-search-input" placeholder="Search files..." value={searchQuery} onChange={(e) => setSearchQuery(e.target.value)} />
          </div>
        </div>

        <div className="topbar-actions-section">
          {role && (
            <div className={`px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-widest ${
              role === 'VIEWER' ? 'bg-gray-800 text-gray-300' :
              role === 'EDITOR' ? 'bg-[#1e3a8a] text-[#93c5fd]' :
              role === 'MANAGER' ? 'bg-[#78350f] text-[#fcd34d]' :
              'bg-[#064e3b] text-[#6ee7b7]'
            }`}>
              {role}
            </div>
          )}
          <div className={`node-status-indicator ${nodeStatus.className}`}>
            <span className="status-dot" />
            <span>{nodeStatus.label}</span>
          </div>
          <button className="topbar-icon-btn" onClick={toggleTheme}>
            {theme === "dark" ? <Sun className="w-[18px] h-[18px]" /> : <Moon className="w-[18px] h-[18px]" />}
          </button>
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <div className="topbar-avatar">
                <User className="w-[18px] h-[18px]" />
              </div>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="bg-[#111827] border-[#1F2937] text-[#E5E7EB] w-48">
              <div className="px-3 py-2 text-xs text-[#9CA3AF] font-mono border-b border-[#1F2937] mb-1">{"Admin Session"}</div>
              <DropdownMenuItem className="gap-2 text-[#EF4444]" onClick={handleLogoutClick}>
                <Trash2 className="w-4 h-4" /> Disconnect
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </header>
  );
}
