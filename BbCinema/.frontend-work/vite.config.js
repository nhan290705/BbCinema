import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const target = env.BACKEND_URL || 'http://localhost:8080'
  const proxy = Object.fromEntries(['/api', '/uploads', '/demo/posters'].map((path) => [path, { target, changeOrigin: true, cookieDomainRewrite: '' }]))
  return { plugins: [react()], server: { host: '127.0.0.1', port: 5173, proxy }, preview: { host: '127.0.0.1', port: 4173, proxy } }
})
