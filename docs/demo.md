# Kịch bản demo

Theo mục 8 của đề cương. Mở sẵn tunnel tới Grafana, Kibana và web.

| # | Kịch bản | Cách làm | Kết quả cần thấy |
|---|---|---|---|
| 1 | CI chặn lỗi | Mở PR demo có test cố ý sai | Job Build đỏ, **CI passed** đỏ, không merge được khi đã bật bảo vệ nhánh |
| 2 | CD | Merge PR **[Demo CD]** đã chuẩn bị sẵn | CI xanh → workflow CD push sáu image theo SHA → deploy và smoke test đạt. Tab Packages có tag mới, dòng chữ dưới tên web ở cổng 9088 đổi |
| 3 | Metrics thật | `python3 scripts/load.py 60` | Request rate, p95 và số sự kiện trên Grafana thay đổi theo tải |
| 4 | Truy vết | `python3 scripts/trace.py`, rồi dán Correlation ID vào Kibana | Một ID có log ở gateway, enrollment, course, notification |
| 5 | Sự cố | `bash scripts/chaos.sh` | 503 kèm Correlation ID, cảnh báo `ServiceDown`, khôi phục, cảnh báo tắt |
| 6 | Rollback | CD > Run workflow, nhập SHA đang chạy hoặc SHA khác, chọn **fault** | CD đỏ, log ghi `ROLLED BACK`, smoke test của bản cũ đạt, web 9088 chạy lại |

Thêm khi được hỏi: `python3 scripts/compensation_demo.py` (bù trừ tự động khi Progress lỗi), `bash scripts/dlq_demo.sh` (retry và DLQ), `python3 scripts/authz_cases.py` (phân quyền), bấm nộp bài hai lần (idempotency).

Với kịch bản 6, chọn fault trên chính SHA đang chạy vẫn hợp lệ: bản đó được khởi động lại ở trạng thái lỗi, rồi khởi động lại bình thường.

## Thứ tự và thời gian

Demo nghiệp vụ, Grafana và Kibana trên stack phát triển (cổng 8088). CD và rollback chạy trên bản deploy riêng (cổng 9088), nên hai phần không ảnh hưởng nhau.

1. Mở PR #2 (kịch bản 1), rồi merge PR **[Demo CD]** để CD chạy nền (kịch bản 2).
2. Trong lúc chờ: giảng viên tạo khóa học, học viên ghi danh, học, làm bài, nhận thông báo.
3. Kịch bản 3, 4, 5.
4. Quay lại xem kết quả CD, sau đó chạy kịch bản 6.

| Kịch bản | Thời gian đo được |
|---|---|
| 2. CI trên `main` rồi CD | khoảng 7 phút |
| 3. `load.py 45` | 46 giây |
| 4. `trace.py` | 3 giây |
| 5. `chaos.sh` | khoảng 1 phút |
| 6. Bản lỗi và rollback | khoảng 3 phút |
| Rollback tay bằng `rollback.sh` | khoảng 1 phút |

`dlq_demo.sh` để lại một message trong DLQ và bật cảnh báo `DlqNotEmpty`. Cách dọn ở `docs/runbook.md`.
