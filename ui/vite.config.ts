import { defineConfig } from 'vite'
import path from 'path'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  base: './',
  plugins: [
    // The React and Tailwind plugins are both required for Make, even if
    // Tailwind is not being actively used – do not remove them
    react(),
    tailwindcss(),
    {
      name: 'remove-crossorigin',
      transformIndexHtml(html) {
        return html.replace(/ crossorigin/g, '');
      }
    }
  ],
  build: {
    target: 'es2015',
    // The relay serves this folder to everyone, and the repository is private. To read an error from the live console,
    // build the same commit with `npx vite build --sourcemap`.
    sourcemap: false,
  },
  // The photo decoder (src/app-v2/lib/heic.worker.ts), under the same kind of name as the rest of the packaged console.
  worker: { rollupOptions: { output: { entryFileNames: 'assets/index-[hash].js' } } },
  resolve: {
    alias: {
      // Alias @ to the src directory
      '@': path.resolve(__dirname, './src'),
    },
  },

  // File types to support raw imports. Never add .css, .tsx, or .ts files to this.
  assetsInclude: ['**/*.svg', '**/*.csv'],
})
