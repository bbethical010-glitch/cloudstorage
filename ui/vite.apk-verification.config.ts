import { mergeConfig } from 'vite';
import baseConfig from './vite.config';

// Local APK verification only. Never silently send synthetic tests to production.
export default mergeConfig(baseConfig, {
  server: {
    host: '127.0.0.1',
    port: 4175,
    strictPort: true,
    proxy: {
      '/api': { target: 'http://127.0.0.1:8787' },
      '/node': { target: 'http://127.0.0.1:8787' },
      '/health': { target: 'http://127.0.0.1:8787' },
      '/signal': { target: 'ws://127.0.0.1:8787', ws: true },
    },
  },
});
