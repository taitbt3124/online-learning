# Vận hành và xử lý sự cố

Chạy lệnh ở thư mục gốc dự án. Với bản deploy: `cd ~/online-learning/.deploy/live && export COMPOSE_PROJECT_NAME=online-learning-prod`.

## Quy trình chung

1. Grafana, dashboard **Tổng quan**: service nào đỏ, lỗi 5xx hay độ trễ tăng từ lúc nào.
2. Dashboard **Theo service**: đường dẫn nào lỗi, heap, kết nối database.
3. Lấy `X-Correlation-ID` của request lỗi (có trong response), tìm trong Kibana hoặc chạy `python3 scripts/trace.py <ID>`.
4. Khắc phục, rồi chạy `python3 scripts/smoke.py`.

## Tìm log trong Kibana

Discover, data view `learning-logs-*`:

| Cần tìm | Truy vấn |
|---|---|
| Một request | `correlationId : "6f1c..."` |
| Lỗi của một service | `service.name : "course-service" and log.level : ERROR` |
| Request 5xx tại gateway | `service.name : "gateway" and http.status >= 500` |

Có sẵn hai tìm kiếm đã lưu: **Lỗi và cảnh báo**, **Truy vết theo Correlation ID**. Log giữ 7 ngày.

## Service ngừng hoạt động

Cảnh báo `ServiceDown`.

```bash
docker compose ps -a SERVICE
docker compose logs --tail 100 SERVICE
docker compose up -d --wait SERVICE
```

Container bị dừng vì hết bộ nhớ thì `docker inspect` cho `OOMKilled: true`: tăng `APP_MEM_LIMIT` trong `.env`. Event không bị mất: chúng nằm trong outbox và queue cho tới khi service trở lại.

## Tỷ lệ lỗi tăng

Cảnh báo `HighErrorRate`. Lỗi 503 thường do service phụ thuộc, tìm `Dependency call failed` trong log. Lỗi 500 là lỗi mã: xem `error.stack_trace`. Bắt đầu ngay sau khi deploy thì rollback trước, tìm nguyên nhân sau.

## Message trong DLQ

Cảnh báo `DlqNotEmpty`.

1. Mở RabbitMQ, vào queue `<service>.events.dlq`, **Get messages** với chế độ *Nack message requeue true* để xem mà không lấy ra.
2. Tìm `eventId` trong log của service để biết lý do.
3. Sửa nguyên nhân, rồi chuyển lại bằng **Move messages** (cần plugin shovel) hoặc publish lại nội dung vào exchange `learning.events` với đúng routing key. Gửi lại nhiều lần vẫn an toàn vì `eventId` được kiểm tra trùng.
4. Message `enrollment.created` lỗi: ghi danh đã được tự hủy (log `Compensation requested`), nên chỉ cần tìm nguyên nhân rồi xóa message. Nếu log ghi `No compensation sent` thì chuyển message lại vào queue sau khi sửa.
5. Message không thể sửa (như bản của `dlq_demo.sh`) thì xóa: `docker compose exec rabbit rabbitmqctl purge_queue notification.events.dlq`.

## Event chưa gửi được

Cảnh báo `OutboxStuck`.

```bash
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d coursedb -c "select type, attempts, last_error, next_attempt_at from outbox where sent_at is null limit 10"'
```

`No queue bound`: queue hoặc binding đã bị xóa, khởi động lại một service bất kỳ để tạo lại. Lỗi kết nối: kiểm tra RabbitMQ. Relay tự gửi lại, không cần sửa bảng.

## Đăng nhập

- Quên mật khẩu admin: mật khẩu ban đầu nằm trong `.env`. `ADMIN_PASSWORD` chỉ dùng khi chưa có admin nào, đổi biến này không đổi mật khẩu đã có.
- Mọi người nhận 401 cùng lúc: volume `userkeys` bị mất hoặc bị tạo lại. Đăng nhập lại là được.

## Việc thỉnh thoảng cần làm

- `gateway.log` không tự xoay vòng. Khi lớn: `docker compose exec gateway sh -c ': > /var/log/learning/gateway.log'`.
- Các image cũ chiếm đĩa. Xem bằng `docker images`, giữ lại bản `current` và `previous`.
- Volume từ phiên bản trước tháng 12/2026 còn ba queue không ai đọc. Xóa bằng `docker compose exec rabbit rabbitmqctl delete_queue TÊN` với `learning.notifications`, `learning.notifications.v2`, `learning.enrollment.completions.v2`.
- Đổi mật khẩu database: sửa `.env`, chạy `docker compose up -d postgres` rồi `docker compose exec postgres bash /docker-entrypoint-initdb.d/01-databases.sh`, sau đó `docker compose up -d`.
