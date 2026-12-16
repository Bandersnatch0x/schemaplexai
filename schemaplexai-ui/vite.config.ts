import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import path from 'path'

const GATEWAY_TARGET = 'http://localhost:8080'
// Every gateway prefix the frontend API layer calls (see src/api/*.ts);
// Vite serves the UI on :3000 so these must be proxied to the gateway.
const GATEWAY_PREFIXES = [
  '/api',
  '/auth',
  '/system',
  '/web',
  '/agent-config',
  '/agents',
  '/agent-engine',
  '/context',
  '/spec',
  '/workflow',
  '/integration',
  '/governance',
  '/ops',
  '/quality',
  '/task',
]

export default defineConfig(({ mode }) => {
  loadEnv(mode, process.cwd(), '')
  return {
    plugins: [react()],
    resolve: {
      alias: {
        '@': path.resolve(__dirname, './src'),
      },
    },
    server: {
      port: 3000,
      proxy: Object.fromEntries(
        GATEWAY_PREFIXES.map(prefix => [
          prefix,
          { target: GATEWAY_TARGET, changeOrigin: true },
        ]),
      ),
    },
    build: {
      outDir: 'dist',
      sourcemap: true,
    },
  }
})
