import { useState, useEffect, useRef, useContext } from "react";
import { motion, AnimatePresence } from "motion/react";
import { useNavigate } from "react-router";
import { 
  Search, 
  FileText, 
  Folder, 
  Settings, 
  Globe, 
  Shield, 
  Activity, 
  LogOut, 
  Terminal,
  Command,
  ArrowRight,
  HardDrive
} from "lucide-react";
import { AppStateContext } from "../../contexts";
import { androidBridge } from "../../bridge";
import { useFileStore } from "../../stores/useFileStore";

interface CommandItem {
  id: string;
  title: string;
  subtitle?: string;
  icon: React.ReactNode;
  category: 'Actions' | 'Navigation' | 'Files';
  action: () => void;
}

export function CommandPalette() {
  const [isOpen, setIsOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [selectedIndex, setSelectedIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);
  const navigate = useNavigate();
  const ctx = useContext(AppStateContext);
  const { files } = useFileStore();

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key === 'k') {
        e.preventDefault();
        setIsOpen((prev) => !prev);
      }
      if (e.key === 'Escape' && isOpen) {
        setIsOpen(false);
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen]);

  useEffect(() => {
    if (isOpen && inputRef.current) {
      setTimeout(() => inputRef.current?.focus(), 100);
      setQuery("");
      setSelectedIndex(0);
    }
  }, [isOpen]);

  const allItems: CommandItem[] = [
    { id: 'dash', title: 'Dashboard', subtitle: 'Go to main overview', icon: <Activity className="w-4 h-4 text-primary" />, category: 'Navigation', action: () => { navigate('/'); setIsOpen(false); } },
    { id: 'settings', title: 'Platform Settings', subtitle: 'Manage preferences & relay', icon: <Settings className="w-4 h-4 text-muted-foreground" />, category: 'Navigation', action: () => { navigate('/settings'); setIsOpen(false); } },
    { id: 'share', title: 'Share Center', subtitle: 'Generate share links', icon: <Globe className="w-4 h-4 text-highlight" />, category: 'Navigation', action: () => { navigate('/share'); setIsOpen(false); } },
    { id: 'browser', title: 'File Browser', subtitle: 'Browse local vault', icon: <HardDrive className="w-4 h-4 text-warning" />, category: 'Navigation', action: () => { navigate('/browser'); setIsOpen(false); } },
    
    { id: 'toggle-node', title: ctx?.state?.node?.isRunning ? 'Stop Platform Instance' : 'Start Platform Instance', icon: <Terminal className="w-4 h-4 text-destructive" />, category: 'Actions', action: () => { androidBridge.toggleNode(); setIsOpen(false); } },
    { id: 'reset-pwd', title: 'Reset Master Password', icon: <Shield className="w-4 h-4 text-destructive" />, category: 'Actions', action: () => { androidBridge.resetNodePassword(); setIsOpen(false); } },
    
    // Add files dynamically
    ...files.slice(0, 10).map(file => ({
      id: `file-${file.id}`,
      title: file.name,
      subtitle: \`\${file.size ? Math.round(file.size / 1024) + ' KB' : 'Folder'}\`,
      icon: file.isDirectory ? <Folder className="w-4 h-4 text-primary" /> : <FileText className="w-4 h-4 text-muted-foreground" />,
      category: 'Files' as const,
      action: () => { setIsOpen(false); /* Implement file preview/navigate */ }
    }))
  ];

  const filteredItems = allItems.filter(item => 
    item.title.toLowerCase().includes(query.toLowerCase()) || 
    (item.subtitle && item.subtitle.toLowerCase().includes(query.toLowerCase()))
  );

  useEffect(() => {
    setSelectedIndex(0);
  }, [query]);

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setSelectedIndex((prev) => (prev + 1) % filteredItems.length);
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setSelectedIndex((prev) => (prev - 1 + filteredItems.length) % filteredItems.length);
    } else if (e.key === 'Enter') {
      e.preventDefault();
      if (filteredItems[selectedIndex]) {
        filteredItems[selectedIndex].action();
      }
    }
  };

  return (
    <AnimatePresence>
      {isOpen && (
        <>
          <motion.div 
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="fixed inset-0 z-[999] bg-background/80 backdrop-blur-sm"
            onClick={() => setIsOpen(false)}
          />
          <motion.div 
            initial={{ opacity: 0, scale: 0.95, y: -20 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.95, y: -20 }}
            transition={{ duration: 0.2 }}
            className="fixed top-[15%] left-1/2 -translate-x-1/2 z-[1000] w-[90%] max-w-2xl bg-card border border-border shadow-2xl rounded-2xl overflow-hidden flex flex-col"
          >
            <div className="flex items-center px-4 py-4 border-b border-border gap-3">
              <Search className="w-5 h-5 text-muted-foreground" />
              <input
                ref={inputRef}
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                onKeyDown={handleKeyDown}
                placeholder="Search files, settings, actions..."
                aria-label="Search commands and files"
                aria-autocomplete="list"
                aria-controls="command-palette-list"
                className="flex-1 bg-transparent border-none outline-none text-foreground text-lg placeholder:text-muted-foreground/60"
              />
              <div className="flex items-center gap-1.5 px-2 py-1 rounded bg-muted text-[10px] text-muted-foreground font-mono font-bold tracking-widest border border-border">
                <Command className="w-3 h-3" /> K
              </div>
            </div>

            <div className="max-h-[400px] overflow-y-auto p-2 scrollbar-thin">
              {filteredItems.length === 0 ? (
                <div className="flex flex-col items-center justify-center py-12 text-center">
                  <Search className="w-12 h-12 text-muted-foreground/30 mb-4" />
                  <p className="text-sm font-semibold text-foreground">No results found</p>
                  <p className="text-xs text-muted-foreground mt-1">Try a different search term</p>
                </div>
              ) : (
                ['Navigation', 'Actions', 'Files'].map(category => {
                  const itemsInCategory = filteredItems.filter(item => item.category === category);
                  if (itemsInCategory.length === 0) return null;
                  
                  return (
                    <div key={category} className="mb-4 last:mb-0">
                      <div className="px-3 py-2 text-[10px] font-bold text-muted-foreground uppercase tracking-widest">
                        {category}
                      </div>
                      <div className="space-y-1" role="listbox" id="command-palette-list" aria-label={`${category} options`}>
                        {itemsInCategory.map((item, idx) => {
                          const globalIdx = filteredItems.findIndex(i => i.id === item.id);
                          const isSelected = selectedIndex === globalIdx;
                          
                          return (
                            <button
                              key={item.id}
                              onClick={item.action}
                              role="option"
                              aria-selected={isSelected}
                              tabIndex={-1}
                              className={`w-full flex items-center justify-between px-3 py-2.5 rounded-xl transition-colors ${
                                isSelected ? 'bg-primary/10 text-primary' : 'hover:bg-muted text-foreground'
                              }`}
                            >
                              <div className="flex items-center gap-3">
                                <div className={`w-8 h-8 rounded-lg flex items-center justify-center ${isSelected ? 'bg-background' : 'bg-background border border-border'}`}>
                                  {item.icon}
                                </div>
                                <div className="text-left">
                                  <p className={`text-sm font-semibold ${isSelected ? 'text-primary' : 'text-foreground'}`}>
                                    {item.title}
                                  </p>
                                  {item.subtitle && (
                                    <p className="text-xs text-muted-foreground">{item.subtitle}</p>
                                  )}
                                </div>
                              </div>
                              {isSelected && <ArrowRight className="w-4 h-4 text-primary" />}
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  );
                })
              )}
            </div>
            <div className="px-4 py-3 bg-muted/30 border-t border-border flex items-center justify-between text-[10px] text-muted-foreground">
              <div className="flex items-center gap-3">
                <span className="flex items-center gap-1"><kbd className="px-1.5 py-0.5 rounded bg-background border border-border">↑</kbd><kbd className="px-1.5 py-0.5 rounded bg-background border border-border">↓</kbd> to navigate</span>
                <span className="flex items-center gap-1"><kbd className="px-1.5 py-0.5 rounded bg-background border border-border">Enter</kbd> to select</span>
              </div>
              <span>Easy Storage Cloud</span>
            </div>
          </motion.div>
        </>
      )}
    </AnimatePresence>
  );
}
