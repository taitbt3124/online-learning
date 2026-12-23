# Hướng dẫn chạy và hoàn thiện dự án bằng IntelliJ IDEA

## 1. Chuẩn bị

1. Cài IntelliJ IDEA, JDK 21, Docker Engine và Docker Compose.
2. Khởi động Docker trước khi chạy dự án.
3. Mở IntelliJ IDEA, chọn Open và chọn thư mục online-learning.
4. Chờ IntelliJ nhận diện build.gradle và đồng bộ Gradle. Nếu được hỏi, chọn mở dưới dạng dự án Gradle.
5. Trong Project Structure, chọn Project SDK là JDK 21.
6. Trong Settings, mở Build, Execution, Deployment → Build Tools → Gradle. Chọn Gradle Wrapper và chọn JDK 21 cho Gradle JVM.
7. Chờ quá trình tải dependency hoàn tất. Lần đầu có thể mất vài phút.

Thư mục cần mở nằm tại

```text
/home/trantai/Documents/Codex/2026-12-14/m/outputs/online-learning
```

## 2. Chạy trong IntelliJ

1. Mở danh sách Run Configuration ở góc trên bên phải.
2. Chọn Start platform rồi nhấn Run.
3. Chờ cửa sổ Run báo BUILD SUCCESSFUL. Docker sẽ build image và khởi động các dịch vụ.
4. Chọn Platform status và nhấn Run để xem trạng thái container.
5. Mở http://localhost:8088 để dùng ứng dụng.
6. Mở http://localhost:3000 để xem Grafana và http://localhost:9090 để xem Prometheus.
7. Muốn xem log tập trung, chọn Start logging và nhấn Run. Sau khi Kibana sẵn sàng, mở http://localhost:5601.
8. Khi xong, chọn Stop platform và nhấn Run. Các volume dữ liệu được giữ lại.

Các cấu hình Run được lưu trong thư mục .run. Nếu danh sách chưa hiện, mở cửa sổ Gradle → Tasks → local platform và chạy tác vụ tương ứng. Có thể dùng nút đồng bộ Gradle để nạp lại dự án.

| Cấu hình | Tác vụ Gradle | Công dụng |
|---|---|---|
| Start platform | localUp | Build và chạy nền tảng |
| Start logging | localLogs | Chạy nền tảng cùng bộ log |
| Stop platform | localDown | Dừng toàn bộ container của dự án |
| Platform status | localStatus | Xem trạng thái |
| Business smoke | localSmoke | Chạy kiểm tra luồng nghiệp vụ |

Các tác vụ gọi Docker Compose từ Gradle. Sáu dịch vụ Java chạy trong container. Chạy riêng lớp Application bằng nút Java cần chuẩn bị các phụ thuộc và vai trò tương ứng nên cách chạy chuẩn là Start platform.

## 3. Kiểm tra chức năng

1. Chạy Start platform, chờ các dịch vụ báo healthy trong Platform status.
2. Mở trang ứng dụng và tìm khóa Nhập môn DevOps.
3. Nhấn Ghi danh, kiểm tra kết quả active là true.
4. Nhấn Hoàn thành bài học, kiểm tra có userId, courseId và lessonId.
5. Nhấn Trả lời đúng, kiểm tra score là 100.
6. Nhấn Trả lời sai, kiểm tra score là 0.
7. Nhấn Xem tiến độ và thông báo. Thông báo có thể xuất hiện sau vài giây.
8. Chạy Business smoke để kiểm tra thêm việc ghi tiến độ và gửi lại kết quả với cùng mã yêu cầu.

Lưu ảnh giao diện và kết quả chạy làm minh chứng. Dữ liệu mẫu và kết quả từ lần chạy trước có thể vẫn còn trong volume.

## 4. Xem cách chia Microservices

1. Mở compose.yml và tìm sáu dịch vụ user, course, enrollment, progress, assessment và notification.
2. Mở thư mục src/main/java/vn/utc/learning và đọc các lớp Users, Courses, Enrollment, Progress, Assessment và Notifications.
3. Mỗi lớp chọn vai trò bằng ConditionalOnProperty. Compose truyền SERVICE_ROLE cho từng container.
4. Mở src/main/resources/schema-*.sql và infra/postgres/init.sql để xem các database và bảng của từng dịch vụ.
5. Xem Enrollment để thấy lời gọi Course qua REST và sự kiện ghi danh qua RabbitMQ. Xem Notifications để thấy phần nhận sự kiện.
6. Dùng docs/architecture.md và docs/api.md khi trình bày sơ đồ và API.

Hiện các dịch vụ dùng chung một mã nguồn và một image. Chúng chạy trong các container riêng và có database riêng.

## 5. Kiểm tra CI và chuẩn bị minh chứng

1. Mở cửa sổ Git trong IntelliJ và xem lịch sử commit cục bộ.
2. Tạo nhánh tính năng cho một thay đổi nhỏ.
3. Chạy tác vụ test trong cửa sổ Gradle, sau đó xem build/reports/tests/test/index.html.
4. Đưa repository lên GitHub và mở Pull Request. Workflow .github/workflows/ci.yml chạy build, test, build image và smoke test khi GitHub Actions được sử dụng.
5. Xem kết quả từng bước trên trang Actions. Lưu liên kết PR và lần chạy workflow.
6. Để minh họa test thất bại, trên một nhánh demo thay đổi một kỳ vọng trong GradingTest, mở PR và quan sát workflow báo lỗi. Khôi phục kỳ vọng đúng trước khi merge.

Workflow hiện có phần CI. Việc chạy trên GitHub và review PR thực tế cần được thực hiện trên repository của nhóm.

## 6. Theo dõi và log

1. Chạy Start platform và mở Grafana.
2. Mở dashboard Online Learning. Tạo thêm lượt ghi danh hoặc trả lời để quan sát request và độ trễ.
3. Mở Prometheus và xem các target của job learning. Dashboard lấy dữ liệu từ các dịch vụ đang chạy.
4. Chạy Start logging. Khi Kibana sẵn sàng, tạo index pattern learning* trong phần quản lý dữ liệu.
5. Mở Discover, tìm theo service, level hoặc correlation. Mã X-Correlation-ID nằm trong response HTTP.
6. Để minh họa dịch vụ ngừng hoạt động, mở Terminal trong IntelliJ và chạy docker compose stop course. Quan sát target course và cảnh báo LearningServiceDown trong Prometheus sau khoảng một phút.
7. Chạy docker compose start course. Xem trạng thái và thử lại luồng ghi danh khi dịch vụ đã healthy.

Chụp dashboard, cảnh báo và log tương ứng với lần demo. Cảnh báo hiện được khai báo trong Prometheus, chưa có kênh gửi thông báo bên ngoài.

## 7. Chuẩn bị triển khai khi có VPS

1. Chuẩn bị máy Linux có Docker Compose và đủ tài nguyên cho các dịch vụ. Bộ log cần thêm RAM.
2. Đưa mã nguồn và các file Compose lên máy chủ. Chuẩn bị cấu hình môi trường phù hợp cho máy chủ.
3. Nếu chuyển dữ liệu hiện có, sao lưu các database PostgreSQL và khôi phục trên máy đích trước khi chạy ứng dụng.
4. Có thể build và chạy bằng docker compose up -d --build --wait trên máy đích.
5. Với image đã phát hành, đặt LEARNING_IMAGE thành tên image có tag phiên bản. Script scripts/deploy.sh nhận image mới và image trước đó.
6. Chạy bash scripts/deploy.sh IMAGE_TAG PREVIOUS_IMAGE_TAG khi hai image đã có trong registry và máy chủ truy cập được. Script kiểm tra khởi động và luồng nghiệp vụ, sau đó thử quay lại image trước nếu kiểm tra thất bại.
7. Lưu kết quả triển khai và kết quả kiểm tra. Việc quay lại image không hoàn tác dữ liệu đã thay đổi.

Việc phát hành image lên GHCR và tự động triển khai từ GitHub Actions chưa được hoàn tất. Cần tài khoản GitHub, registry và VPS thực tế để hoàn thành và ghi minh chứng.

## 8. Danh sách đối chiếu đề cương

| Hạng mục | Hiện trạng | Việc cần hoàn thành |
|---|---|---|
| Kiến trúc | Sáu vai trò, database riêng, sơ đồ có sẵn | Giải thích ranh giới dữ liệu và luồng REST, RabbitMQ |
| Chức năng | Có khóa học, ghi danh, tiến độ, chấm điểm, thông báo | Demo các luồng và lưu kết quả |
| Docker | Có Dockerfile, Compose, volume, health check | Chạy lại từ máy khác nếu cần minh chứng tái triển khai |
| CI | Có workflow build và test | Chạy PR thật, lưu kết quả và review |
| CD | Có script triển khai và thử quay lại image | Hoàn thiện phát hành GHCR, tự động triển khai và demo trên VPS |
| Monitoring | Có dashboard và cảnh báo trong Prometheus | Demo thay đổi metrics và cảnh báo |
| Logging | Có Fluent Bit, Elasticsearch và Kibana | Lưu ảnh tìm log theo Correlation ID |
| Testing và độ tin cậy | Có unit test, smoke test, kiểm tra trùng tiến độ | Bổ sung integration test tự động và minh chứng phục hồi |
| Bảo mật | Chưa hoàn thành | Người phụ trách cần thực hiện và cung cấp minh chứng theo đề cương |
| Tài liệu | Có README, API, kiến trúc và hướng dẫn triển khai | Cập nhật theo kết quả thực tế |
| Demo và bảo vệ | Có dữ liệu mẫu và luồng demo | Chuẩn bị PR, video hoặc ảnh minh chứng và trình bày |

## 9. Thứ tự hoàn thành

1. Chạy ứng dụng trong IntelliJ và thực hiện luồng nghiệp vụ.
2. Chạy unit test và smoke test, lưu báo cáo.
3. Hoàn thiện phần integration test và kịch bản phục hồi theo đề cương.
4. Bật monitoring và log, lưu minh chứng.
5. Hoàn thành các phần còn thiếu trong bảng đối chiếu.
6. Khi có VPS, thực hiện triển khai, kiểm tra sau triển khai và demo quay lại phiên bản trước.
7. Cập nhật README, sơ đồ và báo cáo theo kết quả thực tế.
8. Tập trình bày luồng ghi danh, giao tiếp giữa dịch vụ và kết quả demo.

## 10. Khi gặp lỗi

- Nếu Docker không chạy, khởi động Docker rồi chạy lại Start platform.
- Nếu Gradle không đồng bộ, kiểm tra JDK 21 và chọn Reload All Gradle Projects.
- Nếu cổng đã được dùng, kiểm tra dịch vụ đang dùng cổng. Có thể đổi WEB_PORT hoặc GRAFANA_PORT trong .env.
- Nếu một container chưa healthy, xem output của Start platform và dùng docker compose logs tên_dịch_vụ trong Terminal của IntelliJ.
- Nếu ứng dụng chưa có dữ liệu mới, kiểm tra dịch vụ phụ thuộc và chờ xử lý sự kiện.

## 11. Hoàn thiện phần còn thiếu

### Kiểm thử nghiệp vụ

1. Xem scripts/smoke.py để biết các luồng đã được kiểm tra qua HTTP.
2. Bổ sung trường hợp chưa ghi danh, bài học không thuộc khóa học và đáp án ngoài phạm vi vào bộ kiểm thử nghiệp vụ.
3. Thêm kiểm thử tự động cho các trường hợp đó. Chạy test trong Gradle.
4. Chạy Business smoke sau khi nền tảng đã sẵn sàng. Lưu báo cáo và kết quả chạy.

### Phát hành và triển khai

1. Sau khi PR đạt CI và được review, merge vào nhánh chính.
2. Build image theo commit hoặc phiên bản. Dùng một tag riêng cho mỗi bản phát hành.
3. Khi đã có quyền sử dụng GHCR, phát hành image với tên repository thực tế. Ví dụ thay OWNER, REPO và COMMIT_SHA bằng giá trị của dự án.

```bash
docker tag online-learning:local ghcr.io/OWNER/REPO/learning:COMMIT_SHA
docker push ghcr.io/OWNER/REPO/learning:COMMIT_SHA
```

4. Trên VPS, dùng file Compose và script triển khai trong repository. Ghi lại tên image đang chạy trước khi triển khai bản mới.
5. Chạy scripts/deploy.sh với tên image mới và image trước đó như mục 7. Lưu kết quả health check và smoke test.
6. Sau khi luồng thủ công hoạt động, bổ sung các bước phát hành và triển khai vào workflow CD của nhóm. Workflow hiện tại chỉ thực hiện CI.
7. Thực hiện một lần quay lại phiên bản trước trên môi trường demo và lưu kết quả.

### Minh chứng bảo vệ

1. Lưu liên kết PR, kết quả review và lần chạy CI thành công cùng một lần chạy test thất bại.
2. Lưu tag image và kết quả triển khai, kiểm tra sau triển khai và quay lại phiên bản trước.
3. Lưu ảnh Grafana, cảnh báo Prometheus và kết quả tìm Correlation ID trong Kibana.
4. Chuẩn bị trình bày sơ đồ dịch vụ, dữ liệu từng dịch vụ và luồng ghi danh.
5. Đối chiếu bảng mục 8 với đề cương. Các phần chưa thực hiện cần được người phụ trách hoàn thành trước khi nộp.

## Tài liệu IntelliJ

[Gradle projects](https://www.jetbrains.com/help/idea/work-with-gradle-projects.html)

[Gradle settings](https://www.jetbrains.com/help/idea/gradle-settings.html)

[Gradle tasks](https://www.jetbrains.com/help/idea/work-with-gradle-tasks.html)
