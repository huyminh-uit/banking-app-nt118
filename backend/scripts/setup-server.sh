#!/usr/bin/env bash
# Cài đặt VPS Azure (Ubuntu 22.04 / 24.04) lần đầu: Node.js, PostgreSQL, Nginx, pm2, HTTPS.
# Cách chạy (trên VM):
#   curl -fsSL -o setup-server.sh https://raw.githubusercontent.com/.../setup-server.sh   (hoặc scp lên)
#   sudo bash setup-server.sh <ten-mien> <email-dang-ky-ssl> <git-repo-ssh>
# Ví dụ:
#   sudo bash setup-server.sh bankingapp-nt118.southeastasia.cloudapp.azure.com minh@gmail.com git@github.com:huyminh-uit/banking-app-nt118.git
set -euo pipefail

DOMAIN="${1:?Thiếu tên miền (DNS name của VM trên Azure)}"
SSL_EMAIL="${2:?Thiếu email đăng ký chứng chỉ SSL}"
REPO="${3:?Thiếu địa chỉ git repo (dạng git@github.com:...)}"
APP_USER="${SUDO_USER:-azureuser}"
APP_HOME="$(getent passwd "$APP_USER" | cut -d: -f6)"
APP_DIR="$APP_HOME/banking-app"

log() { echo -e "\n\033[1;35m==> $*\033[0m"; }

log "Cập nhật hệ thống"
apt-get update -y
DEBIAN_FRONTEND=noninteractive apt-get upgrade -y
apt-get install -y curl git nginx postgresql postgresql-contrib ufw certbot python3-certbot-nginx openssl
timedatectl set-timezone Asia/Ho_Chi_Minh

log "Cài Node.js 20 và pm2"
if ! command -v node >/dev/null || [[ "$(node -v)" != v20* ]]; then
    curl -fsSL https://deb.nodesource.com/setup_20.x | bash -
    apt-get install -y nodejs
fi
npm install -g pm2

log "Tạo cơ sở dữ liệu PostgreSQL"
DB_PASS="$(openssl rand -hex 16)"
if sudo -u postgres psql -tAc "SELECT 1 FROM pg_roles WHERE rolname='bankapp'" | grep -q 1; then
    sudo -u postgres psql -c "ALTER USER bankapp WITH PASSWORD '$DB_PASS';"
else
    sudo -u postgres psql -c "CREATE USER bankapp WITH PASSWORD '$DB_PASS';"
fi
sudo -u postgres psql -tAc "SELECT 1 FROM pg_database WHERE datname='bankapp'" | grep -q 1 \
    || sudo -u postgres psql -c "CREATE DATABASE bankapp OWNER bankapp;"
sudo -u postgres psql -d bankapp -c "CREATE EXTENSION IF NOT EXISTS pgcrypto;"

log "Tạo deploy key để VM lấy code từ GitHub (repo private)"
KEY="$APP_HOME/.ssh/id_ed25519"
if [ ! -f "$KEY" ]; then
    sudo -u "$APP_USER" mkdir -p "$APP_HOME/.ssh"
    sudo -u "$APP_USER" ssh-keygen -t ed25519 -N "" -C "deploy@$DOMAIN" -f "$KEY"
fi
sudo -u "$APP_USER" bash -c "ssh-keyscan github.com >> '$APP_HOME/.ssh/known_hosts' 2>/dev/null"
echo
echo "------------------------------------------------------------------"
echo "Thêm khoá dưới đây vào GitHub: repo → Settings → Deploy keys → Add deploy key"
echo
cat "$KEY.pub"
echo "------------------------------------------------------------------"
read -r -p "Thêm xong thì nhấn Enter để tiếp tục..."

log "Lấy mã nguồn"
if [ -d "$APP_DIR/.git" ]; then
    sudo -u "$APP_USER" git -C "$APP_DIR" pull --ff-only
else
    sudo -u "$APP_USER" git clone "$REPO" "$APP_DIR"
fi

log "Tạo file cấu hình backend/.env"
ENV_FILE="$APP_DIR/backend/.env"
if [ ! -f "$ENV_FILE" ]; then
    sudo -u "$APP_USER" cp "$APP_DIR/backend/.env.example" "$ENV_FILE"
    sed -i "s|^DATABASE_URL=.*|DATABASE_URL=postgres://bankapp:$DB_PASS@localhost:5432/bankapp|" "$ENV_FILE"
    sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -hex 32)|" "$ENV_FILE"
else
    sed -i "s|^DATABASE_URL=.*|DATABASE_URL=postgres://bankapp:$DB_PASS@localhost:5432/bankapp|" "$ENV_FILE"
fi

set_env() { sed -i "s|^$1=.*|$1=$2|" "$ENV_FILE"; }
echo "Gmail dùng để gửi OTP (cần Mật khẩu ứng dụng 16 ký tự, bỏ trống nếu muốn điền sau):"
read -r -p "  SMTP_USER (vd nhom.bankingapp@gmail.com): " SMTP_USER
if [ -n "$SMTP_USER" ]; then
    read -r -s -p "  SMTP_PASS (mật khẩu ứng dụng): " SMTP_PASS; echo
    set_env SMTP_USER "$SMTP_USER"
    set_env SMTP_PASS "${SMTP_PASS// /}"
    set_env MAIL_FROM "$SMTP_USER"
fi
echo "Email nhận OTP của 3 tài khoản có sẵn:"
read -r -p "  Vương Huy Minh: " E1; [ -n "$E1" ] && set_env SEED_MINH_EMAIL "$E1"
read -r -p "  Phạm Bảo Duy:   " E2; [ -n "$E2" ] && set_env SEED_DUY_EMAIL "$E2"
read -r -p "  Thái Hoàng Nhi: " E3; [ -n "$E3" ] && set_env SEED_NHI_EMAIL "$E3"
chmod 600 "$ENV_FILE"
chown "$APP_USER:$APP_USER" "$ENV_FILE"

log "Cài thư viện, tạo bảng, nạp dữ liệu ban đầu"
sudo -u "$APP_USER" bash -c "cd '$APP_DIR/backend' && npm ci --omit=dev && npm run db:init && npm run db:seed"

log "Chạy API bằng pm2 (tự bật lại khi VM khởi động)"
sudo -u "$APP_USER" bash -c "cd '$APP_DIR/backend' && pm2 start ecosystem.config.js && pm2 save"
env PATH="$PATH:/usr/bin" pm2 startup systemd -u "$APP_USER" --hp "$APP_HOME" >/dev/null

log "Cấu hình Nginx"
cat > /etc/nginx/sites-available/banking-api <<NGINX
server {
    listen 80;
    server_name $DOMAIN;

    # Ảnh eKYC (3 ảnh) và ảnh gửi trong chat
    client_max_body_size 20m;

    location /api/ {
        proxy_pass http://127.0.0.1:3000;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_read_timeout 30s;
    }

    # Trang quản trị cho nhân viên (Express phục vụ file build của admin-web)
    location /admin {
        proxy_pass http://127.0.0.1:3000;
        proxy_set_header Host \$host;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
    }

    location / {
        return 404;
    }
}
NGINX
ln -sf /etc/nginx/sites-available/banking-api /etc/nginx/sites-enabled/banking-api
rm -f /etc/nginx/sites-enabled/default
nginx -t && systemctl reload nginx

log "Tường lửa"
ufw allow OpenSSH
ufw allow 'Nginx Full'
ufw --force enable

log "Xin chứng chỉ HTTPS (Let's Encrypt)"
certbot --nginx -d "$DOMAIN" -m "$SSL_EMAIL" --agree-tos --non-interactive --redirect

log "Xong!"
echo "Kiểm tra:  curl https://$DOMAIN/api/v1/health"
echo "Đổi cấu hình sau này: nano $ENV_FILE rồi chạy pm2 restart banking-api"
