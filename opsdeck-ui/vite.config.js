import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 开发态：前端跑在 5173，/api 默认代理到本机后端 8080，可通过 OPSDECK_API_PROXY 覆盖。
// 生产：Nginx 托管 dist，并把 /api 反向代理到 127.0.0.1:8080，见 nginx.conf.example。
const apiProxyTarget = process.env.OPSDECK_API_PROXY || 'http://127.0.0.1:8080'

export default defineConfig({
  plugins: [vue()],
  server: {
    host: '127.0.0.1',
    port: 5173,
    proxy: {
      '/api': {
        target: apiProxyTarget,
        changeOrigin: false
      }
    }
  },
  build: {
    outDir: 'dist',
    assetsDir: 'assets',
    chunkSizeWarningLimit: 1500
  }
})
