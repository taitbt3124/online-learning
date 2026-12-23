# Triển khai

## Máy cục bộ

Compose dùng cùng image cho sáu vai trò. `docker compose up -d --build --wait` build và khởi động hệ thống. Dữ liệu nằm trong các volume Docker.

## Khi có VPS

Sao chép repository sang VPS có Docker Compose. Chuẩn bị cấu hình môi trường phù hợp với máy. Sao lưu và chuyển dữ liệu PostgreSQL nếu cần giữ dữ liệu từ máy local. Image có thể được build trên VPS bằng lệnh Compose như trên.

Nếu đã có image trong registry, đặt LEARNING_IMAGE thành tên image có tag phiên bản rồi chạy

```bash
bash scripts/deploy.sh IMAGE_TAG PREVIOUS_IMAGE_TAG
```

Thay IMAGE_TAG và PREVIOUS_IMAGE_TAG bằng tên image đầy đủ. Script tải image, khởi động, chờ health check và chạy smoke test. Nếu kiểm tra thất bại và có image trước đó, script thử khởi động lại phiên bản trước. Rollback image không hoàn tác thay đổi dữ liệu.

## Minh chứng

Lưu kết quả workflow CI, báo cáo test, tag image và kết quả smoke test. Đối với demo rollback, dùng hai phiên bản image đã có sẵn và ghi lại kết quả triển khai. Việc xuất bản GHCR và triển khai từ GitHub Actions cần hoàn thiện trên tài khoản và máy chủ thực tế.
