import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// Web admin chạy chung domain với API: https://<domain>/admin
// Khi code trên máy: npm run dev (gọi API backend đang chạy ở cổng 3000)
export default defineConfig({
    base: '/admin/',
    plugins: [react()],
    server: {
        port: 5173,
        proxy: { '/api': 'http://127.0.0.1:3000' }
    }
});
