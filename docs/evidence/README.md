# Minh chứng

Thu ngày 26 và 27/12/2026. Các mục CI và CD chạy trên GitHub Actions, phần còn lại chạy trên stack phát triển.

| Hạng mục | Minh chứng | Kết quả |
|---|---|---|
| CI đạt | [PR #1](https://github.com/taitbt3124/online-learning/pull/1), [lần chạy](https://github.com/taitbt3124/online-learning/actions/runs/52003565574) | Build, test, quét image và e2e đều xanh |
| CI chặn lỗi | [PR #2](https://github.com/taitbt3124/online-learning/pull/2), [lần chạy](https://github.com/taitbt3124/online-learning/actions/runs/52004731142) | Job Build đỏ vì một test cố ý sai |
| Test report | [test-report.md](test-report.md) | 154 test đạt, kèm độ phủ từng module |
| Quét bảo mật | [trivy.txt](trivy.txt) | Sáu image không có `CRITICAL`, còn `HIGH` từ image nền |
| Nghiệp vụ và phân quyền | [e2e.txt](e2e.txt) | 4 script đạt, 129 kiểm tra phân quyền |
| Giao diện web | [web-quiz.png](web-quiz.png), [web-giang-vien.png](web-giang-vien.png) | `scripts/ui_check.py` đạt với ba vai trò |
| Metrics | [grafana-overview.png](grafana-overview.png), [grafana-service.png](grafana-service.png), [load.txt](load.txt) | Biểu đồ đổi theo tải |
| Truy vết | [kibana-trace.png](kibana-trace.png), [trace.txt](trace.txt) | Một Correlation ID qua gateway và năm service |
| CD | [Lần chạy đầu tiên](https://github.com/taitbt3124/online-learning/actions/runs/52026809029), [cd.txt](cd.txt) | Sáu image lên GHCR theo SHA, deploy qua SSH, smoke test đạt |
| Image trên GHCR | `docker pull ghcr.io/taitbt3124/online-learning-user:0a6b214c35664dca73eaae95ea2668e5d6626999` | Cả sáu image tải được, không cần đăng nhập |
| Rollback tự động | [Lần chạy với fault](https://github.com/taitbt3124/online-learning/actions/runs/52027906016), [cd.txt](cd.txt), [rollback.txt](rollback.txt) | CD đỏ, server tự về bản tốt và smoke test đạt |
| Rollback tay | [cd.txt](cd.txt) | Về bản trước rồi lên lại bản mới |
| Bảo vệ `main` | [PR #2](https://github.com/taitbt3124/online-learning/pull/2) | GitHub không cho merge khi **CI passed** đỏ |

Cảnh báo đang bật trong ảnh Grafana là `DlqNotEmpty`, do message hỏng mà `dlq_demo.sh` cố ý tạo.
