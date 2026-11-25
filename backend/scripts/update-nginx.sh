#!/usr/bin/env bash
# Chạy 1 lần trên VM (quyền root) sau khi lên bản cuối kỳ:
#  - cho phép gửi ảnh tới 20 MB (eKYC 3 ảnh, ảnh chat), trước đây chỉ 1 MB
#  - thêm đường dẫn /admin (trang quản trị cho nhân viên)
# Azure Portal → VM → Run command → RunShellScript:
#   bash /home/azureuser/banking-app/backend/scripts/update-nginx.sh
set -euo pipefail
F=/etc/nginx/sites-available/banking-api
cp "$F" "$F.bak-$(date +%Y%m%d%H%M%S)"

sed -i 's/client_max_body_size [0-9]*[mM];/client_max_body_size 20m;/' "$F"

if ! grep -q "location /admin" "$F"; then
    sed -i 's#^\(\s*\)location / {#\1location /admin {\n\1    proxy_pass http://127.0.0.1:3000;\n\1    proxy_set_header Host $host;\n\1    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;\n\1    proxy_set_header X-Forwarded-Proto $scheme;\n\1}\n\n\1location / {#' "$F"
fi

nginx -t && systemctl reload nginx
echo "==> Đã cập nhật Nginx:"
grep -n "client_max_body_size\|location" "$F"
