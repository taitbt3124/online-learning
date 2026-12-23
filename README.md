# Nền tảng học trực tuyến

Dự án mô phỏng khóa học, bài học, ghi danh, tiến độ và chấm câu hỏi. Sáu dịch vụ Spring Boot chạy bằng Docker Compose, sử dụng PostgreSQL và RabbitMQ. Giao diện demo có dữ liệu mẫu sẵn.

## IntelliJ IDEA

Xem [hướng dẫn IntelliJ và danh sách hoàn thiện](docs/intellij-guide.md). Dự án có các cấu hình Run trong thư mục .run.

## Chạy trên máy

Cần Docker Engine và Docker Compose. Trong thư mục dự án chạy

```bash
cp .env.example .env
docker compose up -d --build --wait
```

Mở http://localhost:8088 để thao tác. Chọn ghi danh trước, sau đó hoàn thành bài học và trả lời câu hỏi. Xem tiến độ và thông báo bằng nút trên trang. Mở http://localhost:3000 để xem dashboard Grafana và http://localhost:9090 để xem Prometheus.

Chạy bộ kiểm tra nghiệp vụ khi hệ thống đã sẵn sàng

```bash
python3 scripts/smoke.py
```

Dừng dịch vụ bằng `docker compose down`. Dữ liệu PostgreSQL vẫn nằm trong volume. Các giá trị trong .env.example chỉ dành cho demo cục bộ.

## Log tập trung

Bật thêm Elasticsearch, Fluent Bit và Kibana khi máy có đủ RAM

```bash
docker compose --profile logs up -d
```

Kibana ở http://localhost:5601. Tạo data view `learning*` và tìm trường `service`, `level` hoặc `correlation`. Mỗi HTTP request có mã X-Correlation-ID trong response. Các sự kiện ghi danh và kết quả mang mã này sang dịch vụ thông báo.

## Kiến trúc

Mỗi dịch vụ có database riêng trên cùng một PostgreSQL instance. Cùng một mã nguồn Java được đóng gói thành một image và chọn vai trò bằng biến SERVICE_ROLE. Gateway chuyển tiếp theo đường dẫn API. Dịch vụ ghi danh và chấm bài gọi HTTP để kiểm tra dữ liệu liên quan. RabbitMQ chuyển sự kiện sang dịch vụ thông báo.

Xem [sơ đồ và luồng nghiệp vụ](docs/architecture.md), [API](docs/api.md) và [triển khai](docs/deployment.md).

## CI

Workflow GitHub Actions chạy khi mở PR hoặc push lên main. Workflow build Java, chạy unit test, build image và lưu báo cáo test. Chạy `gradle build` với Gradle 8.13 và Java 21 nếu đã cài trên máy.

## Demo

1. Mở trang web, ghi danh, hoàn thành bài học và trả lời đúng hoặc sai.
2. Chạy smoke test để kiểm tra ghi danh, tiến độ không trùng và kết quả khi gửi lại cùng mã yêu cầu.
3. Mở dashboard Online Learning và tạo thêm request để xem thay đổi metrics.
4. Bật profile logs, tìm mã correlation trong Kibana.
5. Dừng dịch vụ course bằng `docker compose stop course`, quan sát trạng thái trên Prometheus sau một phút, rồi chạy `docker compose start course`.
6. Dùng nhánh và PR để trình diễn CI. Thay đổi một kỳ vọng trong unit test để minh họa CI thất bại, sau đó khôi phục trước khi merge.

## Giới hạn

Đây là bản mô phỏng với danh tính mẫu. Hệ thống chưa triển khai xác thực và phân quyền. Sự kiện được gửi sau khi ghi database, chưa có transactional outbox nên có thể mất thông báo nếu broker lỗi đúng thời điểm. Bản demo chưa có kết nối GitHub, GHCR hoặc VPS thực tế. Các bước quét bảo mật và cấu hình quyền cần người phụ trách thực hiện riêng theo yêu cầu môn học.
