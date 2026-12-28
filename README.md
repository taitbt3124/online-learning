# Nền tảng học trực tuyến

[![CI](https://github.com/taitbt3124/online-learning/actions/workflows/ci.yml/badge.svg)](https://github.com/taitbt3124/online-learning/actions/workflows/ci.yml)

Sáu microservice quản lý khóa học, ghi danh, tiến độ, bài kiểm tra và thông báo, kèm quy trình DevOps đầy đủ: CI/CD bằng GitHub Actions, image trên GHCR, triển khai và rollback qua SSH, giám sát bằng Prometheus và Grafana, log tập trung bằng Fluent Bit, Elasticsearch và Kibana.

Công nghệ: Java 21, Spring Boot 4.1, Gradle, PostgreSQL 16, RabbitMQ 3.13, Nginx, Docker Compose.

## Chạy trên máy

Cần Docker Engine có Compose, Python 3 và khoảng 4 GB RAM trống (6 GB nếu bật log tập trung).

```bash
bash scripts/init-env.sh                  # tạo .env với mật khẩu ngẫu nhiên
docker compose up -d --build --wait
bash scripts/verify.sh                    # smoke, nghiệp vụ, luồng đầy đủ, phân quyền
```

| Giao diện | Địa chỉ | Đăng nhập |
|---|---|---|
| Web | http://127.0.0.1:8088 | `ADMIN_EMAIL` và `ADMIN_PASSWORD` trong `.env`; hoặc `student@demo.local`, `instructor@demo.local` với `DEMO_USERS_PASSWORD` |
| Grafana | http://127.0.0.1:3000 | `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` |
| Prometheus | http://127.0.0.1:9090 | |
| RabbitMQ | http://127.0.0.1:15672 | `RABBIT_USER`, `RABBIT_PASSWORD` |
| Kibana | http://127.0.0.1:5601 | |

Mọi cổng chỉ bind vào `127.0.0.1`. Muốn xem từ máy khác thì mở SSH tunnel: `ssh -L 8088:127.0.0.1:8088 USER@HOST`.

Bật log tập trung:

```bash
docker compose --profile logs up -d --wait
bash scripts/logs-setup.sh                # data view và tìm kiếm lưu sẵn cho Kibana
```

## Build và kiểm thử

```bash
./gradlew build                           # biên dịch, unit test, Checkstyle
./gradlew integrationTest                 # PostgreSQL và RabbitMQ thật, cần Docker
```

| Lệnh | Việc làm |
|---|---|
| `python3 scripts/smoke.py` | Kiểm tra nhanh sau khi triển khai |
| `python3 scripts/test_all.py` | Chạy mọi test một lần, liệt kê PASS hoặc FAIL. Cần bật log tập trung. Thêm `--full` để diễn tập cả sự cố |
| `python3 scripts/features.py` | Danh sách 40 tính năng theo từng service |
| `python3 scripts/validation.py` | Gửi dữ liệu sai cho 51 quy tắc validate |
| `python3 scripts/authz_cases.py` | Mọi ô "Không" trong bảng phân quyền |
| `python3 scripts/load.py 60` | Tạo tải thật cho dashboard |
| `python3 scripts/trace.py` | Tìm log của một request qua các service |
| `bash scripts/chaos.sh` | Diễn tập: dừng một service, chờ cảnh báo, khôi phục |
| `python3 scripts/compensation_demo.py` | Progress lỗi thì ghi danh tự hủy, sau khi sửa ghi danh lại được |
| `bash scripts/dlq_demo.sh` | Message hỏng đi vào hàng đợi lỗi |
| `scripts/ui_check.py` | Chạy giao diện web bằng trình duyệt headless, cách gọi ghi đầu file |

## Cấu trúc

| Thư mục | Nội dung |
|---|---|
| `services/*-service` | Sáu ứng dụng, mỗi ứng dụng một database |
| `libs/common-web` | Bảo mật, mã lỗi, Correlation ID, gọi HTTP có retry |
| `libs/common-messaging` | Outbox, consumer, DLQ |
| `libs/test-support` | Nền chung cho integration test |
| `infra/` | Nginx, PostgreSQL, Prometheus, Grafana, Fluent Bit, Kibana |
| `scripts/` | Kiểm thử, triển khai, diễn tập |
| `web/` | Giao diện |

Dự án dùng monorepo: một Pull Request sửa được cả bên phát lẫn bên nhận event, và CI kiểm tra cả hệ thống cùng lúc.

## Tài liệu

- [Kiến trúc](docs/architecture.md), [luồng nghiệp vụ](docs/business-flows.md), [API](docs/api.md), [event](docs/events.md)
- [Triển khai và rollback](docs/deployment.md), [vận hành và xử lý sự cố](docs/runbook.md), [kịch bản demo](docs/demo.md)
- [Quyết định kỹ thuật](docs/decisions.md), [minh chứng](docs/evidence/README.md), [quy trình đóng góp](CONTRIBUTING.md)
