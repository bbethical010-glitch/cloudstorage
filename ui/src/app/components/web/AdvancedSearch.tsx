import React, { useState, useEffect } from 'react';
import { consoleFetch } from '../../lib/apiUtils';

type Props = {
  baseUrl: string;
  onResults: (items: any[], total: number, hasMore: boolean, offset: number) => void;
  tokenHeaders: Record<string, string>;
}

const MB = 1024 * 1024;

const AdvancedSearch: React.FC<Props> = ({ baseUrl, onResults, tokenHeaders }) => {
  const [mode, setMode] = useState<'simple'|'advanced'>('simple');
  const [q, setQ] = useState('');
  const [extensions, setExtensions] = useState<{[k:string]: boolean}>({
    images: false, videos: false, documents: false, audio: false, archives: false
  });
  const [minSizeMb, setMinSizeMb] = useState<string>('');
  const [maxSizeMb, setMaxSizeMb] = useState<string>('');
  const [modifiedAfter, setModifiedAfter] = useState<string>('');
  const [modifiedBefore, setModifiedBefore] = useState<string>('');
  const [offset, setOffset] = useState(0);
  const [limit, setLimit] = useState(50);
  const [loading, setLoading] = useState(false);

  const mapChipsToExts = (): string[] => {
    const out: string[] = [];
    if (extensions.images) out.push('png','jpg','jpeg','gif','webp');
    if (extensions.videos) out.push('mp4','mkv','mov','webm');
    if (extensions.documents) out.push('pdf','docx','doc','txt','md','xls','xlsx');
    if (extensions.audio) out.push('mp3','wav','ogg','m4a');
    if (extensions.archives) out.push('zip','tar','gz','rar');
    return out;
  }

  useEffect(() => { setOffset(0); }, [q, extensions, minSizeMb, maxSizeMb, modifiedAfter, modifiedBefore]);

  const runSearch = async (more: boolean = false) => {
    setLoading(true);
    const off = more ? offset : 0;
    const exts = mapChipsToExts();
    const params = new URLSearchParams();
    if (q.trim()) params.set('q', q.trim());
    if (exts.length) params.set('ext', exts.join(','));
    if (minSizeMb) params.set('minSize', String(Math.floor(Number(minSizeMb) * MB)));
    if (maxSizeMb) params.set('maxSize', String(Math.floor(Number(maxSizeMb) * MB)));
    if (modifiedAfter) params.set('modifiedAfter', String(new Date(modifiedAfter).getTime()));
    if (modifiedBefore) params.set('modifiedBefore', String(new Date(modifiedBefore).getTime()));
    params.set('offset', String(off));
    params.set('limit', String(limit));

    try {
      const res = await consoleFetch(`${baseUrl}/api/search?${params.toString()}`, { headers: tokenHeaders });
      if (!res.ok) {
        console.error('search failed', res.status);
        setLoading(false);
        return;
      }
      const data = await res.json();
      const items = data.items || [];
      const total = data.total || 0;
      const hasMore = !!data.hasMore;
      onResults(items, total, hasMore, off + items.length);
      if (!more) setOffset(items.length);
      else setOffset(prev => prev + items.length);
    } catch (e) {
      console.error('search error', e);
    } finally { setLoading(false); }
  }

  return (
    <div className="p-3 bg-surface rounded border border-divider">
      <div className="flex items-center gap-2 mb-2">
        <div className="flex-1">
          <input value={q} onChange={(e) => setQ(e.target.value)} className="input input-bordered w-full" placeholder="Search files by name..." />
        </div>
        <div className="flex gap-2">
          <button onClick={() => setMode(mode === 'simple' ? 'advanced' : 'simple')} className="btn">{mode === 'simple' ? 'Advanced' : 'Simple'}</button>
          <button onClick={() => runSearch(false)} className="btn btn-primary">Search</button>
          <button onClick={() => { setQ(''); setExtensions({images:false,videos:false,documents:false,audio:false,archives:false}); setMinSizeMb(''); setMaxSizeMb(''); setModifiedAfter(''); setModifiedBefore(''); onResults([],0,false,0); }} className="btn">Clear</button>
        </div>
      </div>
      {mode === 'advanced' && (
        <div>
          <div className="mb-2">
            <div className="text-xs text-muted mb-1">File types</div>
            <div className="flex gap-2">
              {['images','videos','documents','audio','archives'].map(k => (
                <button key={k} onClick={() => setExtensions(prev => ({...prev, [k]: !prev[k]}))} className={`px-3 py-1 rounded ${extensions[k] ? 'bg-primary text-white' : 'bg-surface'}`}>{k}</button>
              ))}
            </div>
          </div>
          <div className="mb-2 grid grid-cols-2 gap-2">
            <div>
              <label className="text-xs text-muted">Min size (MB)</label>
              <input type="number" value={minSizeMb} onChange={(e) => setMinSizeMb(e.target.value)} className="input input-bordered w-full" />
            </div>
            <div>
              <label className="text-xs text-muted">Max size (MB)</label>
              <input type="number" value={maxSizeMb} onChange={(e) => setMaxSizeMb(e.target.value)} className="input input-bordered w-full" />
            </div>
          </div>
          <div className="mb-2 grid grid-cols-2 gap-2">
            <div>
              <label className="text-xs text-muted">Modified after</label>
              <input type="date" value={modifiedAfter} onChange={(e) => setModifiedAfter(e.target.value)} className="input input-bordered w-full" />
            </div>
            <div>
              <label className="text-xs text-muted">Modified before</label>
              <input type="date" value={modifiedBefore} onChange={(e) => setModifiedBefore(e.target.value)} className="input input-bordered w-full" />
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

export default AdvancedSearch;
