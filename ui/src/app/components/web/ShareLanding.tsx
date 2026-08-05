import React, { useEffect, useState } from 'react';
import { useParams } from 'react-router';
import { consoleFetch } from '../../lib/apiUtils';

export const ShareLanding: React.FC = () => {
  const params = useParams();
  const token = (params as any).shareCode as string || '';
  const [items, setItems] = useState<any[]>([]);
  const [path, setPath] = useState('');
  const [permission, setPermission] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);

  useEffect(() => {
    if (!token) return setError('Invalid share token');
    (async () => {
      try {
        const res = await consoleFetch(`/api/share/${encodeURIComponent(token)}/files`);
        if (res.status === 410) { setError('This share link has expired'); return; }
        if (!res.ok) { setError('Share link invalid or revoked'); return; }
        const data = await res.json();
        setItems(data.items || []);
        setPath(data.path || '');
        setPermission(data.permission || null);
      } catch (e) { setError('Failed to fetch share content'); }
    })();
  }, [token]);

  const download = async (item: any) => {
    try {
      const res = await consoleFetch(`/api/share/${encodeURIComponent(token)}/download?path=${encodeURIComponent(item.path)}`);
      if (!res.ok) throw new Error(`Download failed (${res.status})`);
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url; a.download = item.name; a.click();
      URL.revokeObjectURL(url);
    } catch (e) { alert(String(e)); }
  };

  const handleUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setUploading(true);
    try {
      const url = `/api/share/${encodeURIComponent(token)}/upload?filename=${encodeURIComponent(file.name)}`;
      const res = await fetch(url, { method: 'POST', body: file });
      if (!res.ok) throw new Error(`Upload failed (${res.status})`);
      alert('Upload succeeded');
      // refresh
      const ref = await consoleFetch(`/api/share/${encodeURIComponent(token)}/files`);
      if (ref.ok) { const data = await ref.json(); setItems(data.items || []); }
    } catch (err) { alert(String(err)); }
    setUploading(false);
    e.target.value = '';
  };

  if (error) return <div className="min-h-screen flex items-center justify-center"><div className="bg-surface p-6 rounded">{error}</div></div>;

  return (
    <div className="min-h-screen p-6">
      <div className="max-w-3xl mx-auto">
        <h2 className="text-xl font-semibold mb-3">Shared folder: {path}</h2>
        {permission === 'READ_WRITE' && (
          <div className="mb-4">
            <label className="block text-sm text-muted-foreground mb-1">Upload a file</label>
            <input type="file" onChange={handleUpload} disabled={uploading} />
          </div>
        )}
        <div className="bg-surface rounded border border-divider p-3">
          {items.length === 0 && <div className="text-sm text-muted">No files</div>}
          {items.map((it, i) => (
            <div key={i} className="flex items-center justify-between p-2 border-b last:border-b-0">
              <div>
                <div className="font-medium">{it.name}</div>
                <div className="text-xs text-muted">{it.isDirectory ? 'Folder' : `${(it.size||0)/1024/1024} MB`}</div>
              </div>
              <div>
                {!it.isDirectory && <button className="btn btn-sm" onClick={() => download(it)}>Download</button>}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

export default ShareLanding;
