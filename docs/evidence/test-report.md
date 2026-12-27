# Báo cáo kiểm thử

Chạy ngày 27/12/2026: `./gradlew build integrationTest`. CI chạy lại đúng các test này cho mỗi PR và in bảng tương tự ở trang tóm tắt; báo cáo HTML nằm trong artifact `test-reports`.

## Kết quả

| Module | Suite | Tests | Failed | Skipped | Seconds |
|---|---|---|---|---|---|
| assessment-service | Integration | 2 | 0 | 0 | 4.4 |
| assessment-service | Unit | 24 | 0 | 0 | 3.6 |
| common-web | Unit | 11 | 0 | 0 | 6.0 |
| course-service | Integration | 5 | 0 | 0 | 8.5 |
| course-service | Unit | 47 | 0 | 0 | 3.9 |
| enrollment-service | Integration | 3 | 0 | 0 | 2.5 |
| enrollment-service | Unit | 17 | 0 | 0 | 4.9 |
| notification-service | Integration | 2 | 0 | 0 | 7.0 |
| notification-service | Unit | 9 | 0 | 0 | 14.0 |
| progress-service | Integration | 2 | 0 | 0 | 4.7 |
| progress-service | Unit | 9 | 0 | 0 | 1.9 |
| user-service | Integration | 3 | 0 | 0 | 10.6 |
| user-service | Unit | 21 | 0 | 0 | 13.0 |
| **Total** | | **155** | **0** | **0** | **85.0** |

Test có tham số được tính theo từng bộ dữ liệu. Integration test dùng PostgreSQL và RabbitMQ thật qua Testcontainers.

## Độ phủ dòng của unit test và integration test

| Module | Lines covered |
|---|---|
| common-web | 68% (114/167) |
| assessment-service | 87% (175/202) |
| course-service | 79% (215/271) |
| enrollment-service | 94% (77/82) |
| notification-service | 97% (29/30) |
| progress-service | 98% (44/45) |
| user-service | 81% (133/165) |

Trang tóm tắt của CI chỉ tính unit test nên số có thể thấp hơn.

Kiểm tra đầu cuối trên Compose: [e2e.txt](e2e.txt).
