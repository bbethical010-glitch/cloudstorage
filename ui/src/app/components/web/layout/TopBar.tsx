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

  return (
    <header className="glass-header flex items-center justify-between px-4 py-3 sticky top-0 z-40 w-full h-16">
      <div className="flex items-center gap-4 flex-1">
        <button 
          className="md:hidden p-2 rounded-md hover:bg-surface-hover text-foreground transition-colors" 
          onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
        >
          <Menu className="w-5 h-5" />
        </button>
        <button 
          className="hidden md:flex p-2 rounded-md hover:bg-surface-hover text-foreground transition-colors" 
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
        
        <div className="flex items-center gap-2 px-2">
          <div className="bg-primary/10 p-1.5 rounded-lg">
            <Cloud className="w-5 h-5 text-primary" />
          </div>
          <span className="text-lg font-semibold text-foreground tracking-tight hidden sm:block">
            Easy Storage
          </span>
        </div>
      </div>

      <div className="flex-1 max-w-xl px-4 hidden md:block">
        <div className="relative group">
          <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-muted-foreground group-focus-within:text-primary transition-colors" />
          <input
            className="w-full bg-surface/50 border border-border hover:border-primary/50 focus:border-primary rounded-full pl-10 pr-4 py-1.5 text-sm outline-none transition-all focus:ring-2 focus:ring-primary/20 placeholder:text-muted-foreground"
            placeholder="Search commands, files... (Cmd+K)"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>
      </div>

      <div className="flex items-center justify-end gap-3 flex-1">
        {role && (
          <div className={`hidden sm:flex px-2.5 py-1 rounded-full text-[10px] font-bold uppercase tracking-wider border ${
            role === 'VIEWER' ? 'bg-muted border-border text-muted-foreground' :
            role === 'EDITOR' ? 'bg-blue-500/10 border-blue-500/20 text-blue-600' :
            role === 'MANAGER' ? 'bg-accent/10 border-accent/20 text-accent' :
            'bg-primary/10 border-primary/20 text-primary'
          }`}>
            {role}
          </div>
        )}
        
        <div className={`hidden sm:flex items-center gap-1.5 px-3 py-1 rounded-full border text-xs font-medium ${getNodeStatusStyle()}`}>
          <span className={`w-2 h-2 rounded-full ${getStatusDotStyle()}`} />
          <span>{nodeStatus.label}</span>
        </div>

        <button 
          className="p-2 rounded-full hover:bg-surface-hover text-muted-foreground hover:text-foreground transition-colors" 
          onClick={toggleTheme}
        >
          {theme === "dark" ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
        </button>
        
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <button className="flex items-center justify-center w-8 h-8 rounded-full bg-primary/10 hover:bg-primary/20 text-primary border border-primary/20 transition-colors">
              <User className="w-4 h-4" />
            </button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="bg-glass border-border text-foreground w-48 shadow-lg backdrop-blur-md">
            <div className="px-3 py-2.5 border-b border-border mb-1">
              <p className="text-sm font-medium">Account</p>
              <p className="text-xs text-muted-foreground truncate">{role} Session</p>
            </div>
            <DropdownMenuItem className="gap-2 text-destructive focus:bg-destructive/10 focus:text-destructive cursor-pointer m-1 rounded-md" onClick={handleLogoutClick}>
              <Trash2 className="w-4 h-4" /> Disconnect
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
    </header>
  );
}