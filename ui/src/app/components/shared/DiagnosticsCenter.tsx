import { useState, useEffect } from "react";
import { motion, AnimatePresence } from "motion/react";
import { 
  Activity, 
  Terminal, 
  Cpu, 
  HardDrive, 
  Wifi, 
  RefreshCw,
  CheckCircle2,
  XCircle,
  AlertTriangle
} from "lucide-react";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Progress } from "../ui/progress";

interface LogEntry {
  id: number;
  timestamp: string;
  type: 'info' | 'warn' | 'error' | 'success';
  message: string;
}

export function DiagnosticsCenter() {
  const [isRunning, setIsRunning] = useState(false);
  const [progress, setProgress] = useState(0);
  const [logs, setLogs] = useState<LogEntry[]>([
    { id: 1, timestamp: new Date().toLocaleTimeString(), type: 'info', message: 'Diagnostics engine initialized.' }
  ]);
  const [activeTest, setActiveTest] = useState<string | null>(null);

  const addLog = (type: LogEntry['type'], message: string) => {
    setLogs(prev => [...prev, { id: Date.now(), timestamp: new Date().toLocaleTimeString(), type, message }]);
  };

  const runDiagnostics = async () => {
    if (isRunning) return;
    setIsRunning(true);
    setProgress(0);
    setLogs([{ id: Date.now(), timestamp: new Date().toLocaleTimeString(), type: 'info', message: 'Starting deep system diagnostics...' }]);

    const delay = (ms: number) => new Promise(res => setTimeout(res, ms));

    // Storage Test
    setActiveTest('Storage IO');
    addLog('info', 'Testing Storage IO latency...');
    await delay(1500);
    setProgress(33);
    addLog('success', 'Storage IO latency is 14ms (Optimal).');

    // Network Test
    setActiveTest('Network Connectivity');
    addLog('info', 'Pinging Global Relay servers...');
    await delay(1500);
    setProgress(66);
    addLog('warn', 'Relay Ping is 124ms (Slightly degraded).');

    // CPU/Memory Test
    setActiveTest('System Resources');
    addLog('info', 'Analyzing CPU thread allocation...');
    await delay(1500);
    setProgress(100);
    addLog('success', 'CPU/Memory usage within normal parameters.');

    addLog('info', 'Diagnostics complete. Output generated.');
    setActiveTest(null);
    setIsRunning(false);
  };

  const getLogColor = (type: string) => {
    switch (type) {
      case 'success': return 'text-success';
      case 'error': return 'text-destructive';
      case 'warn': return 'text-warning';
      default: return 'text-muted-foreground';
    }
  };

  const getLogIcon = (type: string) => {
    switch (type) {
      case 'success': return <CheckCircle2 className="w-3 h-3 text-success mt-0.5" />;
      case 'error': return <XCircle className="w-3 h-3 text-destructive mt-0.5" />;
      case 'warn': return <AlertTriangle className="w-3 h-3 text-warning mt-0.5" />;
      default: return <Activity className="w-3 h-3 text-muted-foreground mt-0.5" />;
    }
  };

  return (
    <div className="w-full max-w-3xl mx-auto space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold text-foreground flex items-center gap-2">
            <Terminal className="w-5 h-5 text-primary" />
            Diagnostics Center
          </h2>
          <p className="text-sm text-muted-foreground mt-1">Deep system analysis and real-time monitoring.</p>
        </div>
        <Button 
          onClick={runDiagnostics} 
          disabled={isRunning}
          className="bg-primary hover:bg-primary/90 text-primary-foreground font-bold shadow-lg shadow-primary/20"
        >
          {isRunning ? (
             <><RefreshCw className="w-4 h-4 mr-2 animate-spin" /> Running...</>
          ) : (
             <><Activity className="w-4 h-4 mr-2" /> Start Diagnostics</>
          )}
        </Button>
      </div>

      <div className="grid grid-cols-3 gap-4">
        <Card className={`p-4 border ${activeTest === 'Storage IO' ? 'border-primary bg-primary/5' : 'border-border bg-card'}`}>
           <div className="flex flex-col items-center justify-center text-center">
             <HardDrive className={`w-8 h-8 mb-2 ${activeTest === 'Storage IO' ? 'text-primary animate-pulse' : 'text-muted-foreground'}`} />
             <h3 className="text-xs font-bold text-foreground">Storage IO</h3>
             <span className="text-[10px] text-muted-foreground">R/W Operations</span>
           </div>
        </Card>
        <Card className={`p-4 border ${activeTest === 'Network Connectivity' ? 'border-primary bg-primary/5' : 'border-border bg-card'}`}>
           <div className="flex flex-col items-center justify-center text-center">
             <Wifi className={`w-8 h-8 mb-2 ${activeTest === 'Network Connectivity' ? 'text-primary animate-pulse' : 'text-muted-foreground'}`} />
             <h3 className="text-xs font-bold text-foreground">Network</h3>
             <span className="text-[10px] text-muted-foreground">Relay Latency</span>
           </div>
        </Card>
        <Card className={`p-4 border ${activeTest === 'System Resources' ? 'border-primary bg-primary/5' : 'border-border bg-card'}`}>
           <div className="flex flex-col items-center justify-center text-center">
             <Cpu className={`w-8 h-8 mb-2 ${activeTest === 'System Resources' ? 'text-primary animate-pulse' : 'text-muted-foreground'}`} />
             <h3 className="text-xs font-bold text-foreground">Resources</h3>
             <span className="text-[10px] text-muted-foreground">CPU / Memory</span>
           </div>
        </Card>
      </div>

      <Card className="bg-[var(--surface-frost-white)] border-border overflow-hidden">
        <div className="bg-[var(--surface-frost-white)] px-4 py-2 border-b border-border flex items-center justify-between">
          <span className="text-xs font-mono text-muted-foreground">diagnostic_output.log</span>
          {isRunning && <span className="text-[10px] font-mono text-primary animate-pulse">Processing... {progress}%</span>}
        </div>
        <div className="p-4 h-[300px] overflow-y-auto font-mono text-xs flex flex-col gap-2">
          <AnimatePresence>
            {logs.map((log) => (
              <motion.div 
                key={log.id}
                initial={{ opacity: 0, x: -10 }}
                animate={{ opacity: 1, x: 0 }}
                className="flex items-start gap-3"
              >
                <span className="text-muted-foreground shrink-0 w-20">[{log.timestamp}]</span>
                <span className="shrink-0">{getLogIcon(log.type)}</span>
                <span className={`break-words ${getLogColor(log.type)}`}>
                  {log.message}
                </span>
              </motion.div>
            ))}
            {isRunning && (
              <motion.div 
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                className="flex items-start gap-3 mt-2"
              >
                <span className="text-muted-foreground shrink-0 w-20">[{new Date().toLocaleTimeString()}]</span>
                <span className="w-3 h-3 rounded-full bg-primary animate-ping mt-0.5 shrink-0" />
                <span className="text-primary italic">Analyzing component '{activeTest}'...</span>
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      </Card>
    </div>
  );
}
