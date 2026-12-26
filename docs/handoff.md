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
