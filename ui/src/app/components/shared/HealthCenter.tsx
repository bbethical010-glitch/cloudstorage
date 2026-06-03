import { useContext } from "react";
import { motion } from "motion/react";
import { 
  Activity,
  HardDrive,
  Wifi,
  Shield,
  Server,
  Globe,
  CheckCircle2,
  AlertTriangle,
  XCircle,
  RefreshCw
} from "lucide-react";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Progress } from "../ui/progress";
import { AppStateContext } from "../../contexts";

export function HealthCenter() {
  const ctx = useContext(AppStateContext);
  const appState = ctx?.state;

  // Calculate Health Metrics
  const isOnline = appState?.node?.isRunning ?? false;
  const isTunnelConnected = appState?.node?.tunnelStatus === 'Connected';
  const hasStorage = !!appState?.node?.folderName;
  const storageTotal = appState?.storage?.totalBytes || 0;
  const storageUsed = appState?.storage?.usedBytes || 0;
  const storageFree = Math.max(0, storageTotal - storageUsed);
  const storagePercent = storageTotal > 0 ? (storageUsed / storageTotal) * 100 : 0;
  
  // Health Score Calculation (0-100)
  let healthScore = 0;
  const checks = [
    {
      id: 'service',
      name: 'Platform Service',
      description: 'Core platform service running',
      icon: <Server className="w-4 h-4" />,
      status: isOnline ? 'pass' : 'fail',
      weight: 25
    },
    {
      id: 'storage',
      name: 'Storage Capacity',
      description: 'Available storage space',
      icon: <HardDrive className="w-4 h-4" />,
      status: !hasStorage ? 'fail' : storagePercent > 90 ? 'warn' : 'pass',
      weight: 25
    },
    {
      id: 'network',
      name: 'Local Network',
      description: 'Local network connectivity',
      icon: <Wifi className="w-4 h-4" />,
      status: isOnline ? 'pass' : 'fail', // Assuming if it's online, local network is bound
      weight: 20
    },
    {
      id: 'reachability',
      name: 'Global Reachability',
      description: 'Secure tunnel connection',
      icon: <Globe className="w-4 h-4" />,
      status: isTunnelConnected ? 'pass' : (isOnline ? 'warn' : 'fail'),
      weight: 15
    },
    {
      id: 'permissions',
      name: 'Storage Access',
      description: 'Read/write permissions granted',
      icon: <Shield className="w-4 h-4" />,
      status: hasStorage ? 'pass' : 'fail',
      weight: 15
    }
  ];

  checks.forEach(check => {
    if (check.status === 'pass') healthScore += check.weight;
    if (check.status === 'warn') healthScore += (check.weight * 0.5);
  });

  const getStatusColor = (status: string) => {
    switch(status) {
      case 'pass': return 'text-success bg-success/10 border-success/30';
      case 'warn': return 'text-warning bg-warning/10 border-warning/30';
      case 'fail': return 'text-destructive bg-destructive/10 border-destructive/30';
      default: return 'text-muted-foreground bg-muted border-border';
    }
  };

  const getStatusIcon = (status: string) => {
    switch(status) {
      case 'pass': return <CheckCircle2 className="w-5 h-5 text-success" />;
      case 'warn': return <AlertTriangle className="w-5 h-5 text-warning" />;
      case 'fail': return <XCircle className="w-5 h-5 text-destructive" />;
      default: return null;
    }
  };

  let overallStatus = 'Excellent';
  let overallColor = 'text-success';
  if (healthScore < 50) {
    overallStatus = 'Critical';
    overallColor = 'text-destructive';
  } else if (healthScore < 80) {
    overallStatus = 'Needs Attention';
    overallColor = 'text-warning';
  }

  return (
    <div className="w-full max-w-2xl mx-auto space-y-6">
      <Card className="bg-card border-border overflow-hidden relative p-8">
        <div className={`absolute top-0 left-0 w-full h-1 bg-gradient-to-r ${
          healthScore >= 80 ? 'from-success to-success/50' : 
          healthScore >= 50 ? 'from-warning to-warning/50' : 
          'from-destructive to-destructive/50'
        }`} />
        
        <div className="flex flex-col md:flex-row items-center gap-8">
          <div className="relative w-32 h-32 flex items-center justify-center shrink-0">
            <svg className="w-full h-full -rotate-90">
              <circle cx="50%" cy="50%" r="45%" fill="transparent" stroke="var(--border)" strokeWidth="8" />
              <motion.circle
                cx="50%" cy="50%" r="45%" fill="transparent" 
                stroke={healthScore >= 80 ? 'var(--success)' : healthScore >= 50 ? 'var(--warning)' : 'var(--destructive)'} 
                strokeWidth="8"
                strokeDasharray={283}
                initial={{ strokeDashoffset: 283 }}
                animate={{ strokeDashoffset: 283 * (1 - healthScore / 100) }}
                transition={{ duration: 1.5, ease: "easeOut" }}
                strokeLinecap="round"
              />
            </svg>
            <div className="absolute inset-0 flex flex-col items-center justify-center">
              <span className={`text-3xl font-extrabold ${overallColor}`}>{Math.round(healthScore)}</span>
            </div>
          </div>
          
          <div className="flex-1 text-center md:text-left">
            <h2 className="text-2xl font-bold text-foreground mb-2">System Health: {overallStatus}</h2>
            <p className="text-muted-foreground text-sm leading-relaxed max-w-md">
              {healthScore >= 80 
                ? "Your platform is operating optimally. All systems are fully functional." 
                : healthScore >= 50 
                ? "Your platform is running, but some systems need attention to ensure optimal performance." 
                : "Your platform is experiencing critical issues. Please resolve the failing checks below."}
            </p>
            <Button variant="outline" className="mt-4 gap-2 bg-background hover:bg-muted">
              <RefreshCw className="w-4 h-4" /> Run Diagnostics
            </Button>
          </div>
        </div>
      </Card>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        {checks.map((check) => (
          <Card key={check.id} className={`p-4 border ${getStatusColor(check.status)} bg-background transition-colors`}>
            <div className="flex items-start gap-4">
              <div className={`p-2 rounded-lg border ${getStatusColor(check.status)} shrink-0`}>
                {check.icon}
              </div>
              <div className="flex-1 min-w-0">
                <div className="flex justify-between items-center mb-1">
                  <h3 className="font-semibold text-foreground text-sm truncate">{check.name}</h3>
                  {getStatusIcon(check.status)}
                </div>
                <p className="text-xs text-muted-foreground">{check.description}</p>
                
                {/* Actionable Resolution */}
                {check.status === 'fail' && (
                  <Button variant="link" className="px-0 h-auto text-xs text-destructive hover:text-destructive/80 mt-2 font-semibold">
                    Resolve Issue &rarr;
                  </Button>
                )}
                {check.status === 'warn' && (
                  <Button variant="link" className="px-0 h-auto text-xs text-warning hover:text-warning/80 mt-2 font-semibold">
                    Review Settings &rarr;
                  </Button>
                )}
              </div>
            </div>
          </Card>
        ))}
      </div>
    </div>
  );
}
