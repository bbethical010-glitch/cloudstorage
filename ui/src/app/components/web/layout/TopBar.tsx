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
        return 'bg-green-500/10 text-green-600 border-green-500/20';
      case 'is-offline':
        return 'bg-destructive/10 text-destructive border-destructive/20';
      case 'is-relay':
        return 'bg-orange-500/10 text-orange-600 border-orange-500/20';
      default:
        return 'bg-muted text-muted-foreground border-border';
    }
  };

  const getStatusDotStyle = () => {
    switch (nodeStatus.className) {
      case 'is-online': return 'bg-green-500';
      case 'is-offline': return 'bg-destructive';
      case 'is-relay': return 'bg-orange-500';
      default: return 'bg-muted-foreground';
    }
  };

  const roleLabels: Record<string, string> = {
    VIEWER: "Can view & download",
    EDITOR: "Can add files",
    MANAGER: "Can organize files",
    OWNER: "Full control",
  };

  return (
    <header className="bg-surface border-b border-border flex items-center justify-between px-6 py-3 sticky top-0 z-40 w-full h-16 shadow-sm font-body">
      <div className="flex items-center gap-4 flex-1">
        <button 
          className="md:hidden p-2 rounded-xl hover:bg-ice-blue/30 text-foreground transition-colors" 
          onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
        >
          <Menu className="w-5 h-5" />
        </button>
        <button 
          className="hidden md:flex p-2 rounded-xl hover:bg-ice-blue/30 text-foreground transition-colors" 
          onClick={() => {
            const panel = sidebarPanelRef.current;
            if (panel) {
              if (panel.isExpanded()) panel.collapse();
              else panel.expand();
            }
          }}
        >
          <Menu className="w-5 h-5" />
        </button>
        
        <div className="flex items-center gap-2.5 px-2">
          <div className="bg-ice-blue p-2 rounded-xl border border-ice-blue-dark">
            <Cloud className="w-5 h-5 text-primary" />
          </div>
          <span className="text-lg font-bold font-display text-foreground tracking-tight hidden sm:block">
            Easy Storage Cloud
          </span>
        </div>
      </div>

      <div className="flex-1 max-w-xl px-4 hidden md:block">
        <div className="relative group">
          <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-muted-foreground group-focus-within:text-primary transition-colors" />
          <input
            className="w-full bg-surface border border-border hover:border-border-highlight focus:border-primary rounded-full pl-10 pr-4 py-2 text-sm outline-none transition-all focus:ring-2 focus:ring-primary/20 placeholder:text-muted-foreground"
            placeholder="Search files… (Cmd+K)"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>
      </div>

      <div className="flex items-center justify-end gap-3 flex-1">
        {role && (
          <div className="hidden sm:flex px-3 py-1 rounded-full text-xs font-semibold bg-ice-blue text-primary border border-ice-blue-dark">
            {roleLabels[role.toUpperCase()] || role}
          </div>
        )}
        
        <div className={`hidden sm:flex items-center gap-2 px-3 py-1 rounded-full border text-xs font-semibold ${getNodeStatusStyle()}`}>
          <span className={`w-2 h-2 rounded-full ${getStatusDotStyle()}`} />
          <span>{nodeStatus.label}</span>
        </div>

        <button 
          className="p-2 rounded-full hover:bg-ice-blue/30 text-muted-foreground hover:text-foreground transition-colors" 
          onClick={toggleTheme}
          aria-label="Toggle theme"
        >
          {theme === "dark" ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
        </button>
        
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <button className="flex items-center justify-center w-9 h-9 rounded-full bg-ice-blue hover:bg-ice-blue-dark text-primary border border-ice-blue-dark transition-colors active:scale-95">
              <User className="w-4 h-4" />
            </button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="bg-surface border-border text-foreground w-56 shadow-md rounded-2xl p-1.5">
            <div className="px-3 py-2 border-b border-border mb-1">
              <p className="text-sm font-semibold text-foreground">Your Account</p>
              <p className="text-xs text-muted-foreground">{roleLabels[role.toUpperCase()] || role}</p>
            </div>
            <DropdownMenuItem className="gap-2 text-destructive focus:bg-destructive/10 focus:text-destructive cursor-pointer rounded-xl px-3 py-2" onClick={handleLogoutClick}>
              <Trash2 className="w-4 h-4" /> Disconnect
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
    </header>
  );
}