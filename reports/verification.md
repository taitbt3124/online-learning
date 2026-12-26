# Kết quả kiểm tra cục bộ

Ngày 26/12/2026, sau khi tách module:

- `./gradlew build --offline --no-daemon` thành công, gồm kiểm thử chấm một câu và quiz nhiều câu.
- `docker compose up -d --build --wait` thành công.
- `bash scripts/smoke-test.sh` thành công, gồm smoke và sáu ca nghiệp vụ.
- `python3 scripts/extended_flow.py` thành công. Luồng kiểm tra tạo khóa, chương, bài học, xuất bản, ghi danh, cập nhật tiến độ, nộp quiz, gửi lại cùng mã yêu cầu, cập nhật trạng thái hoàn thành và đọc thông báo.

Các kiểm tra trên chạy cục bộ. Chưa xác minh triển khai lên GitHub Actions, GHCR hoặc VPS thực tế. Profile EFK chưa được chạy lại trong lần kiểm tra này.
