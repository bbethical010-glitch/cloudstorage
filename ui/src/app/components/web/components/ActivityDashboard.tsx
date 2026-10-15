import React, { useState, useEffect } from "react";
import { consoleFetch } from "../../../lib/apiUtils";

function formatBytes(bytes?: number): string {
  if (!bytes || bytes === 0) return "0 B";
  const k = 1024;
  const sizes = ['Bytes', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
}

interface AuditEvent {
  id: string;
  timestamp: number;
  actor: string;
  action: string;
  path: string;
  sizeBytes: number | null;
  status: string;
}

function formatAuditEventPlainLanguage(ev: AuditEvent): { actor: string; actionText: string; fileName: string } {
  const actor = ev.actor ? (ev.actor.length > 20 ? `${ev.actor.slice(0, 16)}…` : ev.actor) : 'Someone';
  const fileName = ev.path ? ev.path.split('/').filter(Boolean).pop() || ev.path : 'a file';
  let actionText = 'updated';
  switch (ev.action) {
    case 'FILE_UPLOAD':
      actionText = 'uploaded';
      break;
    case 'FILE_DOWNLOAD':
      actionText = 'downloaded';
      break;
    case 'FILE_DELETE':
      actionText = 'deleted';
      break;
    case 'FILE_RENAME':
      actionText = 'renamed';
      break;
    case 'FOLDER_CREATE':
      actionText = 'created folder';
      break;
    case 'SHARE_CREATED':
      actionText = 'shared';
      break;
    case 'SHARE_REVOKED':
      actionText = 'revoked link for';
      break;
    default:
      actionText = ev.action.replace('FILE_', '').replace('FOLDER_', '').toLowerCase();
  }
  return { actor, actionText, fileName };
}

interface AnalyticsSummary {
  totalUploadsCount: number;
  totalUploadsBytes: number;
  totalDownloadsCount: number;
  totalDownloadsBytes: number;
  mostUploadedExt: string;
  storageUsed: number;
  storageFree: number;
  activeSessions: number;
  eventsLast24h: number;
  hourlyUploads: number[];
  hourlyDownloads: number[];
}

export const ActivityDashboard: React.FC<{ baseUrl: string, getHeaders: any }> = ({ baseUrl, getHeaders }) => {
  const [activeTab, setActiveTab] = useState<"log" | "analytics">("log");
  const [events, setEvents] = useState<AuditEvent[]>([]);
  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);

  // Filters
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [actionFilter, setActionFilter] = useState("");
  const [searchPath, setSearchPath] = useState("");

  const fetchData = async () => {
    try {
      const params = new URLSearchParams();
      if (fromDate) params.append("from", new Date(fromDate).getTime().toString());
      if (toDate) params.append("to", new Date(toDate).getTime().toString());
      if (actionFilter) params.append("action", actionFilter);

      const [auditRes, analyticsRes] = await Promise.all([
        consoleFetch(`${baseUrl}/api/audit?${params.toString()}`, { headers: getHeaders() }),
        consoleFetch(`${baseUrl}/api/analytics/summary`, { headers: getHeaders() })
      ]);

      if (auditRes.ok) setEvents(await auditRes.json());
      if (analyticsRes.ok) setSummary(await analyticsRes.json());
    } catch (e) {
      console.error("Activity fetch error", e);
    }
  };

  useEffect(() => {
    fetchData();
    const interval = setInterval(fetchData, 30000);
    return () => clearInterval(interval);
  }, [baseUrl, fromDate, toDate, actionFilter]);

  const handleExport = () => {
    consoleFetch(`${baseUrl}/api/audit/export`, { headers: getHeaders() })
      .then(res => {
        if (!res.ok) throw new Error("Failed to export");
        return res.blob();
      })
      .then(blob => {
        const url = window.URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `audit-log-${new Date().toISOString().split("T")[0]}.csv`;
        document.body.appendChild(a);
        a.click();
        a.remove();
        window.URL.revokeObjectURL(url);
      })
      .catch(e => alert("Export failed: " + e));
  };

  const filteredEvents = events.filter(e => 
    !searchPath || (e.path && e.path.toLowerCase().includes(searchPath.toLowerCase()))
  );

  return (
    <div className="esc-card flex flex-col h-[500px]">
      <div className="p-3 border-b border-border shrink-0">
        <h3 className="text-sm font-semibold text-foreground mb-2">Activity & Analytics</h3>
        <div className="flex gap-2">
          <button
            onClick={() => setActiveTab("log")}
            className={`flex-1 py-1 text-xs font-medium rounded transition-colors ${
              activeTab === "log" ? "bg-primary text-white" : "bg-primary/10 text-primary hover:bg-primary/20"
            }`}
          >
            Audit Log
          </button>
          <button
            onClick={() => setActiveTab("analytics")}
            className={`flex-1 py-1 text-xs font-medium rounded transition-colors ${
              activeTab === "analytics" ? "bg-primary text-white" : "bg-primary/10 text-primary hover:bg-primary/20"
            }`}
          >
            Analytics
          </button>
        </div>
      </div>

      <div className="flex-1 overflow-auto p-3 flex flex-col min-h-0">
        {activeTab === "log" && (
          <div className="flex flex-col h-full space-y-2">
            <div className="flex flex-col gap-2 shrink-0">
              <div className="flex gap-2">
                <input
                  type="date"
                  value={fromDate}
                  onChange={e => setFromDate(e.target.value)}
                  className="flex-1 min-w-0 bg-surface border border-border rounded px-2 py-1 text-xs text-foreground focus:outline-none focus:border-primary"
                  title="From Date"
                />
                <input
                  type="date"
                  value={toDate}
                  onChange={e => setToDate(e.target.value)}
                  className="flex-1 min-w-0 bg-surface border border-border rounded px-2 py-1 text-xs text-foreground focus:outline-none focus:border-primary"
                  title="To Date"
                />
              </div>
              <select
                value={actionFilter}
                onChange={e => setActionFilter(e.target.value)}
                className="w-full bg-surface border border-border rounded px-2 py-1 text-xs text-foreground focus:outline-none focus:border-primary"
              >
                <option value="">All Actions</option>
                <option value="FILE_UPLOAD">Uploads</option>
                <option value="FILE_DOWNLOAD">Downloads</option>
                <option value="FILE_DELETE">Deletes</option>
                <option value="FOLDER_CREATE">Folder Create</option>
                <option value="LOGIN_SUCCESS">Logins</option>
                <option value="SHARE_CREATED">Shares</option>
              </select>
              <div className="flex gap-2">
                <input
                  type="text"
                  placeholder="Search path..."
                  value={searchPath}
                  onChange={e => setSearchPath(e.target.value)}
                  className="flex-1 min-w-0 bg-surface border border-border rounded px-2 py-1 text-xs text-foreground focus:outline-none focus:border-primary"
                />
                <button
                  onClick={handleExport}
                  className="shrink-0 bg-primary/10 hover:bg-primary/20 text-primary border border-primary/20 rounded px-2 py-1 text-xs font-medium transition-colors"
                >
                  Export
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-auto border border-border rounded-lg bg-[var(--esc-surface)]">
              <table className="w-full text-left border-collapse min-w-[400px]">
                <thead className="bg-[var(--esc-surface-hover)] sticky top-0 z-10 border-b border-border">
                  <tr>
                    <th className="p-2.5 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Time</th>
                    <th className="p-2.5 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Activity</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {filteredEvents.map(ev => {
                    const { actor, actionText, fileName } = formatAuditEventPlainLanguage(ev);
                    return (
                      <tr key={ev.id} className="hover:bg-[var(--esc-surface-hover)] transition-colors">
                        <td className="p-2.5 text-xs whitespace-nowrap text-muted-foreground font-mono w-24">
                          {new Date(ev.timestamp).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                        </td>
                        <td className="p-2.5 text-sm text-[var(--esc-ink)]">
                          <span className="font-semibold">{actor}</span>{' '}
                          <span className="text-[var(--esc-muted)]">{actionText}</span>{' '}
                          <span className="font-medium text-[var(--esc-primary)]">{fileName}</span>
                        </td>
                      </tr>
                    );
                  })}
                  {filteredEvents.length === 0 && (
                    <tr>
                      <td colSpan={2} className="p-6 text-center text-sm text-muted-foreground">
                        No activity recorded yet.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {activeTab === "analytics" && summary && (
          <div className="flex flex-col gap-3 h-full overflow-y-auto overflow-x-hidden pr-1">
            <div className="grid grid-cols-2 gap-2">
              <div className="bg-surface-hover/30 border border-border rounded-lg p-2 text-center">
                <div className="text-[10px] text-muted-foreground uppercase tracking-wider mb-1">Uploads</div>
                <div className="text-lg font-bold text-foreground leading-tight">{summary.totalUploadsCount}</div>
                <div className="text-[9px] text-primary">{formatBytes(summary.totalUploadsBytes)}</div>
              </div>
              <div className="bg-surface-hover/30 border border-border rounded-lg p-2 text-center">
                <div className="text-[10px] text-muted-foreground uppercase tracking-wider mb-1">Downloads</div>
                <div className="text-lg font-bold text-foreground leading-tight">{summary.totalDownloadsCount}</div>
                <div className="text-[9px] text-blue-500">{formatBytes(summary.totalDownloadsBytes)}</div>
              </div>
              
              <div className="bg-surface-hover/30 border border-border rounded-lg p-2 text-center">
                <div className="text-[10px] text-muted-foreground uppercase tracking-wider mb-1">Storage Used</div>
                <div className="text-lg font-bold text-foreground leading-tight">
                  {Math.round((summary.storageUsed / (summary.storageUsed + summary.storageFree)) * 100) || 0}%
                </div>
                <div className="text-[9px] text-muted-foreground">{formatBytes(summary.storageUsed)}</div>
              </div>
              <div className="bg-surface-hover/30 border border-border rounded-lg p-2 text-center">
                <div className="text-[10px] text-muted-foreground uppercase tracking-wider mb-1">Active Sessions</div>
                <div className="text-lg font-bold text-foreground leading-tight">{summary.activeSessions}</div>
                <div className="text-[9px] text-emerald-500 flex items-center justify-center gap-1">
                  <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse" /> Live
                </div>
              </div>
              
              <div className="bg-surface-hover/30 border border-border rounded-lg p-2 text-center">
                <div className="text-[10px] text-muted-foreground uppercase tracking-wider mb-1">Top File Type</div>
                <div className="text-lg font-bold text-foreground leading-tight">
                  {summary.mostUploadedExt && summary.mostUploadedExt !== "N/A" ? `.${summary.mostUploadedExt.toUpperCase()}` : "N/A"}
                </div>
              </div>
              <div className="bg-surface-hover/30 border border-border rounded-lg p-2 text-center">
                <div className="text-[10px] text-muted-foreground uppercase tracking-wider mb-1">Events (24h)</div>
                <div className="text-lg font-bold text-foreground leading-tight">{summary.eventsLast24h}</div>
              </div>
            </div>

            <div className="bg-surface-hover/30 border border-border rounded-lg p-3 mt-1 flex flex-col min-h-[120px]">
              <h4 className="text-[10px] font-semibold text-muted-foreground uppercase tracking-wider mb-2 text-center">Activity (24h)</h4>
              <div className="flex-1 flex items-end justify-between gap-0.5 pt-2">
                {summary.hourlyUploads.map((upCount, i) => {
                  const downCount = summary.hourlyDownloads[i];
                  const total = upCount + downCount;
                  const maxVal = Math.max(...summary.hourlyUploads.map((u, idx) => u + summary.hourlyDownloads[idx]), 1);
                  const heightPct = (total / maxVal) * 100;
                  const upPct = total > 0 ? (upCount / total) * 100 : 0;
                  const downPct = total > 0 ? (downCount / total) * 100 : 0;
                  
                  return (
                    <div key={i} className="flex-1 flex flex-col items-center justify-end h-full group relative">
                      <div className="w-full max-w-[8px] bg-border rounded-t-sm flex flex-col justify-end overflow-hidden" style={{ height: `${Math.max(heightPct, 4)}%` }}>
                        <div className="w-full bg-blue-500 transition-all" style={{ height: `${downPct}%` }} />
                        <div className="w-full bg-primary transition-all" style={{ height: `${upPct}%` }} />
                      </div>
                    </div>
                  );
                })}
              </div>
              <div className="flex justify-center gap-3 mt-3">
                <div className="flex items-center gap-1 text-[9px] text-muted-foreground"><div className="w-2 h-2 rounded-sm bg-primary" /> Up</div>
                <div className="flex items-center gap-1 text-[9px] text-muted-foreground"><div className="w-2 h-2 rounded-sm bg-blue-500" /> Down</div>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
