# Kết quả kiểm tra cục bộ

Ngày 23/12/2026

- Docker build chạy Gradle build thành công. Hai unit test đạt. Xem thư mục unit-tests và junit.
- Docker Compose báo cả sáu dịch vụ ứng dụng healthy.
- Business smoke checks passed.
- API thông báo trả về hai thông báo sau luồng thử.
- Prometheus trả về sáu target ứng dụng. Trang web trả HTTP 200.
- EFK đã nhận log. Kibana trả HTTP 200. Một request ghi danh có cùng Correlation ID trong log enrollment và course.
