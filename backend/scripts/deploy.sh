#!/usr/bin/env bash
# Cập nhật bản mới lên VPS: lấy code mới nhất, cài thư viện, cập nhật bảng, build web admin, khởi động lại API.
# Chạy trên VM:  bash ~/banking-app/backend/scripts/deploy.sh
# GitHub Actions (.github/workflows/deploy.yml) cũng gọi file này mỗi khi push thay đổi trong backend/.
set -euo pipefail

APP_DIR="${APP_DIR:-$HOME/banking-app}"
cd "$APP_DIR"

echo "==> Lấy code mới nhất"
git fetch --quiet origin main
git reset --hard origin/main

cd backend
echo "==> Cài thư viện"
npm ci --omit=dev --no-audit --no-fund

echo "==> Cập nhật cấu trúc CSDL"
npm run db:init --silent

echo "==> Build trang quản trị (admin-web)"
(cd ../admin-web && npm ci --include=dev --no-audit --no-fund --silent && npm run build --silent)

echo "==> Khởi động lại API"
pm2 startOrReload ecosystem.config.js --update-env
pm2 save >/dev/null

sleep 2
if curl -fsS http://127.0.0.1:3000/api/v1/health >/dev/null; then
    echo "==> Deploy thành công lúc $(date '+%H:%M:%S %d/%m/%Y'), commit $(git rev-parse --short HEAD)"
else
    echo "!! API không phản hồi, xem log: pm2 logs banking-api --lines 50"
    exit 1
fi
