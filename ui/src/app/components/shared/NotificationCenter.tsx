import { useState, useContext } from "react";
import { motion, AnimatePresence } from "motion/react";
import { 
  Bell, 
  CheckCircle2, 
  AlertTriangle, 
  Info,
  X,
  Trash2,
  Check
} from "lucide-react";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Badge } from "../ui/badge";
import { ActivityFeedContext } from "../../contexts";

export function NotificationCenter() {
  const activityFeed = useContext(ActivityFeedContext);
  const [clearedIds, setClearedIds] = useState<Set<number>>(new Set());

  // Merge system notifications (mocked) with real activity feed
  const systemAlerts = [
    { id: 1001, timestamp: Date.now() - 3600000, type: 'info', title: 'Platform Updated', message: 'Easy Storage Cloud was updated to version 1.0.0.' },
    { id: 1002, timestamp: Date.now() - 86400000, type: 'warn', title: 'Storage Nearing Capacity', message: 'You have used 85% of your allocated storage space.' },
  ];

  const activities = activityFeed.map(feed => ({
    id: feed.timestamp,
    timestamp: feed.timestamp,
    type: feed.action === 'delete' || feed.action === 'bulk_delete' ? 'warn' : 'info',
    title: `File ${feed.action}`,
    message: `${feed.actor} ${feed.action} ${feed.fileName}`,
  }));

  const allNotifications = [...systemAlerts, ...activities]
    .filter(n => !clearedIds.has(n.id))
    .sort((a, b) => b.timestamp - a.timestamp);

  const getIcon = (type: string) => {
    switch (type) {
      case 'info': return <Info className="w-5 h-5 text-primary" />;
      case 'warn': return <AlertTriangle className="w-5 h-5 text-warning" />;
      case 'error': return <X className="w-5 h-5 text-destructive" />;
      case 'success': return <CheckCircle2 className="w-5 h-5 text-success" />;
      default: return <Bell className="w-5 h-5 text-muted-foreground" />;
    }
  };

  const clearAll = () => {
    setClearedIds(new Set(allNotifications.map(n => n.id)));
  };

  const clearOne = (id: number) => {
    setClearedIds(prev => new Set(prev).add(id));
  };

  const formatTime = (ts: number) => {
    const secs = Math.floor((Date.now() - ts) / 1000);
    if (secs < 60) return 'Just now';
    if (secs < 3600) return `${Math.floor(secs / 60)}m ago`;
    if (secs < 86400) return `${Math.floor(secs / 3600)}h ago`;
    return `${Math.floor(secs / 86400)}d ago`;
  };

  return (
    <div className="w-full max-w-md bg-background border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col h-[500px]">
      <div className="p-4 bg-card border-b border-border flex items-center justify-between z-10">
        <div className="flex items-center gap-2">
          <Bell className="w-5 h-5 text-foreground" />
          <h2 className="font-bold text-foreground">Notifications</h2>
          {allNotifications.length > 0 && (
            <Badge variant="default" className="bg-primary text-primary-foreground ml-2 px-2 py-0.5 text-xs">
              {allNotifications.length}
            </Badge>
          )}
        </div>
        {allNotifications.length > 0 && (
          <Button variant="ghost" size="sm" onClick={clearAll} className="h-8 text-xs font-semibold text-muted-foreground hover:text-foreground">
            Clear All
          </Button>
        )}
      </div>

      <div className="flex-1 overflow-y-auto p-4 space-y-3 bg-background">
        <AnimatePresence mode="popLayout">
          {allNotifications.length > 0 ? (
            allNotifications.map(notification => (
              <motion.div
                key={notification.id}
                layout
                initial={{ opacity: 0, scale: 0.95, y: 10 }}
                animate={{ opacity: 1, scale: 1, y: 0 }}
                exit={{ opacity: 0, scale: 0.95, x: -20 }}
                transition={{ duration: 0.2 }}
              >
                <Card className="p-4 bg-card border-border shadow-sm flex items-start gap-4 relative group">
                  <div className={`p-2 rounded-xl border shrink-0 ${
                    notification.type === 'warn' ? 'bg-warning/10 border-warning/20' : 
                    notification.type === 'info' ? 'bg-primary/10 border-primary/20' : 
                    'bg-muted border-border'
                  }`}>
                    {getIcon(notification.type)}
                  </div>
                  <div className="flex-1 min-w-0 pr-6">
                    <div className="flex justify-between items-baseline mb-1">
                      <h4 className="font-semibold text-sm text-foreground truncate">{notification.title}</h4>
                      <span className="text-[10px] text-muted-foreground font-medium shrink-0 ml-2">
                        {formatTime(notification.timestamp)}
                      </span>
                    </div>
                    <p className="text-xs text-muted-foreground leading-relaxed">
                      {notification.message}
                    </p>
                  </div>
                  <button 
                    onClick={() => clearOne(notification.id)}
                    className="absolute top-3 right-3 p-1.5 rounded-md text-muted-foreground hover:bg-muted opacity-0 group-hover:opacity-100 transition-opacity"
                  >
                    <X className="w-4 h-4" />
                  </button>
                </Card>
              </motion.div>
            ))
          ) : (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              className="flex flex-col items-center justify-center h-full text-center py-12"
            >
              <div className="w-16 h-16 rounded-2xl bg-muted/50 flex items-center justify-center mb-4 border border-border/50">
                <Check className="w-8 h-8 text-muted-foreground" />
              </div>
              <h3 className="font-bold text-foreground text-sm">All caught up!</h3>
              <p className="text-xs text-muted-foreground mt-1 max-w-[200px]">You have no new notifications.</p>
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}
