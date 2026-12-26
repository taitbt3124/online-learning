# Triển khai và vận hành

## Local

Chạy `docker compose up -d --build --wait` từ thư mục gốc. Kiểm tra bằng `bash scripts/smoke-test.sh` và `python3 scripts/extended_flow.py`. Xem trạng thái bằng `docker compose ps` và log bằng `docker compose logs SERVICE`.

## Image đã phát hành

Mỗi image có tên `IMAGE_PREFIX-service:TAG`, với service là user, course, enrollment, progress, assessment hoặc notification. Ví dụ prefix có thể là `ghcr.io/owner/online-learning`.

```bash
export IMAGE_PREFIX=ghcr.io/owner/online-learning
bash scripts/deploy.sh NEW_TAG PREVIOUS_TAG
```

Script kéo image, chờ healthcheck và chạy smoke test. Nếu kiểm tra sau khởi động thất bại và có tag trước, script thử quay về tag trước. Có thể chạy `bash scripts/rollback.sh PREVIOUS_TAG` với cùng IMAGE_PREFIX. Rollback image không hoàn tác dữ liệu. Cần sao lưu và kiểm tra tương thích schema trước khi đổi phiên bản.

## Sự cố

Xem trạng thái service trên Prometheus và dashboard Grafana. Dùng Correlation ID từ response để tìm log trong Kibana khi bật profile logs. Khởi động lại service đã dừng bằng `docker compose start SERVICE`. Kiểm tra outbox chưa gửi và hàng đợi DLQ khi sự kiện không đến. Đối chiếu trạng thái nghiệp vụ trước khi phát lại sự kiện.
