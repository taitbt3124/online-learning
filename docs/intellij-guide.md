# Chạy dự án bằng IntelliJ IDEA

Cài JDK 21, Docker Engine và Docker Compose. Mở thư mục gốc online-learning trong IntelliJ, chọn Gradle Wrapper và JDK 21 cho Gradle JVM. Đồng bộ dự án bằng nút Reload Gradle.

Các cấu hình trong `.run` gọi tác vụ Gradle

| Cấu hình | Tác vụ | Công dụng |
|---|---|---|
| Start platform | localUp | Build và chạy Compose |
| Start logging | localLogs | Bật EFK |
| Stop platform | localDown | Dừng container |
| Platform status | localStatus | Xem trạng thái |
| Business smoke | localSmoke | Kiểm tra nghiệp vụ |

Sau khi các service healthy, mở http://localhost:8088. Grafana ở http://localhost:3000 và Prometheus ở http://localhost:9090. Khi bật logging, Kibana ở http://localhost:5601.

Mã ứng dụng nằm trong `services/`. Mã dùng chung nằm trong `libs/`. Xem [kiến trúc](architecture.md) và [API](api.md) để theo dõi luồng nghiệp vụ. Chạy `python3 scripts/extended_flow.py` để kiểm tra luồng khóa học và quiz mở rộng.
