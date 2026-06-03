import { motion, AnimatePresence } from "motion/react";
import QRCode from "react-qr-code";
import { useState } from "react";
import {
  X,
  Globe,
  Wifi,
  Copy,
  Share2,
  Check,
  ExternalLink,
  Shield,
  Clock,
  Settings
} from "lucide-react";
import { Button } from "../ui/button";
import { androidBridge } from "../../bridge";

type Tab = "lan" | "relay" | "permissions";

interface ShareQRDialogProps {
  open: boolean;
  onClose: () => void;
  relayBaseUrl: string;
  shareCode: string;
  lanUrl?: string;
  tunnelConnected: boolean;
}

const TABS: { id: Tab; label: string; icon: React.ReactNode; color: string; recommended?: boolean }[] = [
  { id: "lan", label: "Local", icon: <Wifi className="w-4 h-4" />, color: "var(--success)", recommended: true },
  { id: "relay", label: "Global", icon: <Globe className="w-4 h-4" />, color: "var(--highlight)" },
  { id: "permissions", label: "Settings", icon: <Settings className="w-4 h-4" />, color: "var(--primary)" },
];

export function ShareQRDialog({ open, onClose, relayBaseUrl, shareCode, lanUrl, tunnelConnected }: ShareQRDialogProps) {
  const [activeTab, setActiveTab] = useState<Tab>(lanUrl ? "lan" : "relay");
  const [copiedField, setCopiedField] = useState<string | null>(null);

  const relayUrl = relayBaseUrl
    ? `https://${relayBaseUrl.replace(/^https?:\/\//, '')}/node/${shareCode}`
    : "";

  const getQRValue = () => {
    switch (activeTab) {
      case "relay": return relayUrl;
      case "lan": return lanUrl || "";
      default: return "";
    }
  };

  const getDisplayUrl = () => {
    switch (activeTab) {
      case "relay": return relayUrl;
      case "lan": return lanUrl || "Not available";
      default: return "";
    }
  };

  const getTabDescription = () => {
    switch (activeTab) {
      case "relay": return "Access your storage securely from anywhere via the global relay network.";
      case "lan": return "Direct connection over local WiFi. Faster speeds, internet not required.";
      case "permissions": return "Manage default permissions for new connections via these links.";
    }
  };

  const isTabAvailable = (tab: Tab) => {
    if (tab === "relay") return tunnelConnected && !!relayUrl;
    if (tab === "lan") return !!lanUrl;
    return true;
  };

  const handleCopy = () => {
    const url = getDisplayUrl();
    if (!url || url === "Not available") return;
    androidBridge.copyToClipboard(url, "Link copied!");
    setCopiedField(activeTab);
    setTimeout(() => setCopiedField(null), 2000);
  };

  const handleShare = () => {
    const url = getDisplayUrl();
    if (!url || url === "Not available") return;
    
    let shareText = "";
    switch (activeTab) {
      case "relay":
        shareText = `🌐 Secure Global Access to my Storage Platform:\n${url}\n\nOpen this link in any browser to access files.`;
        break;
      case "lan":
        shareText = `📡 Secure Local Access to my Storage Platform:\n${url}\n\nNote: You must be on the same WiFi network.`;
        break;
    }
    androidBridge.shareLink(shareText);
  };

  const qrValue = getQRValue();
  const available = isTabAvailable(activeTab);

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          className="fixed inset-0 z-[100] flex items-end justify-center bg-background/80 backdrop-blur-sm"
          onClick={onClose}
        >
          <motion.div
            initial={{ y: "100%" }}
            animate={{ y: 0 }}
            exit={{ y: "100%" }}
            transition={{ type: "spring", damping: 28, stiffness: 300 }}
            className="w-full max-w-md bg-card border-t border-border rounded-t-[32px] overflow-hidden shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            {/* Handle Bar */}
            <div className="flex justify-center pt-4 pb-2">
              <div className="w-12 h-1.5 rounded-full bg-border" />
            </div>

            {/* Header */}
            <div className="flex items-center justify-between px-8 py-4">
              <h2 className="text-xl font-bold text-foreground tracking-tight">Share Center</h2>
              <Button
                variant="ghost"
                size="icon"
                onClick={onClose}
                aria-label="Close Share Center"
                className="rounded-full hover:bg-muted h-10 w-10 text-muted-foreground"
              >
                <X className="w-5 h-5" />
              </Button>
            </div>

            {/* Tabs */}
            <div className="flex gap-2 px-8 pb-6">
              {TABS.map((tab) => {
                const isActive = activeTab === tab.id;
                const isAvail = isTabAvailable(tab.id);
                return (
                  <button
                    key={tab.id}
                    role="tab"
                    aria-selected={isActive}
                    onClick={() => isAvail && setActiveTab(tab.id)}
                    className={`flex-1 relative flex items-center justify-center gap-2 py-3 rounded-xl text-xs font-bold transition-all duration-200 border ${
                      isActive
                        ? "text-foreground shadow-md bg-background border-border"
                        : isAvail
                        ? "bg-background/50 text-muted-foreground border-transparent hover:text-foreground hover:bg-muted/50"
                        : "bg-muted/30 text-muted-foreground/50 border-transparent cursor-not-allowed"
                    }`}
                  >
                    <span style={{ color: isActive ? tab.color : 'inherit' }}>{tab.icon}</span>
                    {tab.label}
                    {tab.recommended && (
                      <span className="absolute -top-2.5 -right-2 bg-gradient-to-r from-warning to-orange-500 text-background text-[9px] px-2 py-0.5 rounded-full font-extrabold shadow-sm">
                        FAST
                      </span>
                    )}
                    {!isAvail && (
                      <span className="text-[9px] bg-destructive/10 text-destructive px-1.5 py-0.5 rounded-full font-bold ml-1">OFF</span>
                    )}
                  </button>
                );
              })}
            </div>

            {/* Content */}
            <div className="px-8 pb-8 min-h-[380px]">
              {/* Description */}
              <p className="text-xs text-muted-foreground text-center mb-6 leading-relaxed px-4">
                {getTabDescription()}
              </p>

              {activeTab === 'permissions' ? (
                <motion.div
                  initial={{ opacity: 0, scale: 0.95 }}
                  animate={{ opacity: 1, scale: 1 }}
                  className="space-y-4"
                >
                  <div className="bg-background rounded-2xl p-4 border border-border">
                    <div className="flex items-center gap-3 mb-2">
                      <Shield className="w-5 h-5 text-primary" />
                      <h3 className="font-semibold text-sm text-foreground">Default Role</h3>
                    </div>
                    <p className="text-xs text-muted-foreground mb-4">New connections via share links will be assigned this role.</p>
                    <select className="w-full bg-card border border-border text-sm text-foreground rounded-xl px-4 py-3 outline-none focus:ring-2 focus:ring-primary focus:border-transparent appearance-none">
                      <option value="viewer">Viewer (Read Only)</option>
                      <option value="contributor">Contributor (Upload)</option>
                      <option value="manager">Manager (Edit & Delete)</option>
                    </select>
                  </div>
                  
                  <div className="bg-background rounded-2xl p-4 border border-border">
                    <div className="flex items-center gap-3 mb-2">
                      <Clock className="w-5 h-5 text-warning" />
                      <h3 className="font-semibold text-sm text-foreground">Link Expiration</h3>
                    </div>
                    <p className="text-xs text-muted-foreground mb-4">Automatically invalidate links after a duration.</p>
                    <select className="w-full bg-card border border-border text-sm text-foreground rounded-xl px-4 py-3 outline-none focus:ring-2 focus:ring-primary focus:border-transparent appearance-none">
                      <option value="never">Never Expire (Device Lifecycle)</option>
                      <option value="1hr">1 Hour</option>
                      <option value="24hr">24 Hours</option>
                    </select>
                  </div>
                </motion.div>
              ) : (
                <>
                  {/* QR Code */}
                  {available && qrValue ? (
                    <motion.div
                      key={activeTab}
                      initial={{ opacity: 0, scale: 0.95 }}
                      animate={{ opacity: 1, scale: 1 }}
                      transition={{ duration: 0.25 }}
                      className="flex justify-center mb-6"
                    >
                      <div className="bg-card p-5 rounded-[2rem] shadow-2xl shadow-primary/5 border border-border">
                        <QRCode
                          value={qrValue}
                          size={180}
                          level="Q"
                          bgColor="transparent"
                          fgColor="currentColor"
                          className="text-foreground"
                        />
                      </div>
                    </motion.div>
                  ) : (
                    <div className="flex flex-col items-center justify-center py-12 mb-6 bg-muted/20 rounded-[2rem] border border-border border-dashed">
                      <div className="w-16 h-16 rounded-full bg-muted flex items-center justify-center mb-4">
                        {activeTab === "relay" ? (
                          <Globe className="w-8 h-8 text-muted-foreground" />
                        ) : (
                          <Wifi className="w-8 h-8 text-muted-foreground" />
                        )}
                      </div>
                      <p className="text-base font-bold text-foreground">
                        {activeTab === "relay" ? "Global Gateway Offline" : "No Network Address"}
                      </p>
                      <p className="text-xs text-muted-foreground mt-2 max-w-[200px] text-center">
                        {activeTab === "relay" ? "Start the platform and wait for global gateway connection." : "Connect your device to a local WiFi network first."}
                      </p>
                    </div>
                  )}

                  {/* URL Display */}
                  {available && qrValue && (
                    <div className="bg-background border border-border rounded-xl p-4 mb-6 flex items-center gap-3">
                      <ExternalLink className="w-4 h-4 text-muted-foreground shrink-0" />
                      <span className="text-xs font-mono text-muted-foreground break-all flex-1 leading-relaxed selection:bg-primary/30">
                        {getDisplayUrl()}
                      </span>
                    </div>
                  )}

                  {/* Action Buttons */}
                  {available && qrValue && (
                    <div className="flex gap-4">
                      <Button
                        onClick={handleCopy}
                        variant="secondary"
                        className="flex-1 h-14 rounded-xl text-sm font-bold flex items-center justify-center gap-2 transition-all shadow-sm bg-muted/50 hover:bg-muted text-foreground border border-transparent"
                      >
                        {copiedField === activeTab ? (
                          <><Check className="w-4 h-4 text-success" /> Copied</>
                        ) : (
                          <><Copy className="w-4 h-4" /> Copy Link</>
                        )}
                      </Button>
                      <Button
                        onClick={handleShare}
                        className="flex-1 h-14 rounded-xl bg-primary hover:bg-primary/90 text-primary-foreground text-sm font-bold flex items-center justify-center gap-2 transition-all shadow-xl shadow-primary/20"
                      >
                        <Share2 className="w-4 h-4" /> Share Access
                      </Button>
                    </div>
                  )}
                </>
              )}

              {/* Host Dependency Notice */}
              <div className="mt-8 text-center pt-6 border-t border-border">
                <p className="text-xs font-medium text-muted-foreground">
                  Shared access is granted only while this device remains online.
                </p>
              </div>
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
