# Bàn giao công việc

Cập nhật: 28/12/2026.

## 1. Mục tiêu và nguồn

1. `04_Online_Learning.docx`: đề cương, tiêu chí chấm 100 điểm (ưu tiên cao nhất).
2. `cau-truc-microservice-online-learning (1).md`: thiết kế chi tiết.

Hướng dẫn trình bày, kể cả mục 7 và mục 8 của đề cương, nằm trong `docs/huong-dan-demo.docx`; yêu cầu nào nằm ở file code nào thì xem `docs/doi-chieu-yeu-cau.docx`.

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
| `./gradlew build integrationTest` | 162 test đạt (`docs/evidence/test-report.md`) |
| `scripts/test_all.py` (mọi test trong một lần chạy, 28/12/2026) | 133 mục đạt |
| `scripts/verify.sh` trên stack đang có dữ liệu cũ | Đạt, gồm 129 kiểm tra phân quyền |
| `scripts/ui_check.py` (trình duyệt headless, ba vai trò; tạo quiz nhiều lựa chọn, làm bài, chấm tự luận) | Đạt |
| `dlq_demo.sh`, `trace.py`, `chaos.sh`, `load.py` | Đạt |
| Trivy trên sáu image | Không có `CRITICAL`. Còn 11 `HIGH`, đều từ image nền `eclipse-temurin`, hết khi image nền được cập nhật |
| `deploy.sh` từ môi trường trống, nâng bản, rollback tay, rollback tự động | Đạt, chạy tại chỗ với project Compose thử nghiệm |
| Bù trừ tự động khi Progress lỗi (`scripts/compensation_demo.py`) | Đạt. CI chạy lại cho mỗi PR |
| CI trên GitHub (PR #1) | Xanh |
| CI chặn lỗi (PR #2) | Job Build đỏ đúng như dự kiến |
| CD qua GitHub Actions (GHCR, SSH, deploy, smoke test) | Đạt. Bản deploy ở `127.0.0.1:9088` |
| Bản lỗi qua CD | CD đỏ, server tự rollback. Lần thử đầu phát hiện CD báo xanh nhầm, đã sửa ở PR #4 |
| Rollback tay bằng `rollback.sh` | Đạt |
| Stack phát triển (8088) trước và sau deploy | Container và dữ liệu không đổi, `verify.sh` đạt khi hai bản cùng chạy |

## 4. Việc cần bạn làm

1. **Tập demo** theo `docs/demo.md`. Hai PR dành sẵn cho buổi demo:
   - PR #2: CI chặn lỗi. Không merge, đóng lại sau buổi demo.
   - PR có tiêu đề bắt đầu bằng **[Demo CD]**: merge trực tiếp trong buổi demo để CD tự deploy.
2. **Nhờ một người khác review PR [Demo CD]** trước buổi demo. Đề cương mục 7.1 yêu cầu code review, các PR đã merge chưa có lượt review nào.
3. **Đọc lại mục 27 của `docs/decisions.md`** để giải thích được vì sao dùng Spring Boot 4.1.4.

Đã xong, không cần làm nữa: merge PR #1, bảo vệ `main`, đổi mật khẩu PostgreSQL và RabbitMQ của stack phát triển. Image trên GHCR đã xem được công khai.

Secret cần có: `SSH_HOST`, `SSH_USER`, `SSH_PORT`, `SSH_PRIVATE_KEY`, `SSH_KNOWN_HOSTS` (đã tạo đủ). Không cần thêm secret nào khác.

## 5. Những thứ còn để lại trên máy

Không xóa dữ liệu, volume hay image theo yêu cầu. Khi không cần nữa có thể tự xóa:

- Bản deploy `online-learning-prod` (thư mục `.deploy/`, cổng 9088). Dừng: `cd .deploy/live && docker compose -p online-learning-prod down` (giữ dữ liệu).
- Image `learning-citest-*:x`: từ lần kiểm tra Dockerfile.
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
