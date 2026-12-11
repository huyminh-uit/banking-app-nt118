/**
 * Điểm vào của web nội bộ: gắn component App vào thẻ #root trong index.html. Vite build từ file này ra thư mục dist,
 * backend phục vụ dist tại đường dẫn /admin.
 */
import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './App.jsx';
import './style.css';

createRoot(document.getElementById('root')).render(<App />);
