import React, { useState, useEffect } from 'react';
import { consoleFetch } from '../../lib/apiUtils';

type Props = {
  baseUrl: string;
  onResults: (items: any[], total: number, hasMore: boolean, offset: number, queryStr: string) => void;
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
    const queryTerm = q.trim();
    setLoading(true);
    const off = more ? offset : 0;
    const exts = mapChipsToExts();
    const params = new URLSearchParams();
    if (queryTerm) params.set('q', queryTerm);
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
      const total = data.total || items.length;
      const hasMore = !!data.hasMore;
      onResults(items, total, hasMore, off + items.length, queryTerm);
      if (!more) setOffset(items.length);
      else setOffset(prev => prev + items.length);
    } catch (e) {
      console.error('search error', e);
    } finally { 
      setLoading(false); 
    }
  };

  const handleClear = () => {
    setQ('');
    setExtensions({ images: false, videos: false, documents: false, audio: false, archives: false });
    setMinSizeMb('');
    setMaxSizeMb('');
    setModifiedAfter('');
    setModifiedBefore('');
    onResults([], 0, false, 0, '');
  };

  return (
    <div className="p-3 bg-surface rounded-xl border border-border shadow-sm mb-4">
      <div className="flex items-center gap-2">
        <div className="flex-1 relative">
          <input 
            value={q} 
            onChange={(e) => setQ(e.target.value)} 
            onKeyDown={(e) => { if (e.key === 'Enter') runSearch(false); }}
            className="w-full px-3 py-2 border border-border rounded-lg bg-surface-hover/50 text-sm text-foreground focus:outline-none focus:border-primary placeholder:text-muted-foreground" 
            placeholder="Search files by name…" 
          />
        </div>
        <div className="flex gap-2 shrink-0">
          <button 
            onClick={() => setMode(mode === 'simple' ? 'advanced' : 'simple')} 
            className={`px-3 py-2 text-xs font-medium border border-border rounded-lg transition-colors ${mode === 'advanced' ? 'bg-primary/10 text-primary border-primary/30' : 'bg-surface hover:bg-surface-hover text-foreground'}`}
          >
            {mode === 'simple' ? 'Advanced' : 'Simple'}
          </button>
          <button 
            onClick={() => runSearch(false)} 
            disabled={loading}
            className="px-4 py-2 bg-primary text-primary-foreground text-xs font-semibold rounded-lg hover:bg-primary/90 transition-colors disabled:opacity-50"
          >
            {loading ? 'Searching…' : 'Search'}
          </button>
          <button 
            onClick={handleClear} 
            className="px-3 py-2 text-xs font-medium border border-border rounded-lg hover:bg-surface-hover text-muted-foreground hover:text-foreground transition-colors"
          >
            Clear
          </button>
        </div>
      </div>

      {mode === 'advanced' && (
        <div className="mt-3 pt-3 border-t border-border space-y-3">
          <div>
            <div className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-1.5">File Types</div>
            <div className="flex flex-wrap gap-2">
              {['images', 'videos', 'documents', 'audio', 'archives'].map(k => (
                <button 
                  key={k} 
                  onClick={() => setExtensions(prev => ({ ...prev, [k]: !prev[k] }))} 
                  className={`px-3 py-1 rounded-md text-xs font-medium capitalize border transition-colors ${
                    extensions[k] 
                      ? 'bg-primary text-primary-foreground border-primary' 
                      : 'bg-surface border-border text-foreground hover:bg-surface-hover'
                  }`}
                >
                  {k}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs text-muted-foreground mb-1">Min Size (MB)</label>
              <input 
                type="number" 
                value={minSizeMb} 
                onChange={(e) => setMinSizeMb(e.target.value)} 
                className="w-full px-2.5 py-1.5 border border-border rounded bg-surface text-xs text-foreground focus:outline-none focus:border-primary" 
                placeholder="0"
              />
            </div>
            <div>
              <label className="block text-xs text-muted-foreground mb-1">Max Size (MB)</label>
              <input 
                type="number" 
                value={maxSizeMb} 
                onChange={(e) => setMaxSizeMb(e.target.value)} 
                className="w-full px-2.5 py-1.5 border border-border rounded bg-surface text-xs text-foreground focus:outline-none focus:border-primary" 
                placeholder="Unlimited"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs text-muted-foreground mb-1">Modified After</label>
              <input 
                type="date" 
                value={modifiedAfter} 
                onChange={(e) => setModifiedAfter(e.target.value)} 
                className="w-full px-2.5 py-1.5 border border-border rounded bg-surface text-xs text-foreground focus:outline-none focus:border-primary" 
              />
            </div>
            <div>
              <label className="block text-xs text-muted-foreground mb-1">Modified Before</label>
              <input 
                type="date" 
                value={modifiedBefore} 
                onChange={(e) => setModifiedBefore(e.target.value)} 
                className="w-full px-2.5 py-1.5 border border-border rounded bg-surface text-xs text-foreground focus:outline-none focus:border-primary" 
              />
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default AdvancedSearch;
