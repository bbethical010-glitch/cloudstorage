import { motion } from "motion/react";
import { Copy, QrCode, Share2, Shield, Calendar, Clock, ChevronLeft } from "lucide-react";
import { Button } from "../ui/button";
import { Card } from "../ui/card";
import { Input } from "../ui/input";
import { Switch } from "../ui/switch";
import { useNavigate } from "react-router";
import { toast } from "sonner";
import { androidBridge } from "../../bridge";

export function ShareLinkScreen() {
  const navigate = useNavigate();
  const shareUrl = "https://easystorage/abc123";

  const copyUrl = () => {
    androidBridge.copyToClipboard(shareUrl, "Link copied!");
  };

  const shareLink = () => {
    androidBridge.shareLink(`Access my platform securely:\n${shareUrl}`);
  };

  return (
    <div className="min-h-screen bg-background text-foreground p-6 pb-32">
      <div className="flex items-center gap-4 mb-8">
        <Button 
          variant="ghost" 
          size="icon" 
          onClick={() => navigate(-1)}
          className="rounded-full hover:bg-muted text-muted-foreground hover:text-foreground"
        >
          <ChevronLeft className="w-6 h-6" />
        </Button>
        <h1 className="text-xl font-bold tracking-tight">Share Access</h1>
      </div>

      <div className="space-y-6">
        <Card className="bg-card border-border p-6 shadow-xl shadow-black/10">
          <p className="text-xs font-bold text-muted-foreground uppercase tracking-widest mb-4">Your Platform Link</p>
          <div className="flex items-center gap-3 bg-background p-4 rounded-xl border border-border mb-6">
            <span className="flex-1 text-sm font-medium truncate text-muted-foreground selection:bg-primary/30">{shareUrl}</span>
            <Button variant="ghost" size="icon" onClick={copyUrl} className="text-primary hover:text-primary hover:bg-primary/10">
              <Copy className="w-4 h-4" />
            </Button>
          </div>

          <div className="grid grid-cols-2 gap-4">
            <Button onClick={shareLink} className="h-12 bg-primary hover:bg-primary/90 text-primary-foreground rounded-xl font-bold flex gap-2 shadow-lg shadow-primary/20">
              <Share2 className="w-4 h-4" />
              Share Link
            </Button>
            <Button variant="outline" className="h-12 border-border bg-transparent hover:bg-muted text-foreground rounded-xl font-bold flex gap-2">
              <QrCode className="w-4 h-4" />
              QR Code
            </Button>
          </div>
        </Card>

        <Card className="bg-card border-border p-6 space-y-6 shadow-xl shadow-black/10">
          <h3 className="text-xs font-bold tracking-widest text-muted-foreground uppercase">Security Settings</h3>
          
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-4">
              <div className="w-10 h-10 rounded-xl bg-primary/10 border border-primary/20 flex items-center justify-center">
                <Shield className="w-5 h-5 text-primary" />
              </div>
              <div>
                <p className="text-sm font-bold text-foreground">Password Protect</p>
                <p className="text-xs text-muted-foreground mt-0.5">Require password to access</p>
              </div>
            </div>
            <Switch />
          </div>

          <div className="flex items-center justify-between">
            <div className="flex items-center gap-4">
              <div className="w-10 h-10 rounded-xl bg-highlight/10 border border-highlight/20 flex items-center justify-center">
                <Calendar className="w-5 h-5 text-highlight" />
              </div>
              <div>
                <p className="text-sm font-bold text-foreground">Link Expiration</p>
                <p className="text-xs text-muted-foreground mt-0.5">Link expires in 24 hours</p>
              </div>
            </div>
            <Button variant="ghost" size="sm" className="text-highlight text-xs font-bold hover:bg-highlight/10 px-3">CHANGE</Button>
          </div>
        </Card>
      </div>

      {/* Decorative background element */}
      <div className="fixed bottom-0 left-0 w-full h-64 bg-gradient-to-t from-primary/5 to-transparent pointer-events-none -z-10" />
    </div>
  );
}
