import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import { fileURLToPath, URL } from 'node:url';

export default defineConfig({
  plugins: [vue()],

  /* 相对路径：构建产物直接扔进 Spring Boot 的 static/ 也能跑 */
  base: './',

  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) }
  },

  server: {
    host: '127.0.0.1',
    port: 5178,
    strictPort: true,
    /* 开发期 5178 ↔ 后端 9797 不同源，用代理把请求转过去：
       浏览器视角始终同源，Cookie / SameSite 按正式部署（单端口）的行为走，
       上线后把 dist 塞进 Spring Boot 的 static/ 时这段直接删掉即可 */
    proxy: {
      '/user':  { target: 'http://127.0.0.1:9797', changeOrigin: true },
      '/media': { target: 'http://127.0.0.1:9797', changeOrigin: true }
    }
  },

  build: {
    outDir: 'dist',
    assetsDir: 'assets',
    /* 目标是「单端口同源托管」，产物别做无谓的兼容降级 */
    target: 'es2019'
  }
});
