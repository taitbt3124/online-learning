# Quyết định kỹ thuật

Mỗi mục ghi lựa chọn, lý do và hệ quả. "ĐC" là đề cương `04_Online_Learning.docx`, "TK" là tài liệu thiết kế.

## Kiến trúc và quy trình

| # | Quyết định | Lý do | Hệ quả |
|---|---|---|---|
| 1 | Monorepo | Một nhóm nhỏ, sáu service dùng chung hợp đồng event và thư viện. Một PR đổi được cả bên phát lẫn bên nhận | Mỗi lần CI build cả sáu image |
| 2 | Nginx làm gateway | ĐC cho phép. Nhẹ hơn Spring Cloud Gateway, không cần thêm một service Java | Gateway không kiểm tra JWT; từng service tự kiểm tra |
| 3 | Mọi cổng Compose chỉ bind `127.0.0.1` | Yêu cầu của chủ dự án. Docker mở cổng vượt qua `ufw`, nên bind loopback là cách chắc chắn | Muốn xem từ ngoài cần SSH tunnel hoặc reverse proxy có TLS trên host |
| 27 | Nâng Spring Boot 3.4.5 lên 4.1.4, Gradle 8.14, Testcontainers 2. **Khác với lựa chọn "giữ 3.4.x" trước đó** | Trivy thấy lỗi `CRITICAL` trong Tomcat, Spring Security và Spring MVC. Ba lỗi của Spring MVC chỉ được vá ở Spring 7, nên không bản 3.x nào qua được bước quét của CI. TK cũng ghi Boot 4.1.x | Nằm trong một commit riêng. Muốn quay lại 3.x phải thêm danh sách bỏ qua cho Trivy |

## Xác thực và phân quyền

| # | Quyết định | Lý do | Hệ quả |
|---|---|---|---|
| 4 | JWT RS256, chỉ User Service giữ khóa riêng | Service khác bị lộ cũng không ký được token | Các service cần tải JWKS lần đầu từ User Service |
| 5 | Khóa ký tự sinh lần đầu, lưu trong volume `userkeys` (quyền 0600) | Bớt một secret phải tạo và chép tay | Mất volume thì mọi người phải đăng nhập lại |
| 6 | JWKS được cache không hết hạn, chỉ tải lại khi gặp `kid` lạ | User Service dừng thì năm service còn lại vẫn chạy | Muốn thu hồi khóa gấp phải khởi động lại các service |
| 7 | Access token 15 phút, refresh token 7 ngày, dùng một lần, chỉ lưu SHA-256 | Theo TK. Lộ database không dùng được token | Khóa tài khoản có hiệu lực chậm nhất sau 15 phút |
| 8 | Admin không tự đổi vai trò hoặc tự khóa | Luôn còn ít nhất một admin | Cần admin thứ hai để hạ quyền admin đầu |
| 9 | Đăng ký luôn là STUDENT, admin cấp quyền giảng viên | Bịt lỗ hổng tự tạo ADMIN nêu ở ĐC mục 9 | Giảng viên mới phải chờ duyệt |
| 10 | Web giữ token trong `sessionStorage`, kèm CSP `default-src 'self'` | Đơn giản, đóng tab là hết phiên, không cần chống CSRF | XSS vẫn đọc được token, nên mọi dữ liệu đều được escape |
| 11 | Giới hạn 10 request/giây mỗi IP cho `/auth/` | Làm chậm dò mật khẩu | Sau proxy của host mọi người chung một IP |

## Nghiệp vụ

| # | Quyết định | Lý do | Hệ quả |
|---|---|---|---|
| 12 | Mỗi câu hỏi tối đa 100 điểm, điểm quiz là trung bình | Đủ cho ĐC. `max_score` riêng từng câu ở TK là phần mở rộng | Không đặt được trọng số câu hỏi |
| 38 | Câu trắc nghiệm có 2 đến 10 lựa chọn và một đáp án đúng | Đủ cho ĐC, không đổi database. Quiz cũ hai lựa chọn vẫn dùng được | Câu nhiều đáp án đúng phải đổi cách lưu và cách chấm |
| 13 | Chấm mọi câu tự luận trong một request, cho chấm lại | Không có bài chấm dở dang | Chấm lại phát thêm một thông báo điểm |
| 14 | Đổi tên khóa đã xuất bản không phát event | TK không có event này | Thông báo mới vẫn dùng tên cũ |
| 15 | Tài liệu đọc qua URL ký HMAC, hạn 10 phút | Thẻ `<video>` không gửi được header `Authorization` | Ai có URL đều xem được tới khi hết hạn |
| 16 | `spring.sql.init` với câu lệnh lặp lại được, chỉ thêm cột và bảng | Đã chạy ổn, không cần chuyển sang Flyway | Image cũ vẫn chạy trên schema mới, nên rollback không cần sửa dữ liệu |

## CI/CD

| # | Quyết định | Lý do | Hệ quả |
|---|---|---|---|
| 17 | CD đẩy đúng image mà CI đã build, quét và test | Không build lại nên bản chạy thật giống hệt bản đã kiểm tra | Image được chuyển qua artifact, giữ 3 ngày |
| 18 | Tag image là commit SHA đầy đủ, không có `latest` | ĐC 7.3 | Luôn biết bản nào đang chạy |
| 19 | Trivy chặn khi có lỗi `CRITICAL` đã có bản vá; `HIGH` chỉ báo cáo | Chặn việc sửa được, không chặn vì lỗi chưa ai vá | Cần xem báo cáo `HIGH` định kỳ |
| 20 | Bản deploy nằm trong `.deploy/` với project Compose, volume và cổng riêng (9088, 9300, ...) | VPS cũng là máy phát triển. Deploy không đụng dữ liệu và stack đang phát triển | Chạy cả hai stack cần khoảng 6 GB RAM |
| 21 | `.env` trên server tự sinh mật khẩu ngẫu nhiên ở lần deploy đầu | Không phải truyền mật khẩu qua GitHub | Xem mật khẩu trực tiếp trong `.deploy/shared/.env` |
| 22 | Token GHCR là token tạm của workflow, truyền qua stdin rồi xóa | Không cần tạo token dài hạn | Rollback dùng image còn trên server |
| 23 | Bản lỗi có kiểm soát bật bằng biến `DEMO_FAULT`, không phải mã lỗi trong repo | Demo rollback được mà nhánh chính luôn sạch | Chỉ Enrollment bị ảnh hưởng |

## Kiểm thử

| # | Quyết định | Lý do | Hệ quả |
|---|---|---|---|
| 24 | Script Python thay cho Postman | Đã chốt với chủ dự án. Chạy được trong CI và sau deploy | Không có collection để bấm tay |
| 25 | Integration test dùng PostgreSQL và RabbitMQ thật qua Testcontainers | Khóa, `ON CONFLICT` và DLQ không giả lập đúng được | Cần Docker khi chạy test |
| 26 | Checkstyle chỉ bật luật bắt lỗi, không ép định dạng | Tránh commit sửa định dạng hàng loạt | Kiểu trình bày do người review giữ |

## Giám sát và log

| # | Quyết định | Lý do | Hệ quả |
|---|---|---|---|
| 28 | Log JSON (ECS) ghi ra file, Fluent Bit đọc; console vẫn dạng chữ | Stack trace nằm gọn trong một bản ghi, `docker compose logs` vẫn dễ đọc | Log được ghi hai nơi, mỗi service tối đa 100 MB |
| 29 | Index `learning-logs-*`, dòng không phải JSON được đưa vào `message` | Trường `log` dạng chuỗi xung đột với `log.level` và làm Elasticsearch từ chối log | Index `learning-*` cũ trên máy phát triển được giữ nguyên, có thể xóa tay |
| 30 | Cảnh báo xem trong Prometheus và Grafana, không gửi email hay chat | ĐC chỉ yêu cầu quan sát được sự cố, gửi ra ngoài cần thêm secret | Muốn nhận tin nhắn thì thêm Alertmanager |
| 31 | EFK là profile `logs`, không bật mặc định | Cần thêm khoảng 2 GB RAM | Trên server bật bằng `COMPOSE_PROFILES=logs` trong `shared/.env` |

## Hoàn tất

| # | Quyết định | Lý do | Hệ quả |
|---|---|---|---|
| 32 | RabbitMQ có `hostname` cố định | RabbitMQ lưu dữ liệu theo tên node. Tên container đổi khi tạo lại, nên message đang chờ sẽ không còn hiện ra. Đã thử: message còn nguyên sau khi tạo lại container | Stack phát triển chuyển sang node mới; dữ liệu node cũ vẫn nằm trong volume |
| 33 | `main` bắt buộc qua PR và check `CI passed`, áp dụng cả với admin; không bắt buộc người duyệt | ĐC 7.1 và 8: pipeline phải chặn được thay đổi lỗi. GitHub không cho tự duyệt PR của mình, repo chỉ có một người | Có thêm thành viên thì nên yêu cầu một lượt duyệt |
| 34 | Dockerfile có stage `dependencies` tải thư viện một lần cho cả sáu image, phần build chạy offline | Sáu job cùng tải lại thư viện nên Maven Central trả 429, làm CI trên `main` hỏng dù code không lỗi | Thêm service thì thêm một dòng `COPY` cho `build.gradle.kts` của nó. Sửa file Gradle thì tải lại một lần |
| 35 | CI và CD đặt `shell: bash` để bật `pipefail` | `ssh ... \| tee` nuốt mã lỗi: deploy thất bại, server đã rollback mà workflow vẫn xanh | Bản lỗi giờ làm CD đỏ |
| 36 | Mọi service khai báo đủ queue và binding, danh sách nằm trong `MessagingInfrastructure` | RabbitMQ xác nhận event khi có một queue nhận. Trên môi trường mới, service khởi động chậm hơn mất event gửi trước khi queue của nó tồn tại; CI đã gặp lỗi này | Thêm service nhận event thì thêm một dòng vào danh sách. Bỏ một service thì phải xóa queue của nó |
| 37 | Bù trừ tự động bằng sự kiện (saga choreography): service lỗi phát `enrollment.failed`, Enrollment tự hủy | Trước đó ghi danh vẫn "Đang học" dù Progress không mở được quyền. Luồng chỉ có một bước cần hoàn tác nên không cần service điều phối riêng | Lỗi kéo dài hơn 3 lần thử (khoảng 3 giây) thì ghi danh bị hủy, học viên phải ghi danh lại. Service dừng hẳn thì không hủy: event chờ trong queue. Message gốc vẫn vào DLQ để tìm nguyên nhân |
