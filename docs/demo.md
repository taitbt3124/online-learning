# Kịch bản demo

Theo mục 8 của đề cương. Mở sẵn tunnel tới Grafana, Kibana và web.

| # | Kịch bản | Cách làm | Kết quả cần thấy |
|---|---|---|---|
| 1 | CI chặn lỗi | Mở PR demo có test cố ý sai | Job Build đỏ, **CI passed** đỏ, không merge được khi đã bật bảo vệ nhánh |
| 2 | CD | Merge một PR đạt | CI xanh → workflow CD push sáu image theo SHA → deploy và smoke test đạt. Tab Packages có tag mới |
| 3 | Metrics thật | `python3 scripts/load.py 60` | Request rate, p95 và số sự kiện trên Grafana thay đổi theo tải |
| 4 | Truy vết | `python3 scripts/trace.py`, rồi dán Correlation ID vào Kibana | Một ID có log ở gateway, enrollment, course, notification |
| 5 | Sự cố | `bash scripts/chaos.sh` | 503 kèm Correlation ID, cảnh báo `ServiceDown`, khôi phục, cảnh báo tắt |
| 6 | Rollback | CD > Run workflow, nhập SHA đang chạy hoặc SHA khác, chọn **fault** | Deploy thất bại, log ghi `ROLLED BACK`, smoke test của bản cũ đạt |

Thêm khi được hỏi: `bash scripts/dlq_demo.sh` (retry và DLQ), `python3 scripts/authz_cases.py` (phân quyền), bấm nộp bài hai lần (idempotency).

Với kịch bản 6, chọn fault trên chính SHA đang chạy vẫn hợp lệ: bản đó được khởi động lại ở trạng thái lỗi, rồi khởi động lại bình thường.
