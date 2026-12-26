# Minh chứng

Thu ngày 26/12/2026. Trừ các mục CI, tất cả chạy trên máy phát triển.

| Hạng mục | Minh chứng | Kết quả |
|---|---|---|
| CI đạt | [PR #1](https://github.com/taitbt3124/online-learning/pull/1), [lần chạy](https://github.com/taitbt3124/online-learning/actions/runs/52003565574) | Build, test, quét image và e2e đều xanh |
| CI chặn lỗi | [PR #2](https://github.com/taitbt3124/online-learning/pull/2), [lần chạy](https://github.com/taitbt3124/online-learning/actions/runs/52004731142) | Job Build đỏ vì một test cố ý sai |
| Nghiệp vụ và phân quyền | [e2e.txt](e2e.txt) | 4 script đạt, 129 kiểm tra phân quyền |
| Giao diện web | [web-quiz.png](web-quiz.png), [web-giang-vien.png](web-giang-vien.png) | `scripts/ui_check.py` đạt với ba vai trò |
| Metrics | [grafana-overview.png](grafana-overview.png), [grafana-service.png](grafana-service.png), [load.txt](load.txt) | Biểu đồ đổi theo tải |
| Truy vết | [kibana-trace.png](kibana-trace.png), [trace.txt](trace.txt) | Một Correlation ID qua gateway và năm service |
| Rollback tự động | [rollback.txt](rollback.txt) | Bản lỗi bị chặn, hệ thống trở về bản trước. Chạy `deploy.sh` tại chỗ, chưa qua GitHub Actions |

Cảnh báo đang bật trong ảnh Grafana là `DlqNotEmpty`, do message hỏng mà `dlq_demo.sh` cố ý tạo.

## Cần bổ sung sau khi merge

- Lần chạy CD đầu tiên và danh sách image trên GHCR.
- Rollback chạy từ workflow CD với tùy chọn **fault**.
