import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { resolve } from 'path'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': resolve(__dirname, 'src')
    }
  },
  server: {
    port: 3000,
    proxy: {
      '/api': {
        target: process.env.VITE_API_TARGET || 'http://localhost:8080',
        changeOrigin: true,
        rewrite: (path) => path.replace(new RegExp('^/api'), '')
      },
      '/ws': {
        target: (process.env.VITE_API_TARGET || 'http://localhost:8080').replace(/^http/, 'ws'),
        ws: true,
        changeOrigin: true
      }
    }
  }
})
