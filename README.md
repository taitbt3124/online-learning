# Nền tảng học trực tuyến

Ứng dụng mô phỏng quản lý khóa học, ghi danh, tiến độ, bài kiểm tra và thông báo. Monorepo dùng Java 21, Spring Boot 3.4.5 và Gradle Kotlin DSL. Mỗi service có ứng dụng và image riêng.

## Chạy cục bộ

Cần Docker Engine và Docker Compose.

```bash
cp .env.example .env
docker compose up -d --build --wait
bash scripts/smoke-test.sh
python3 scripts/extended_flow.py
```

Mở http://localhost:8088 để dùng giao diện demo. Grafana ở http://localhost:3000 và Prometheus ở http://localhost:9090. Các script kiểm thử tạo dữ liệu demo trong database đang chạy. Mọi cổng chỉ bind vào `127.0.0.1`; để xem từ máy khác, dùng SSH tunnel hoặc reverse proxy trên host.

Bật log tập trung khi máy đủ RAM

```bash
docker compose --profile logs up -d --wait
```

Kibana ở http://localhost:5601. Tạo data view `learning*` và tìm theo service, level hoặc correlation. Dừng bằng `docker compose --profile logs down`. Volume dữ liệu được giữ lại.

## Cấu trúc

- `libs/common-web` chứa hỗ trợ HTTP, lỗi nghiệp vụ và Correlation ID.
- `libs/common-messaging` chứa outbox, relay và cấu hình RabbitMQ.
- `services/*-service` chứa sáu ứng dụng độc lập và schema tương ứng.
- `compose.yml`, `Dockerfile` và `infra/` chứa cấu hình chạy, gateway Nginx và observability.
- `scripts/` chứa kiểm thử nghiệp vụ và triển khai image.
- `docs/` chứa kiến trúc, API, sự kiện và hướng dẫn vận hành.

## Build

```bash
./gradlew build
./gradlew :services:assessment-service:test
```

## Luồng demo

Tạo khóa học, thêm chương và bài học rồi xuất bản. Ghi danh học viên vào khóa đã xuất bản, hoàn thành bài học, nộp quiz và xem thông báo. Script `extended_flow.py` kiểm tra luồng nhiều câu hỏi, gửi lại bài nộp, trạng thái hoàn thành và đánh dấu thông báo đã đọc.

## Phạm vi hiện tại

Gateway sử dụng Nginx và API tương thích với giao diện cũ. Phiên bản Spring Boot được giữ ở 3.4.5 để giảm thay đổi khi tách module. Chưa triển khai đầy đủ hợp đồng API v1 trong bản thiết kế, các projection bất đồng bộ hoặc toàn bộ quy trình CD trên máy chủ thực. Xem `docs/deployment.md` để biết cách triển khai bằng image có sẵn.

## Các màn hình

Giao diện có các màn hình riêng cho danh mục và chi tiết khóa, ghi danh, bài học, tiến độ, kết quả, thông báo, quản lý khóa và tạo quiz. Dùng mục **Hồ sơ demo** để tạo hoặc chuyển hồ sơ học viên và giảng viên khi trình diễn.

Hồ sơ demo chưa có cơ chế đăng nhập và đăng ký tài khoản thực.
