# Quy trình làm việc

1. Tạo nhánh từ `main`: `feat/ten-ngan`, `fix/ten-ngan` hoặc `docs/ten-ngan`.
2. Commit theo [Conventional Commits](https://www.conventionalcommits.org): `feat(course): ...`, `fix: ...`, `docs: ...`, `test: ...`, `ci: ...`, `build: ...`.
3. Chạy trước khi push: `./gradlew build integrationTest` và `bash scripts/verify.sh`.
4. Mở Pull Request. CI phải xanh và có ít nhất một người review.
5. Merge vào `main` sẽ tự triển khai.

Không commit `.env`, khóa hoặc mật khẩu.

## Bảo vệ nhánh `main`

Trên GitHub, vào Settings > Branches > Add rule cho `main`:

- Require a pull request before merging.
- Require status checks to pass, chọn **CI passed**. Job này chỉ đạt khi mọi job khác đạt.
- Do not allow force pushes.

## Kiểm tra trong CI

| Job | Chặn khi |
|---|---|
| Build | Lỗi biên dịch, unit test, integration test hoặc Checkstyle |
| Scripts and configuration | Shell, Python, JavaScript, Compose, Prometheus hoặc workflow sai |
| Image | Không build được, hoặc Trivy thấy lỗi `CRITICAL` đã có bản vá |
| End-to-end | Một trong bốn script API, danh sách tính năng, danh sách validate, kịch bản bù trừ hoặc DLQ thất bại |
