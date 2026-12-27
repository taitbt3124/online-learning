# Triển khai

## Tổng quan

Merge vào `main` → CI build, test, quét và chạy e2e → CD đẩy đúng các image đó lên GHCR → SSH vào server → deploy → smoke test → lỗi thì tự quay về bản trước.

Image: `ghcr.io/taitbt3124/online-learning-<service>:<commit SHA>`, với service là `user`, `course`, `enrollment`, `progress`, `assessment`, `notification`.

## Chuẩn bị server

1. Ubuntu, ít nhất 6 GB RAM và 20 GB đĩa trống. Cài Docker Engine có Compose, Python 3, `curl`.
2. User deploy thuộc nhóm `docker`, đăng nhập được bằng khóa SSH.
3. Tạo năm secret trong Settings > Secrets and variables > Actions:

| Secret | Giá trị |
|---|---|
| `SSH_HOST`, `SSH_USER`, `SSH_PORT` | Địa chỉ, user, cổng |
| `SSH_PRIVATE_KEY` | Khóa riêng dành cho deploy |
| `SSH_KNOWN_HOSTS` | Kết quả `ssh-keyscan -p PORT HOST`, đã đối chiếu fingerprint |

Không cần secret cho GHCR: workflow dùng token tạm của GitHub. Không cần tạo `.env`: lần deploy đầu tự sinh mật khẩu ngẫu nhiên.

## Trên server

```
~/online-learning/.deploy/
  shared/.env        cấu hình và mật khẩu, quyền 0600
  releases/<SHA>/    file của từng bản
  live               liên kết tới bản đang chạy
  current, previous  tag hiện tại và tag trước
  history.log        lịch sử deploy và rollback
```

Bản deploy dùng project Compose `online-learning-prod`, tách biệt volume với stack phát triển. Cổng: web 9088, Grafana 9300, Prometheus 9390, Kibana 9561, RabbitMQ 9672, đều trên `127.0.0.1`. Đổi cổng trong `shared/.env`.

Log tập trung không bật sẵn vì cần thêm khoảng 2 GB RAM. Để bật: thêm `COMPOSE_PROFILES=logs` vào `shared/.env`, deploy lại, rồi chạy `bash scripts/logs-setup.sh` trong `live`.

Xem từ máy cá nhân:

```bash
ssh -L 9088:127.0.0.1:9088 -L 9300:127.0.0.1:9300 -L 9561:127.0.0.1:9561 USER@HOST
```

Mở cho người dùng ngoài thì đặt Caddy hoặc Nginx có TLS trên host, trỏ về `127.0.0.1:9088`, và cho phép upload 110 MB.

## Rollback

| Cách | Khi nào |
|---|---|
| Tự động | Healthcheck hoặc smoke test của bản mới thất bại |
| `IMAGE_PREFIX=ghcr.io/taitbt3124/online-learning bash ~/online-learning/.deploy/live/scripts/rollback.sh` | Quay về bản trước, khoảng 1 phút |
| Actions > CD > Run workflow, nhập SHA | Triển khai lại một bản bất kỳ có trên GHCR |

Dữ liệu không quay lui. Thay đổi schema chỉ thêm cột và bảng nên image cũ vẫn chạy được.

Diễn tập bản lỗi: chạy workflow CD thủ công, nhập SHA và chọn **fault**. Enrollment sẽ không bao giờ sẵn sàng, deploy thất bại và hệ thống quay về bản trước.

## Sao lưu

```bash
cd ~/online-learning/.deploy/live && export COMPOSE_PROJECT_NAME=online-learning-prod
docker compose exec -T postgres sh -c 'pg_dumpall -U "$POSTGRES_USER"' | gzip > backup-$(date +%F).sql.gz
docker run --rm -v online-learning-prod_materials:/m:ro -v "$PWD:/b" busybox tar -czf /b/materials-$(date +%F).tar.gz -C /m .
```

Bản sao lưu có mật khẩu đã băm và dữ liệu cá nhân, cần giữ riêng tư.
