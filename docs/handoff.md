# Bàn giao công việc

Cập nhật: 26/12/2026.

## 1. Mục tiêu và nguồn

1. `04_Online_Learning.docx`: đề cương, tiêu chí chấm 100 điểm (ưu tiên cao nhất).
2. `cau-truc-microservice-online-learning (1).md`: thiết kế chi tiết.

`docs/gap-analysis.md` là bảng khoảng cách lúc bắt đầu, giữ làm lịch sử. Lý do của từng lựa chọn nằm trong `docs/decisions.md`.

## 2. Đã làm

Mã băm dưới đây là của nhánh `hoan-thien`. Tám commit đầu từng được viết lại một lần để bỏ dòng ghi nguồn, nội dung không đổi.

| Commit | Nội dung |
|---|---|
| `c880c52`, `b538dda` | Tách module theo service, dọn report cũ |
| `61d31d4`, `eecbc16`, `6a2b1a4` | Container không chạy root, Compose có network, giới hạn tài nguyên, healthcheck; cổng chỉ bind `127.0.0.1` |
| `c614c16` | Mỗi service một tài khoản database |
| `b258f3a` | Mã lỗi, retry có giới hạn, dừng êm |
| `797e938` | Event JSON, outbox, DLQ, projection |
| `2ec4f52` | JWT, phân quyền, `/api/v1`, web có đăng nhập, unit và integration test |
| `23f00ef` | CI, CD, deploy, rollback |
| `3940ce6` | Log JSON, Kibana, dashboard, cảnh báo, diễn tập sự cố |
| `72bf833` | Tài liệu |
| `9c89651` | Spring Boot 4.1.4, Gradle 8.14, Testcontainers 2 |
| `31e7485` | Sửa bản lỗi có kiểm soát, build image chịu được giới hạn của Maven Central |
| Commit cuối | Kiểm tra giao diện, minh chứng, bàn giao |

## 3. Đã kiểm chứng

| Việc | Kết quả |
|---|---|
| `./gradlew check integrationTest` | Đạt |
| `scripts/verify.sh` trên stack đang có dữ liệu cũ | Đạt, gồm 129 kiểm tra phân quyền |
| `scripts/ui_check.py` (trình duyệt headless, ba vai trò) | Đạt |
| `dlq_demo.sh`, `trace.py`, `chaos.sh`, `load.py` | Đạt |
| Trivy trên sáu image | Không có `CRITICAL`. Còn 11 `HIGH`, đều từ image nền `eclipse-temurin`, hết khi image nền được cập nhật |
| `deploy.sh` từ môi trường trống, nâng bản, rollback tay, rollback tự động | Đạt, chạy tại chỗ với project Compose thử nghiệm |
| CI trên GitHub (PR #1) | Xanh |
| CI chặn lỗi (PR #2) | Job Build đỏ đúng như dự kiến |
| CD qua GitHub Actions (GHCR, SSH) | **Chưa chạy lần nào**: chỉ chạy được khi workflow đã có trên `main` |

## 4. Việc cần bạn làm

1. **Xem lại việc nâng Spring Boot lên 4.1.4.** Trước đó đã chốt giữ 3.4.x, nhưng 3.x còn lỗ hổng `CRITICAL` chưa có bản vá. Lý do ở mục 27 của `docs/decisions.md`.
2. **Merge PR #1.** CI chạy lại trên `main`, sau đó CD tự deploy vào `~/online-learning/.deploy`, web ở `127.0.0.1:9088`. Máy cần khoảng 3 GB RAM trống.
3. **Theo dõi lần CD đầu tiên** ở tab Actions. Nếu lỗi ở bước SSH, kiểm tra năm secret `SSH_*`: đã thấy tên, chưa thử được giá trị.
4. ~~Bật bảo vệ nhánh `main`~~: đã bật ngày 26/12/2026, bắt buộc **CI passed**, áp dụng cả với admin. PR #2 đang bị chặn đúng như dự kiến.
5. **PR #2** chỉ để demo: không merge, đóng lại sau buổi demo.
6. **Demo rollback**: Actions > CD > Run workflow, nhập SHA đang chạy, chọn **fault**.
7. ~~Đổi `POSTGRES_PASSWORD` và `RABBIT_PASSWORD` của stack phát triển~~: đã đổi, mật khẩu cũ bị từ chối, dữ liệu giữ nguyên. Giá trị mới nằm trong `.env` (chỉ chủ file đọc được).
8. Tùy chọn: đặt các package trên GHCR ở chế độ public nếu giảng viên cần xem.

Secret cần có: `SSH_HOST`, `SSH_USER`, `SSH_PORT`, `SSH_PRIVATE_KEY`, `SSH_KNOWN_HOSTS` (đã tạo đủ). Không cần thêm secret nào khác.

## 5. Những thứ còn để lại trên máy

Không xóa dữ liệu, volume hay image theo yêu cầu. Khi không cần nữa có thể tự xóa:

- Stack phát triển `online-learning` đang chạy, gồm cả log tập trung. Dừng bằng `docker compose --profile logs down` (giữ dữ liệu).
- Volume `online-learning-deploytest_*`, image `deploytest-*` và thư mục `.deploy-test/`: từ lần thử deploy.
- Index Elasticsearch `learning-2026.12.26`: log dạng cũ, không còn dùng.
- Hai message hỏng của `dlq_demo.sh` nằm trong dữ liệu node RabbitMQ cũ (`rabbit@e1a11fbbf8c0`) trong volume, không còn hiện trong hàng đợi (mục 32 của `docs/decisions.md`).
- `refs/original/`: lịch sử trước khi bỏ dòng ghi nguồn. Không push.
- `.git/hooks/commit-msg`: tự lọc dòng ghi nguồn khỏi commit.

## 6. Giới hạn đã biết

- Chỉ truy cập qua SSH tunnel. Muốn mở ra ngoài cần reverse proxy có TLS trên host.
- Cảnh báo chỉ hiện trong Prometheus và Grafana, chưa gửi email hay chat.
- `gateway.log` không tự xoay vòng.
- Khi deploy có vài giây gián đoạn vì mỗi service chỉ có một bản chạy.
