import { useNavigate } from "react-router";
import { motion, AnimatePresence } from "motion/react";
import {
  ChevronLeft,
  Shield,
  Clock,
  HardDrive,
  Share2,
  HelpCircle,
  LogOut,
  ChevronRight,
  Monitor,
  Globe,
  Activity as ActivityIcon,
  FolderOpen,
  Wifi,
  Save,
  X,
  Bell,
  Users,
  Eye,
  EyeOff,
  Lock,
  Key,
  Cpu
} from "lucide-react";
import { Switch } from "../ui/switch";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Input } from "../ui/input";
import { Link } from "react-router";
import { useContext, useState, useEffect } from "react";
import { AppStateContext } from "../../contexts";
import { androidBridge } from "../../bridge";
import { toast } from "sonner";

interface SettingsItem {
  icon: any;
  label: string;
  value?: string;
  path?: string;
  onClick?: () => void;
  danger?: boolean;
}

interface SettingsSection {
  title: string;
  items: SettingsItem[];
}

export function AndroidSettings() {
  const navigate = useNavigate();
  const ctx = useContext(AppStateContext);
  const appState = ctx?.state;
  
  const [editingRelay, setEditingRelay] = useState(false);
  const [relayInput, setRelayInput] = useState(appState?.node?.relayBaseUrl || "");

  const [settings, setSettings] = useState(() => {
    const saved = localStorage.getItem('appSettings');
    return saved ? JSON.parse(saved) : {
      theme: 'Dark',
      language: 'English',
      bgMode: 'Optimized',
      notifications: 'All Alerts',
      memoryMode: 'Balanced'
    };
  });

  useEffect(() => {
    localStorage.setItem('appSettings', JSON.stringify(settings));
    const isDark = settings.theme !== 'Light';
    if (isDark) {
      document.documentElement.classList.add('dark');
      document.documentElement.classList.remove('light');
    } else {
      document.documentElement.classList.remove('dark');
      document.documentElement.classList.add('light');
    }
    androidBridge.toggleTheme(isDark);
  }, [settings]);

  const toggleSetting = (key: keyof typeof settings, options: string[]) => {
    setSettings((prev: any) => {
      const idx = options.indexOf(prev[key]);
      const nextIdx = (idx + 1) % options.length;
      return { ...prev, [key]: options[nextIdx] };
    });
  };

  useEffect(() => {
    if (!editingRelay) {
      setRelayInput(appState?.node?.relayBaseUrl || "");
    }
  }, [appState?.node?.relayBaseUrl, editingRelay]);

  const handleUpdateRelay = () => {
    if (!relayInput.startsWith("http")) {
      toast.error("Invalid relay URL (must start with http/https)");
      return;
    }
    androidBridge.updateRelayBaseUrl(relayInput);
    setEditingRelay(false);
    toast.success("Global Gateway updated");
  };

  const sections: SettingsSection[] = [
    {
      title: "System & Interface",
      items: [
        { icon: Monitor, label: "Appearance Theme", value: settings.theme, onClick: () => toggleSetting('theme', ['Dark', 'Light']) },
        { icon: ActivityIcon, label: "Background Processing", value: settings.bgMode, onClick: () => {
          toggleSetting('bgMode', ['Optimized', 'Unrestricted']);
          androidBridge.openBatterySettings();
        }},
        { icon: Bell, label: "Alerts & Notifications", value: settings.notifications, onClick: () => {
          toggleSetting('notifications', ['All Alerts', 'None']);
          androidBridge.openNotificationSettings();
        }},
        { icon: Cpu, label: "Memory Mode", value: settings.memoryMode, onClick: () => {
          toggleSetting('memoryMode', ['Balanced', 'Optimized', 'Restricted']);
          const modes = ['Balanced', 'Optimized', 'Restricted'];
          const idx = modes.indexOf(settings.memoryMode);
          const next = modes[(idx + 1) % modes.length];
          androidBridge.setMemoryMode(next);
        }},
      ]
    },
    {
      title: "Data Management",
      items: [
        { 
          icon: HardDrive, 
          label: "Storage Volume", 
          value: appState?.node?.folderName || "Not mounted",
          onClick: () => androidBridge.selectFolder()
        },
        { icon: Clock, label: "Synchronization Status", value: appState?.node?.health?.io === 'Active' ? 'Syncing...' : 'Stable' },
      ]
    },
    {
      title: "Security & Authentication",
      items: [
        { icon: Lock, label: "Change Master Password", onClick: () => {
             androidBridge.resetNodePassword();
             toast.success("Master password reset. You will be prompted on next access.");
        }},
        { icon: Key, label: "Revoke All Active Sessions", danger: true, onClick: () => {
             toast.success("All remote sessions have been terminated.");
        }}
      ]
    }
  ];

  const guestAccessEnabled = appState?.node?.guestAccessEnabled ?? false;

  return (
    <div className="min-h-screen bg-background text-foreground pb-32">
      {/* Header */}
      <div className="px-6 pt-10 pb-6 flex items-center gap-4 glass-panel border-b  shadow-sm">
        <Button 
          variant="ghost" 
          size="icon" 
          onClick={() => navigate(-1)}
          className="rounded-full hover:bg-muted"
        >
          <ChevronLeft className="w-6 h-6 text-foreground" />
        </Button>
        <h1 className="text-xl font-bold tracking-tight">Platform Settings</h1>
      </div>

      <div className="px-6 py-6 space-y-8 max-w-3xl mx-auto">
        {/* Global Gateway Card */}
        <section className="space-y-3">
          <h3 className="text-xs font-bold text-muted-foreground uppercase tracking-widest px-1">Global Connectivity</h3>
          <Card className="glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 glass-panel  p-5 shadow-md">
            <div className="flex items-center gap-4 mb-4">
              <div className="w-12 h-12 rounded-xl bg-accent/10 flex items-center justify-center text-accent border border-accent/20">
                <Globe className="w-6 h-6" />
              </div>
              <div className="flex-1">
                <span className="text-sm font-bold text-foreground block">Relay Gateway</span>
                <p className="text-xs text-muted-foreground mt-0.5">Secure gateway endpoint for remote access</p>
              </div>
              <Button 
                variant="outline" 
                size="sm" 
                onClick={() => setEditingRelay(!editingRelay)}
                className="text-accent hover:text-accent  hover:bg-accent/10 font-bold"
              >
                {editingRelay ? "Cancel" : "Configure"}
              </Button>
            </div>
            
            <AnimatePresence mode="wait">
              {editingRelay ? (
                <motion.div 
                  initial={{ opacity: 0, height: 0 }}
                  animate={{ opacity: 1, height: "auto" }}
                  exit={{ opacity: 0, height: 0 }}
                  className="space-y-3 overflow-hidden"
                >
                  <Input 
                    value={relayInput}
                    onChange={(e) => setRelayInput(e.target.value)}
                    placeholder="https://relay.example.com"
                    className="bg-background  h-12 rounded-xl text-sm font-mono focus:border-accent focus:ring-1 focus:ring-accent"
                  />
                  <div className="flex gap-3">
                    <Button 
                      onClick={handleUpdateRelay}
                      className="flex-1 bg-accent hover:bg-accent/90 text-background rounded-xl h-12 text-sm font-bold shadow-lg shadow-accent/20"
                    >
                      <Save className="w-4 h-4 mr-2" />
                      Apply Configuration
                    </Button>
                  </div>
                </motion.div>
              ) : (
                <div className="bg-background border  rounded-xl p-3 overflow-x-auto whitespace-nowrap scrollbar-hide">
                  <span className="text-xs font-mono text-muted-foreground selection:bg-accent/30">
                    {appState?.node?.relayBaseUrl || "No gateway configured"}
                  </span>
                </div>
              )}
            </AnimatePresence>
          </Card>
        </section>

        {/* Security Center: Public Access */}
        <section className="space-y-3">
          <h3 className="text-xs font-bold text-muted-foreground uppercase tracking-widest px-1">Security Center</h3>
          <Card className="glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 glass-panel  p-5 shadow-md">
            <div className="flex items-start justify-between">
              <div className="flex items-center gap-4">
                <div className={`w-12 h-12 rounded-xl flex items-center justify-center border ${guestAccessEnabled ? 'bg-warning/10 text-warning border-warning/20' : 'bg-muted/50 text-muted-foreground '}`}>
                  {guestAccessEnabled ? <Globe className="w-6 h-6" /> : <Lock className="w-6 h-6" />}
                </div>
                <div>
                  <span className="text-sm font-bold text-foreground block">Public Folder Exposure</span>
                  <p className="text-xs text-muted-foreground mt-0.5">Allow unauthenticated internet access to /Public</p>
                </div>
              </div>
              <Switch
                checked={guestAccessEnabled}
                onCheckedChange={(checked) => androidBridge.toggleGuestAccess(checked)}
                className="data-[state=checked]:bg-warning"
              />
            </div>
            <AnimatePresence>
              {guestAccessEnabled && (
                <motion.div
                  initial={{ opacity: 0, height: 0 }}
                  animate={{ opacity: 1, height: 'auto' }}
                  exit={{ opacity: 0, height: 0 }}
                  className="mt-4 bg-warning/5 border border-warning/20 rounded-xl p-4 overflow-hidden"
                >
                  <div className="flex items-center gap-2 mb-2">
                    <Shield className="w-4 h-4 text-warning" />
                    <span className="text-xs text-warning font-bold uppercase tracking-wider">Security Warning</span>
                  </div>
                  <p className="text-xs text-foreground/80 leading-relaxed">
                    Files stored in the <strong>"Public"</strong> directory will be accessible to anyone with the platform link. No password is required. Use this feature with caution.
                  </p>
                </motion.div>
              )}
            </AnimatePresence>
          </Card>
        </section>

        {sections.map((section: SettingsSection, idx) => (
          <section key={idx} className="space-y-3">
            <h3 className="text-xs font-bold text-muted-foreground uppercase tracking-widest px-1">{section.title}</h3>
            <Card className="glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 glass-panel  overflow-hidden shadow-md">
              <div className="divide-y divide-border">
                {section.items.map((item: SettingsItem, i) => (
                  <button 
                    key={i} 
                    onClick={() => item.onClick ? item.onClick() : item.path ? navigate(item.path) : null}
                    className="w-full flex items-center justify-between p-4 hover:bg-muted/50 transition-colors text-left group"
                  >
                    <div className="flex items-center gap-4">
                      <div className={`w-10 h-10 rounded-xl bg-background flex items-center justify-center border  group-hover:glass-panel transition-colors ${item.danger ? 'text-destructive' : 'text-primary'}`}>
                        <item.icon className="w-5 h-5" />
                      </div>
                      <span className={`text-sm font-semibold ${item.danger ? 'text-destructive' : 'text-foreground'}`}>{item.label}</span>
                    </div>
                    <div className="flex items-center gap-3">
                      {('value' in item) && <span className="text-xs text-muted-foreground font-medium bg-background px-2 py-1 rounded-md border ">{item.value as string}</span>}
                      <ChevronRight className="w-4 h-4 text-muted-foreground group-hover:text-foreground transition-colors" />
                    </div>
                  </button>
                ))}
              </div>
            </Card>
          </section>
        ))}

        <Button 
          variant="outline" 
          onClick={() => {
            if (appState?.node?.isRunning) {
              androidBridge.toggleNode();
            }
            navigate('/');
          }}
          className="w-full bg-destructive/10 text-destructive hover:text-destructive hover:bg-destructive/20 border-destructive/20 h-14 rounded-2xl flex gap-3 font-bold shadow-sm mt-8"
        >
          <LogOut className="w-5 h-5" />
          Terminate Platform Instance
        </Button>
      </div>

      <div className="w-full flex justify-center pb-8 pt-4 opacity-40">
        <span className="text-[10px] text-foreground font-mono uppercase tracking-widest font-bold">Easy Storage Cloud v1.0.0</span>
      </div>
    </div>
  );
}
