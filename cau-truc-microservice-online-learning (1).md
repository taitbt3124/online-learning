# Cấu trúc code microservice: Nền tảng học trực tuyến

Stack: Java 21, Spring Boot 4.1.x, Spring Cloud 2025.1.5, Gradle (Kotlin DSL), PostgreSQL, RabbitMQ, Docker Compose, GitHub Actions, GHCR, Prometheus/Grafana, EFK.

Đây là khung thiết kế và cấu hình mẫu, chưa được build hay chạy thử.

## 1. Kiến trúc tổng thể

```mermaid
flowchart LR
    C[Client / Postman] --> G[api-gateway :8080]
    G --> U[user :8081]
    G --> CO[course :8082]
    G --> E[enrollment :8083]
    G --> P[progress :8084]
    G --> A[assessment :8085]
    G --> N[notification :8086]
    E -->|REST| CO
    CO & E & P & A -->|publish| MQ[(RabbitMQ)]
    MQ -->|consume| CO & E & P & A & N
    U & CO & E & P & A & N --> DB[(PostgreSQL: 6 database)]
    CO --> FS[(Volume tài liệu: slide, PDF, video)]
```

| Quyết định | Lựa chọn | Lý do |
|---|---|---|
| Repository | Monorepo | Một workflow, dễ chấm và demo |
| Gateway | Spring Cloud Gateway | Cùng hệ sinh thái, dễ gắn JWT và Correlation ID |
| Broker | RabbitMQ | Nhẹ hơn Kafka, đủ cho quy mô này |
| Database | 1 PostgreSQL, 6 database, 6 user riêng | Tiết kiệm RAM mà vẫn tách dữ liệu |
| Service discovery | DNS của Docker Compose | Không cần Eureka |

## 2. Cây thư mục

```text
online-learning/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── gradlew
├── libs/
│   ├── common-web/            # CorrelationIdFilter, ApiError, GlobalExceptionHandler, JWT converter
│   └── common-messaging/      # EventEnvelope, OutboxRelay, ProcessedEventStore, Rabbit config
├── services/
│   ├── api-gateway/
│   ├── user-service/
│   ├── course-service/
│   ├── enrollment-service/
│   ├── progress-service/
│   ├── assessment-service/
│   └── notification-service/
├── deploy/
│   ├── docker-compose.yml
│   ├── docker-compose.observability.yml
│   ├── .env.example
│   ├── postgres/init-databases.sh
│   ├── rabbitmq/definitions.json
│   ├── prometheus/{prometheus.yml, alerts.yml}
│   ├── grafana/{provisioning/, dashboards/}
│   ├── fluent-bit/{fluent-bit.conf, parsers.conf}
│   ├── elasticsearch/ilm-policy.json
│   └── scripts/{deploy.sh, rollback.sh, smoke-test.sh}
├── .github/
│   ├── workflows/{ci.yml, cd.yml}
│   └── pull_request_template.md
├── postman/online-learning.postman_collection.json
├── docs/
│   ├── architecture.md
│   ├── business-flows.md
│   ├── api.md
│   ├── events.md
│   ├── runbook.md
│   └── evidence/              # ảnh CI, Grafana, Kibana, rollback
├── .gitignore                 # có .env, *.pem, build/
├── .dockerignore
└── README.md
```

## 3. Cấu trúc bên trong một service

Mọi service nghiệp vụ dùng chung mẫu này (ví dụ `enrollment-service`):

```text
enrollment-service/
├── build.gradle.kts
├── Dockerfile
└── src/
    ├── main/java/com/onlinelearning/enrollment/
    │   ├── EnrollmentApplication.java
    │   ├── api/
    │   │   ├── EnrollmentController.java
    │   │   └── dto/{EnrollRequest, EnrollmentResponse}.java
    │   ├── application/
    │   │   └── EnrollmentService.java        # nghiệp vụ, @Transactional
    │   ├── domain/
    │   │   ├── Enrollment.java
    │   │   ├── EnrollmentStatus.java         # ACTIVE, CANCELLED, COMPLETED
    │   │   └── EnrollmentRepository.java
    │   ├── client/
    │   │   └── CourseClient.java             # RestClient, timeout, retry
    │   ├── messaging/
    │   │   ├── EnrollmentEventPublisher.java # ghi outbox
    │   │   └── ProgressEventListener.java    # course.completed
    │   └── config/{SecurityConfig, RabbitConfig}.java
    ├── main/resources/
    │   ├── application.yml
    │   └── db/migration/V1__init.sql
    └── test/java/com/onlinelearning/enrollment/
        ├── application/EnrollmentServiceTest.java     # JUnit 5 + Mockito
        └── integration/EnrollmentFlowIT.java          # Testcontainers
```

Quy tắc phụ thuộc: `api` → `application` → `domain`. Controller không gọi repository trực tiếp, và không trả entity ra ngoài.

`api-gateway` chỉ có `GatewayApplication`, `config/SecurityConfig`, `filter/CorrelationIdGlobalFilter` và `application.yml` khai báo route. Gateway chạy WebFlux nên không dùng filter servlet của `common-web`.

## 4. Thiết kế từng service

Đường dẫn đều có tiền tố `/api/v1`.

### 4.1 User Service

| Lớp chính | `AuthController`, `UserController`, `AuthService`, `JwtIssuer`, `User`, `Role` |
|---|---|
| Bảng | `users(id, email UNIQUE, password_hash, full_name, role, enabled)`, `refresh_tokens` |
| API | `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `GET /users/me`, `PATCH /users/{id}/role` |
| Quyền | Đăng ký luôn là `STUDENT`; chỉ `ADMIN` đổi role |

JWT ký RS256. User Service giữ private key, các service khác chỉ có public key (qua JWKS).

### 4.2 Course Service

| Lớp chính | `CourseController`, `ChapterController`, `LessonController`, `CourseService` |
|---|---|
| Bảng | `courses(id, instructor_id, title, status)`, `chapters(id, course_id, position)`, `lessons(id, chapter_id, title, content, position)`, `lesson_materials(id, lesson_id, type, original_name, stored_name, content_type, size_bytes, created_at)`, `active_enrollments`, `processed_events`, `outbox` |
| API | `POST /courses`, `GET /courses`, `GET /courses/{id}`, `POST /courses/{id}/chapters`, `POST /chapters/{id}/lessons`, `POST /courses/{id}/publish` |
| Quyền | `INSTRUCTOR` chỉ sửa khóa học có `instructor_id` bằng `sub` trong token |

### 4.3 Enrollment Service

| Bảng | `enrollments(id, student_id, course_id, status, version, UNIQUE(student_id, course_id))`, `published_courses`, `processed_events`, `outbox` |
|---|---|
| API | `POST /enrollments`, `DELETE /enrollments/{id}`, `GET /enrollments/me` |
| Quy tắc | Chỉ ghi danh khóa `PUBLISHED`; ghi danh lặp trả về bản ghi cũ; hủy rồi ghi danh lại thì kích hoạt lại |

### 4.4 Learning Progress Service

| Bảng | `lesson_progress(student_id, lesson_id, course_id, completed_at, PK(student_id, lesson_id))`, `course_lessons`, `active_enrollments`, `processed_events`, `outbox` |
|---|---|
| API | `PUT /progress/lessons/{lessonId}/complete`, `GET /progress/courses/{courseId}` |
| Quy tắc | Khóa chính chặn ghi lặp; chỉ học viên đang ghi danh được cập nhật |

`course_lessons` và `active_enrollments` là bản sao dữ liệu dựng từ event, không đọc database của service khác.

### 4.5 Assessment Service

| Bảng | `quizzes`, `questions(id, quiz_id, type, max_score)`, `choices(is_correct)`, `submissions(id, quiz_id, student_id, idempotency_key, status, score, graded_by, graded_at, UNIQUE(student_id, idempotency_key))`, `submission_answers(id, submission_id, question_id, choice_id, text_answer, score, feedback)`, `published_courses`, `active_enrollments`, `processed_events`, `outbox` |
|---|---|
| API | `POST /quizzes`, `GET /quizzes/{id}`, `POST /quizzes/{id}/submissions` (header `Idempotency-Key`), `GET /submissions/me` |
| Quy tắc | Response cho học viên không chứa đáp án đúng; trắc nghiệm chấm tự động, tự luận chờ giáo viên chấm; lưu bài và ghi outbox trong cùng một transaction |

Giảng viên tạo quiz sau khi khóa học đã publish, để service kiểm tra được quyền sở hữu qua `published_courses`.

### 4.6 Notification Service

| Bảng | `notifications(id, user_id, type, message, read_at)`, `processed_events` |
|---|---|
| API | `GET /notifications/me`, `PATCH /notifications/{id}/read` |
| Quy tắc | Chỉ lưu thông báo trong hệ thống; gửi email là phần mở rộng |

## 5. Hợp đồng event

Topic exchange `learning.events`. Mỗi consumer có queue riêng và một dead-letter queue (`<queue>.dlq`).

| Routing key | Publisher | Consumer | Payload chính |
|---|---|---|---|
| `course.published` | course | enrollment, progress, assessment | `courseId, instructorId, lessonIds` |
| `enrollment.created` | enrollment | course, progress, assessment, notification | `enrollmentId, studentId, courseId, version` |
| `enrollment.cancelled` | enrollment | course, progress, assessment, notification | như trên |
| `course.completed` | progress | enrollment, notification | `studentId, courseId` |
| `assessment.submitted` | assessment | notification (báo giáo viên có bài cần chấm) | `submissionId, quizId, instructorId` |
| `assessment.graded` | assessment | notification | `submissionId, studentId, quizId, score` |

```json
{
  "eventId": "uuid",
  "type": "enrollment.created",
  "occurredAt": "2026-12-26T10:00:00Z",
  "correlationId": "uuid",
  "payload": { "enrollmentId": "uuid", "studentId": "uuid", "courseId": "uuid", "version": 1 }
}
```

Độ tin cậy:

- **Outbox:** ghi dữ liệu nghiệp vụ và event trong một transaction; `OutboxRelay` gửi lên RabbitMQ và chỉ đánh dấu đã gửi khi có publisher confirm.
- **Idempotent consumer:** lưu `eventId` vào `processed_events` trong cùng transaction xử lý.
- **Sai thứ tự:** consumer bỏ qua event ghi danh có `version` nhỏ hơn bản đang lưu.
- **Retry:** tối đa 3 lần, có backoff, sau đó chuyển vào DLQ.

## 6. Cấu hình mẫu

### `settings.gradle.kts`

```kotlin
rootProject.name = "online-learning"

dependencyResolutionManagement {
    repositories { mavenCentral() }
}

include("libs:common-web", "libs:common-messaging")
listOf("api-gateway", "user-service", "course-service", "enrollment-service",
       "progress-service", "assessment-service", "notification-service")
    .forEach { include("services:$it") }
```

### `services/enrollment-service/build.gradle.kts`

```kotlin
plugins {
    java
    id("org.springframework.boot") version "4.1.2"
    id("io.spring.dependency-management") version "1.1.7"
}

java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }

dependencies {
    implementation(project(":libs:common-web"))
    implementation(project(":libs:common-messaging"))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-amqp")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-rabbitmq")
}

tasks.test { useJUnitPlatform() }
```

### `application.yml`

```yaml
server:
  port: 8083
  shutdown: graceful
spring:
  application.name: enrollment-service
  datasource:
    url: jdbc:postgresql://postgres:5432/enrollment_db
    username: ${DB_USER}
    password: ${DB_PASSWORD}
  jpa:
    hibernate.ddl-auto: validate
    open-in-view: false
  rabbitmq:
    host: rabbitmq
    username: ${RABBITMQ_USER}
    password: ${RABBITMQ_PASSWORD}
  security.oauth2.resourceserver.jwt.jwk-set-uri: http://user-service:8081/.well-known/jwks.json
  http.clients:
    connect-timeout: 2s
    read-timeout: 3s
management:
  endpoints.web.exposure.include: health,prometheus
  endpoint.health.probes.enabled: true
logging.structured.format.console: ecs
```

Không route `/actuator/**` qua gateway.

Riêng `course-service` thêm:

```yaml
spring:
  servlet.multipart:
    max-file-size: 200MB
    max-request-size: 220MB
app:
  storage.root: /data/materials
  file-url:
    secret: ${FILE_URL_SECRET}
    ttl: 2h
```

```yaml
# docker-compose.yml
services:
  course-service:
    volumes:
      - materials:/data/materials
volumes:
  materials:
```

Dockerfile của `course-service` phải tạo sẵn thư mục cho user không phải root, đặt trước `USER app`: `RUN mkdir -p /data/materials && chown app /data/materials`.

### `Dockerfile` (build context là thư mục gốc)

```dockerfile
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
RUN ./gradlew :services:enrollment-service:bootJar --no-daemon
RUN cp services/enrollment-service/build/libs/*.jar /app.jar \
 && java -Djarmode=tools -jar /app.jar extract --layers --launcher --destination /layers

FROM eclipse-temurin:21-jre
RUN useradd -r -u 10001 app
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
USER app
ENTRYPOINT ["java","-XX:MaxRAMPercentage=60","org.springframework.boot.loader.launch.JarLauncher"]
```

### `docker-compose.yml` (trích một service)

```yaml
services:
  enrollment-service:
    image: ghcr.io/${GH_OWNER}/enrollment-service:${IMAGE_TAG}
    environment:                      # giá trị lấy từ deploy/.env
      DB_USER: ${ENROLLMENT_DB_USER}
      DB_PASSWORD: ${ENROLLMENT_DB_PASSWORD}
      RABBITMQ_USER: ${RABBITMQ_USER}
      RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD}
    depends_on:
      postgres: { condition: service_healthy }
      rabbitmq: { condition: service_healthy }
    healthcheck:
      test: ["CMD", "bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8083 && printf 'GET /actuator/health/readiness HTTP/1.0\\r\\n\\r\\n' >&3 && grep -q UP <&3"]
      interval: 15s
      retries: 10
      start_period: 60s
    restart: unless-stopped
    mem_limit: 450m
    networks: [backend]
networks:
  backend:
```

## 7. CI/CD

`ci.yml`, chạy khi mở Pull Request và push vào `main`:

1. Checkout, cài JDK 21, bật cache Gradle.
2. `./gradlew build` (unit test, integration test, Spotless/Checkstyle; cần cấu hình thêm plugin).
3. Upload test report làm artifact.
4. Build image từng service bằng matrix.
5. Quét Trivy, fail khi có lỗ hổng `CRITICAL`.

`cd.yml`, chạy khi CI trên `main` thành công:

1. Build và push image lên GHCR với tag là commit SHA.
2. SSH vào server bằng key lưu trong GitHub Secrets.
3. `deploy.sh <sha>`: lưu tag đang chạy, `docker compose pull`, `up -d --wait`.
4. `smoke-test.sh`: đăng nhập, xem khóa học, ghi danh.
5. Nếu bước 3 hoặc 4 lỗi thì chạy `rollback.sh` về tag trước.

Rollback chỉ đổi image, không đổi schema database. Vì vậy migration phải tương thích ngược.

## 8. Monitoring và logging

| Thành phần | Nội dung |
|---|---|
| Prometheus | Scrape `/actuator/prometheus`, node-exporter, RabbitMQ |
| Grafana | Dashboard tổng quan và theo service: CPU, memory, JVM, request rate, latency, error rate |
| Cảnh báo | `up == 0` trong 1 phút; tỷ lệ HTTP 5xx trên 5% trong 5 phút |
| Fluent Bit | Đọc log container, parse JSON, gửi Elasticsearch |
| Correlation ID | Header `X-Correlation-ID`: gateway tạo nếu thiếu, service đưa vào MDC, truyền qua REST và event |

Không log mật khẩu, token hay nội dung bài làm.

### Lưu ý với VPS 6 GB RAM

Chạy 7 JVM cùng EFK khá sát giới hạn (ước lượng 5 đến 6 GB). Nên:

- Thêm 4 GB swap.
- Đặt heap Elasticsearch 512 MB, chạy single-node.
- Giữ log vài ngày để không đầy ổ đĩa.
- Build image trên GitHub Actions, không build trên VPS.

## 9. Thứ tự triển khai

| Bước | Việc làm | Xong khi |
|---|---|---|
| 1 | Khung Gradle, hai thư viện chung, PostgreSQL, RabbitMQ | `./gradlew build` qua |
| 2 | User Service và Gateway | Đăng nhập lấy được JWT |
| 3 | Course và Enrollment | Ghi danh được khóa đã publish |
| 4 | Progress, Assessment, Notification | Chạy trọn luồng event |
| 5 | Dockerfile, Compose | `docker compose up` toàn bộ healthy |
| 6 | CI/CD | Push là tự deploy, rollback được |
| 7 | Monitoring, logging | Tra được một request theo Correlation ID |
| 8 | Kịch bản demo, tài liệu | Đủ minh chứng theo đề cương |

## 10. Đối chiếu tiêu chí chấm

| Hạng mục (điểm) | Nằm ở |
|---|---|
| Kiến trúc (10) | Mục 1, 4, 5; `docs/` |
| Chức năng (10) | `services/` |
| Docker, Compose (10) | `Dockerfile`, `deploy/` |
| CI (10) | `.github/workflows/ci.yml` |
| CD (15) | `cd.yml`, `deploy/scripts/` |
| Monitoring (10) | `deploy/prometheus`, `deploy/grafana` |
| Logging (10) | `deploy/fluent-bit`, `common-web` |
| Testing, Security, Resilience (10) | `src/test`, Trivy, outbox, DLQ |
| Tài liệu (5) | `README.md`, `docs/` |
| Demo (10) | `docs/runbook.md`, `docs/evidence/` |

## 11. Toàn bộ các luồng

### 11.0 Đường đi chung của một request

```mermaid
sequenceDiagram
    participant C as Client
    participant G as Gateway
    participant S as Service
    participant D as DB
    C->>G: Request kèm Bearer JWT
    G->>G: CorrelationIdGlobalFilter, kiểm tra JWT
    G->>S: Chuyển tiếp kèm X-Correlation-ID
    S->>S: CorrelationIdFilter, SecurityConfig kiểm tra lại JWT và role
    S->>S: Controller (validate DTO) gọi Service
    S->>D: Repository trong @Transactional
    S-->>C: DTO hoặc ApiError (qua Gateway)
```

`/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` không yêu cầu access token (logout dùng refresh token). `/files/**` cũng không yêu cầu access token nhưng bắt buộc có chữ ký còn hạn trên URL. Trong từng service, `SecurityConfig` cũng mở `/actuator/health/**` và `/actuator/prometheus` trong mạng nội bộ, nếu không healthcheck và Prometheus sẽ bị `401`. User Service mở thêm `/.well-known/jwks.json`.

| Route tại Gateway (sau `/api/v1`) | Service |
|---|---|
| `/auth/**`, `/users/**` | user |
| `/courses/**`, `/chapters/**`, `/lessons/**`, `/materials/**`, `/files/**` | course |
| `/enrollments/**` | enrollment |
| `/progress/**` | progress |
| `/quizzes/**`, `/submissions/**` | assessment |
| `/notifications/**` | notification |

### 11.1 Đăng ký, đăng nhập, làm mới token, đổi quyền

```mermaid
sequenceDiagram
    participant C as Client
    participant A as AuthController
    participant S as AuthService
    participant D as user_db
    C->>A: POST /auth/register
    A->>S: register()
    S->>D: Lưu user, role STUDENT, mật khẩu BCrypt
    alt Email đã tồn tại
        S-->>C: 409
    else Hợp lệ
        S-->>C: 201
    end
    C->>A: POST /auth/login
    A->>S: login()
    alt Sai mật khẩu hoặc tài khoản bị khóa
        S-->>C: 401
    else Đúng
        S->>D: Lưu hash của refresh token
        S-->>C: access token (15 phút) và refresh token
    end
    C->>A: POST /auth/refresh
    A->>S: rotate()
    S->>D: Thu hồi token cũ, lưu token mới
    S-->>C: Cặp token mới, hoặc 401 nếu token đã thu hồi
```

Đổi quyền: `ADMIN` gọi `PATCH /users/{id}/role`, `UserController` → `UserService.changeRole()`. Quyền mới có hiệu lực từ access token kế tiếp. Tài khoản `ADMIN` đầu tiên được seed khi khởi động, mật khẩu lấy từ biến môi trường.

### 11.2 Tạo và publish khóa học

```mermaid
sequenceDiagram
    participant I as Giảng viên
    participant C as CourseService
    participant D as course_db
    participant R as OutboxRelay
    participant M as RabbitMQ
    participant X as Enrollment, Progress, Assessment
    I->>C: POST /courses
    C->>D: Lưu khóa học DRAFT
    I->>C: Thêm chapter, lesson kèm tài liệu
    C->>C: Kiểm tra instructor_id = sub
    I->>C: POST /courses/{id}/publish
    alt Không phải chủ khóa học
        C-->>I: 403
    else Chưa có bài học hoặc có bài thiếu tài liệu
        C-->>I: 422
    else Hợp lệ
        C->>D: PUBLISHED và ghi outbox (cùng transaction)
        C-->>I: 200
        R->>D: Đọc outbox chưa gửi
        R->>M: course.published
        M->>X: CourseEventListener lưu bản sao
    end
```

Để tiến độ luôn đúng, khóa đã publish không được thêm hay xóa bài học. Giáo viên vẫn được thêm hoặc thay tài liệu, miễn mỗi bài còn ít nhất một tài liệu.

### 11.3 Ghi danh

```mermaid
sequenceDiagram
    participant H as Học viên
    participant E as EnrollmentService
    participant CC as CourseClient
    participant D as enrollment_db
    participant M as RabbitMQ
    participant X as Course, Progress, Assessment, Notification
    H->>E: POST /enrollments
    E->>CC: GET /courses/{id}
    alt Course Service timeout hoặc lỗi sau khi retry
        E-->>H: 503
    else Khóa không tồn tại
        E-->>H: 404
    else Khóa chưa publish
        E-->>H: 409
    else Đã ghi danh
        E-->>H: 200 kèm bản ghi cũ
    else Hợp lệ
        E->>D: ACTIVE và ghi outbox
        E-->>H: 201
        E->>M: enrollment.created (qua OutboxRelay)
        M->>X: Lưu active_enrollments, tạo thông báo
    end
```

Hai request trùng nhau cùng lúc được chặn bằng `UNIQUE(student_id, course_id)`: bắt lỗi trùng rồi đọc lại bản ghi trong transaction mới.

### 11.4 Hủy ghi danh và ghi danh lại

```mermaid
sequenceDiagram
    participant H as Học viên
    participant E as EnrollmentService
    participant M as RabbitMQ
    participant X as Course, Progress, Assessment, Notification
    H->>E: DELETE /enrollments/{id}
    alt Không phải bản ghi của mình
        E-->>H: 403
    else Khóa đã hoàn thành
        E-->>H: 409
    else Hợp lệ
        E->>E: CANCELLED, tăng version, ghi outbox
        E-->>H: 204
        E->>M: enrollment.cancelled
        M->>X: Vô hiệu quyền học, giữ nguyên lịch sử
    end
```

Ghi danh lại dùng luồng 11.3: bản ghi chuyển về `ACTIVE`, tăng `version` và phát `enrollment.created`. Consumer giữ cả dòng đã hủy để so sánh `version`.

### 11.5 Cập nhật tiến độ và hoàn thành khóa

```mermaid
sequenceDiagram
    participant H as Học viên
    participant P as ProgressService
    participant D as progress_db
    participant M as RabbitMQ
    participant E as Enrollment
    participant N as Notification
    H->>P: PUT /progress/lessons/{lessonId}/complete
    P->>D: Kiểm tra course_lessons và active_enrollments
    alt Bài học không tồn tại
        P-->>H: 404
    else Chưa ghi danh
        P-->>H: 403
    else Đã hoàn thành trước đó
        P-->>H: 200, không phát event
    else Lần đầu
        P->>D: Insert lesson_progress
        opt Đủ tất cả bài học
            P->>D: Ghi outbox
            P->>M: course.completed
            M->>E: Chuyển COMPLETED
            M->>N: Thông báo hoàn thành
        end
        P-->>H: 200
    end
```

Khi kiểm tra "đủ bài", khóa dòng ghi danh (`SELECT ... FOR UPDATE`) để hai bài cuối gửi đồng thời không bị sót hoặc phát event hai lần.

### 11.6 Tạo quiz, làm bài và chấm bài

```mermaid
sequenceDiagram
    participant I as Giáo viên hoặc Admin
    participant H as Học viên
    participant A as AssessmentService
    participant M as RabbitMQ
    participant N as Notification
    I->>A: POST /quizzes (trắc nghiệm, tự luận)
    H->>A: GET /quizzes/{id}
    A-->>H: Câu hỏi, không có đáp án đúng
    H->>A: POST /quizzes/{id}/submissions, Idempotency-Key
    alt Không phải STUDENT hoặc chưa ghi danh
        A-->>H: 403
    else Key đã dùng
        A-->>H: 200 kèm kết quả cũ
    else Chỉ có trắc nghiệm
        A->>A: Chấm tự động, GRADED
        A-->>H: 201 kèm điểm
        A->>M: assessment.graded
    else Có câu tự luận
        A->>A: PENDING_GRADING
        A-->>H: 201, chờ chấm
        A->>M: assessment.submitted
        M->>N: Báo giáo viên
        I->>A: GET /quizzes/{id}/submissions
        I->>A: PUT /submissions/{id}/grade
        A->>A: Cộng điểm, GRADED
        A->>M: assessment.graded
    end
    M->>N: Báo điểm cho học viên
```

Chỉ `POST /quizzes` cần là giáo viên chủ khóa. Chấm bài dành cho giáo viên chủ khóa hoặc admin. Cùng key nhưng khác nội dung trả `409`.

### 11.7 Xem và đánh dấu thông báo

`GET /notifications/me` → `NotificationController` → `NotificationService` → lọc theo `user_id = sub`. `PATCH /notifications/{id}/read` chỉ cho chủ thông báo, người khác nhận `404`.

### 11.8 Truy vấn dữ liệu cá nhân

| Request | Xử lý |
|---|---|
| `GET /users/me` | `UserService`, lấy id từ `sub` |
| `GET /courses`, `GET /courses/{id}` | Học viên chỉ thấy `PUBLISHED`, chủ khóa và admin thấy cả `DRAFT` |
| `GET /enrollments/me` | Danh sách ghi danh và trạng thái |
| `GET /progress/courses/{courseId}` | Số bài đã xong trên tổng số |
| `GET /submissions/me` | Điểm các lần làm bài |

### 11.9 Event: gửi, retry và DLQ

```mermaid
flowchart TD
    A[Transaction: dữ liệu + outbox] --> B[OutboxRelay đọc dòng chưa gửi]
    B --> C{Broker confirm?}
    C -- Không --> B
    C -- Có --> D[Đánh dấu đã gửi]
    C -- Có --> E[Consumer nhận]
    E --> F{eventId đã xử lý?}
    F -- Có --> G[ACK, bỏ qua]
    F -- Chưa --> H[Xử lý + lưu processed_events]
    H -- Thành công --> I[ACK]
    H -- Lỗi --> J{Đã thử 3 lần?}
    J -- Chưa --> H
    J -- Rồi --> K[DLQ, sửa lỗi rồi gửi lại]
```

Exchange phải định tuyến được tới queue: khai báo sẵn queue trong `definitions.json` và bật `mandatory`, nếu message bị trả về thì không đánh dấu đã gửi.

Dữ liệu giữa các service đồng bộ trễ. Ví dụ học viên vừa ghi danh mà cập nhật tiến độ ngay có thể nhận `403`, client thử lại sau vài giây.

### 11.10 CI và CD, rollback

```mermaid
flowchart TD
    A[Feature branch] --> B[Pull Request]
    B --> C[Build, test, quality check]
    C --> D[Build image, Trivy]
    D -- Lỗi --> X[Chặn merge]
    D -- Đạt + review --> E[Merge main]
    E --> F[CI chạy lại]
    F --> G[Push GHCR tag SHA]
    G --> H[deploy.sh]
    H --> I{Health và smoke test}
    I -- Đạt --> J[Ghi nhận tag hiện tại]
    I -- Lỗi --> K[rollback.sh về tag trước]
    K --> L[Kiểm tra lại, báo workflow thất bại]
```

Muốn chặn merge khi CI đỏ, bật branch protection cho `main`.

### 11.11 Metrics, log và xử lý sự cố

```mermaid
flowchart LR
    S[Services] -->|/actuator/prometheus| P[Prometheus]
    P --> G[Grafana]
    P --> AL[Cảnh báo]
    S -->|JSON log| F[Fluent Bit]
    F --> ES[Elasticsearch]
    ES --> K[Kibana]
```

Demo service chết: `docker compose stop course-service` → cảnh báo `up == 0` → thử ghi danh nhận `503` → tìm Correlation ID trên Kibana → `docker compose start course-service` → ghi danh lại thành công.

Cảnh báo hiển thị trong trang Alerts của Prometheus. Muốn gửi ra ngoài thì thêm Alertmanager.

## 12. Danh sách chi tiết từng hàm

Đây là chữ ký hàm cần viết, chưa có phần thân. `userId` và `role` luôn lấy từ JWT, không nhận từ request body.

Mỗi API đi theo cặp: **hàm Controller** nhận request, validate DTO, lấy thông tin từ JWT, gọi **hàm Service** rồi trả response. Cột "Gọi từ" ghi API và hàm Controller. Cột "Ghi chú" mô tả việc hàm Service làm.

### 12.1 User Service: AuthService, UserService

| Hàm | Gọi từ | Ghi chú chức năng |
|---|---|---|
| `register(RegisterRequest): UserResponse` | `POST /auth/register` → `AuthController.register` | Chuẩn hóa email, kiểm tra trùng (409), mã hóa mật khẩu BCrypt, tạo tài khoản STUDENT. |
| `login(email, password): TokenPair` | `POST /auth/login` → `AuthController.login` | Kiểm tra mật khẩu và trạng thái tài khoản (401 nếu sai hoặc bị khóa), cấp access token và refresh token. |
| `rotate(refreshToken): TokenPair` | `POST /auth/refresh` → `AuthController.refresh` | Kiểm tra token còn hạn, chưa thu hồi và tài khoản còn hoạt động. Thu hồi token cũ, cấp cặp mới. |
| `logout(refreshToken): void` | `POST /auth/logout` → `AuthController.logout` | Thu hồi refresh token. Gọi lặp lại không báo lỗi. |
| `getById(userId): UserResponse` | `GET /users/me` → `UserController.me` | Trả hồ sơ và role người đăng nhập để giao diện hiện đúng menu. Không kèm password_hash. |
| `updateProfile(userId, req): UserResponse` | `PATCH /users/me` → `UserController.updateMe` | Sửa họ tên. Không cho sửa role hay trạng thái. |
| `changePassword(userId, oldPw, newPw): void` | `PUT /users/me/password` → `UserController.changePassword` | Kiểm tra mật khẩu cũ, lưu mật khẩu mới, thu hồi mọi refresh token. |
| `list(pageable): Page<UserResponse>` | `GET /users` → `UserController.list` | Chỉ ADMIN. Xem danh sách tài khoản có phân trang. |
| `changeRole(id, role): void` | `PATCH /users/{id}/role` → `UserController.changeRole` | Chỉ ADMIN. Đổi quyền STUDENT, INSTRUCTOR, ADMIN. |
| `setEnabled(id, enabled): void` | `PATCH /users/{id}/status` → `UserController.setStatus` | Chỉ ADMIN. Khóa hoặc mở tài khoản, khóa thì thu hồi refresh token. |
| `lookup(ids): List<UserSummary>` | `POST /users/lookup` → `UserController.lookup` | INSTRUCTOR, ADMIN. Lấy họ tên để hiển thị trong danh sách lớp và bài chấm, không trả email. |
| `getStats(): UserStats` | `GET /users/stats` → `UserController.stats` | Chỉ ADMIN. Số tài khoản theo quyền và trạng thái. |
| `JwtIssuer.issueAccessToken(user): String` | `AuthService` | Ký JWT RS256 chứa sub, role, exp (15 phút). |
| `JwtIssuer.publicJwkSet(): Map` | `GET /.well-known/jwks.json` → `JwksController.keys` | Công bố public key để các service kiểm tra chữ ký. |
| `AdminSeeder.run(args): void` | Lúc khởi động | Tạo tài khoản ADMIN đầu tiên nếu chưa có, mật khẩu lấy từ biến môi trường. |

Đăng xuất hoặc khóa tài khoản không hủy được access token đã cấp; token đó còn hiệu lực tối đa 15 phút.

### 12.2 Course Service: CourseService

| Hàm | Gọi từ | Ghi chú chức năng |
|---|---|---|
| `create(instructorId, req): CourseResponse` | `POST /courses` → `CourseController.create` | Chỉ INSTRUCTOR. Tạo khóa học trạng thái DRAFT. |
| `listPublished(pageable): Page<CourseResponse>` | `GET /courses` → `CourseController.list` | Danh sách khóa đã publish. |
| `listByInstructor(instructorId): List<CourseResponse>` | `GET /courses/mine` → `CourseController.mine` | Giảng viên xem khóa của mình, gồm cả DRAFT. |
| `getOutline(id, user): CourseOutline` | `GET /courses/{id}` → `CourseController.get` | Trả thông tin khóa, chương, tên bài. Không trả nội dung bài. DRAFT chỉ chủ khóa xem được. |
| `update(id, userId, req): CourseResponse` | `PUT /courses/{id}` → `CourseController.update` | Chủ khóa sửa thông tin khóa học. |
| `deleteDraft(id, userId): void` | `DELETE /courses/{id}` → `CourseController.delete` | Xóa khóa chưa publish. Đã publish thì trả 409. |
| `addChapter(courseId, userId, req): ChapterResponse` | `POST /courses/{id}/chapters` → `ChapterController.add` | Thêm chương, kiểm tra quyền sở hữu. |
| `addLesson(chapterId, userId, req, files): LessonResponse` | `POST /chapters/{id}/lessons` (multipart) → `LessonController.add` | Thêm bài học khi khóa còn DRAFT. Bắt buộc ít nhất một file, thiếu trả 422. |
| `updateLesson(id, userId, req): LessonResponse` | `PUT /lessons/{id}` → `LessonController.update` | Sửa tiêu đề, nội dung bài. |
| `deleteLesson(id, userId): void` | `DELETE /lessons/{id}` → `LessonController.delete` | Xóa bài khi khóa còn DRAFT. |
| `getLesson(id, user): LessonResponse` | `GET /lessons/{id}` → `LessonController.get` | Trả nội dung bài và danh sách tài liệu cho chủ khóa, admin hoặc học viên đã ghi danh, người khác nhận 403. |
| `publish(id, userId): void` | `POST /courses/{id}/publish` → `CourseController.publish` | Kiểm tra có bài học và bài nào cũng có tài liệu (422), chuyển PUBLISHED, ghi event `course.published`. Publish lặp không phát thêm event. |
| `listAll(pageable): Page<CourseResponse>` | `GET /courses/all` → `CourseController.all` | Chỉ ADMIN. Xem mọi khóa kể cả DRAFT. |
| `getStats(user): CourseStats` | `GET /courses/stats` → `CourseController.stats` | Số khóa, bài học, dung lượng tài liệu. Giáo viên tính khóa của mình, admin tính toàn hệ thống. |
| `MaterialService.add(lessonId, userId, file): MaterialResponse` | `POST /lessons/{id}/materials` → `MaterialController.add` | Chủ khóa thêm tài liệu. Kiểm tra định dạng, dung lượng. |
| `MaterialService.delete(id, userId): void` | `DELETE /materials/{id}` → `MaterialController.delete` | Xóa tài liệu. Không cho xóa tài liệu cuối cùng của bài (409). |
| `MaterialService.createViewUrl(id, user): SignedUrl` | `GET /materials/{id}/url` → `MaterialController.url` | Kiểm tra quyền xem bài rồi cấp URL có chữ ký HMAC và hạn dùng. |
| `MaterialService.load(id, exp, sig): Resource` | `GET /files/{id}?exp&sig` → `FileController.stream` | Kiểm tra chữ ký và hạn, trả file, hỗ trợ Range để tua video. |
| `FileStorage.store(file): StoredFile` | `MaterialService` | Lưu vào volume với tên UUID, không dùng tên gốc làm đường dẫn. Có thêm `load` và `delete`. |
| `AccessProjection.apply(event): void` | `EnrollmentEventListener.on` (`enrollment.*`) | Cập nhật bản sao danh sách học viên được xem bài, bỏ qua event cũ theo version. |

### 12.3 Enrollment Service: EnrollmentService

| Hàm | Gọi từ | Ghi chú chức năng |
|---|---|---|
| `enroll(studentId, courseId): EnrollmentResponse` | `POST /enrollments` → `EnrollmentController.enroll` | Chỉ STUDENT. Kiểm tra khóa tồn tại và đã publish, tạo hoặc kích hoạt lại ghi danh, ghi event `enrollment.created`. Đã ghi danh thì trả bản ghi cũ. |
| `cancel(id, studentId): void` | `DELETE /enrollments/{id}` → `EnrollmentController.cancel` | Hủy ghi danh của chính mình, ghi event `enrollment.cancelled`. Khóa đã hoàn thành trả 409, đã hủy rồi thì không làm gì. |
| `listByStudent(studentId): List<EnrollmentResponse>` | `GET /enrollments/me` → `EnrollmentController.mine` | Xem các khóa đã ghi danh và trạng thái. |
| `markCompleted(studentId, courseId): void` | `ProgressEventListener.on` (`course.completed`) | Chuyển COMPLETED. Bỏ qua nếu ghi danh đã hủy. |
| `listByCourse(courseId, user): Page<EnrollmentResponse>` | `GET /enrollments/courses/{courseId}` → `EnrollmentController.byCourse` | Giáo viên chủ khóa hoặc admin xem danh sách học viên. |
| `getStats(courseId, user): EnrollmentStats` | `GET /enrollments/courses/{courseId}/stats` → `EnrollmentController.stats` | Số đang học, đã hoàn thành, đã hủy. |
| `saveCourse(courseId, instructorId): void` | `CourseEventListener.on` (`course.published`) | Lưu chủ khóa để kiểm tra quyền xem thống kê. |
| `CourseClient.getCourse(courseId): CourseSummary` | `EnrollmentService.enroll` | Gọi Course Service, chuyển tiếp JWT và Correlation ID, có timeout và retry. Lỗi thì trả 503. |

### 12.4 Progress Service: ProgressService, ProgressProjection

| Hàm | Gọi từ | Ghi chú chức năng |
|---|---|---|
| `completeLesson(studentId, lessonId): ProgressSummary` | `PUT /progress/lessons/{lessonId}/complete` → `ProgressController.complete` | Chỉ STUDENT. Kiểm tra bài và quyền học, ghi hoàn thành một lần. Đủ mọi bài thì ghi event `course.completed`. |
| `getSummary(studentId, courseId): ProgressSummary` | `GET /progress/courses/{courseId}` → `ProgressController.summary` | Trả số bài đã xong, tổng số bài, phần trăm. |
| `getCourseReport(courseId, user): CourseProgressReport` | `GET /progress/courses/{courseId}/report` → `ProgressController.report` | Giáo viên chủ khóa hoặc admin xem tiến độ từng học viên và tỷ lệ trung bình. |
| `saveLessons(courseId, instructorId, lessonIds): void` | `CourseEventListener.on` (`course.published`) | Lưu bản sao danh sách bài và chủ khóa. |
| `applyEnrollment(event): void` | `EnrollmentEventListener.on` (`enrollment.*`) | Bật hoặc tắt quyền học theo ghi danh, bỏ qua event cũ. |

### 12.5 Assessment Service: QuizService, SubmissionService

| Hàm | Gọi từ | Ghi chú chức năng |
|---|---|---|
| `QuizService.create(instructorId, req): QuizResponse` | `POST /quizzes` → `QuizController.create` | Chủ khóa tạo quiz, câu hỏi, lựa chọn. Kiểm tra dữ liệu có đáp án đúng. |
| `QuizService.listByCourse(courseId, user): List<QuizInfo>` | `GET /quizzes?courseId=` → `QuizController.list` | Danh sách quiz của khóa cho người đã ghi danh hoặc chủ khóa. |
| `QuizService.getForTaking(id, user): QuizView` | `GET /quizzes/{id}` → `QuizController.get` | Trả câu hỏi để làm bài, không kèm đáp án đúng. |
| `SubmissionService.submit(quizId, studentId, key, req): SubmissionResult` | `POST /quizzes/{id}/submissions` → `SubmissionController.submit` | Chỉ STUDENT. Kiểm tra ghi danh và Idempotency-Key, chấm trắc nghiệm, lưu bài. Ghi event `assessment.graded`, hoặc `assessment.submitted` nếu còn câu tự luận. |
| `GradingService.grade(quiz, answers): Score` | `SubmissionService.submit` | Chấm câu trắc nghiệm, đánh dấu câu tự luận cần chấm tay. Hàm thuần, dễ viết unit test. |
| `SubmissionService.listByStudent(studentId): List<SubmissionResult>` | `GET /submissions/me` → `SubmissionController.mine` | Xem điểm các lần làm bài của mình. |
| `GradingService.listSubmissions(quizId, status, user): Page<SubmissionResult>` | `GET /quizzes/{id}/submissions` → `GradingController.list` | Giáo viên chủ khóa hoặc admin xem bài nộp, lọc bài chờ chấm. |
| `GradingService.getDetail(id, user): SubmissionDetail` | `GET /submissions/{id}` → `GradingController.detail` | Xem câu trả lời của học viên để chấm. |
| `GradingService.gradeManually(id, user, req): SubmissionResult` | `PUT /submissions/{id}/grade` → `GradingController.grade` | Cho điểm và nhận xét, không vượt `max_score`. Lưu người chấm, phát `assessment.graded`. Cho phép chấm lại. |
| `StatsService.quizStats(quizId, user): QuizStats` | `GET /quizzes/{id}/stats` → `StatsController.quiz` | Số bài nộp, số chờ chấm, điểm trung bình, cao nhất, thấp nhất. |
| `AssessmentProjection.saveCourse(courseId, instructorId): void` | `CourseEventListener.on` (`course.published`) | Lưu chủ khóa để kiểm tra quyền tạo quiz. |
| `AssessmentProjection.applyEnrollment(event): void` | `EnrollmentEventListener.on` (`enrollment.*`) | Cập nhật danh sách học viên được làm bài. |

### 12.6 Notification Service: NotificationService

| Hàm | Gọi từ | Ghi chú chức năng |
|---|---|---|
| `list(userId, pageable): Page<NotificationResponse>` | `GET /notifications/me` → `NotificationController.mine` | Thông báo của người đăng nhập, mới nhất trước. |
| `markRead(id, userId): void` | `PATCH /notifications/{id}/read` → `NotificationController.markRead` | Đánh dấu đã đọc. Không phải chủ thì trả 404. |
| `createFromEvent(event): void` | `LearningEventListener.on` | Tạo thông báo khi ghi danh, hủy, hoàn thành khóa, có bài cần chấm, có điểm. Không tạo trùng. |

### 12.7 Thành phần dùng chung và Gateway

| Hàm | Gọi từ | Ghi chú chức năng |
|---|---|---|
| `CorrelationIdGlobalFilter.filter(exchange, chain)` | Mọi request qua Gateway | Tạo X-Correlation-ID nếu thiếu và chuyển xuống service. |
| `CorrelationIdFilter.doFilterInternal(request, response, chain)` | Mọi request vào service | Đưa Correlation ID vào MDC để ghi log, xóa sau request. |
| `GlobalExceptionHandler.handleValidation(ex)` | Lỗi validate | Trả 400 kèm trường bị sai. |
| `GlobalExceptionHandler.handleNotFound(ex)` | Không tìm thấy | Trả 404. |
| `GlobalExceptionHandler.handleForbidden(ex)` | Sai quyền | Trả 403. |
| `GlobalExceptionHandler.handleConflict(ex)` | Trùng hoặc sai trạng thái | Trả 409. |
| `GlobalExceptionHandler.handleBusinessRule(ex)` | Vi phạm nghiệp vụ | Trả 422. |
| `GlobalExceptionHandler.handleDependencyDown(ex)` | Service khác không phản hồi | Trả 503. |
| `OutboxWriter.append(type, payload)` | Hàm Service có phát event | Lưu event cùng transaction với dữ liệu. |
| `OutboxRelay.publishPending()` | Chạy định kỳ | Gửi event lên RabbitMQ, có confirm mới đánh dấu đã gửi. |
| `ProcessedEventStore.markIfNew(eventId): boolean` | Mọi listener | Ghi eventId, trả false nếu đã xử lý để bỏ qua. |

Bảng chung cho service dùng messaging: `outbox(id, type, payload, correlation_id, created_at, sent_at)` và `processed_events(event_id PK, processed_at)`.

## 13. Phân quyền

| Chức năng | STUDENT | INSTRUCTOR | ADMIN |
|---|:---:|:---:|:---:|
| Ghi danh, hủy ghi danh, khóa của tôi | Có | Không | Không |
| Đánh dấu học xong, xem tiến độ cá nhân | Có | Không | Không |
| Làm quiz, xem điểm của mình | Có | Không | Không |
| Xem bài học và tài liệu | Khóa đã ghi danh | Khóa của mình | Mọi khóa |
| Tạo, sửa, publish khóa, tải tài liệu, tạo quiz | Không | Khóa của mình | Không |
| Xem danh sách lớp, tiến độ cả lớp | Không | Khóa của mình | Mọi khóa |
| Chấm bài | Không | Khóa của mình | Mọi khóa |
| Thống kê khóa học và điểm | Không | Khóa của mình | Toàn hệ thống |
| Quản lý tài khoản | Không | Không | Có |

Menu hiển thị theo role:

| Role | Menu |
|---|---|
| STUDENT | Khám phá khóa học, Khóa của tôi, Bài kiểm tra, Kết quả, Thông báo |
| INSTRUCTOR | Khóa tôi dạy, Tài liệu, Quiz, Chấm bài, Thống kê, Thông báo |
| ADMIN | Người dùng, Tất cả khóa học, Chấm bài, Thống kê hệ thống |

Ẩn menu chỉ để dễ dùng. Backend vẫn phải chặn: gọi API không đúng role trả `403`. Quyền "Khóa của mình" yêu cầu cả role `INSTRUCTOR` và đúng chủ khóa. Dùng `@PreAuthorize` cho role và kiểm tra chủ khóa trong Service. Cần có test cho từng ô "Không".

## 14. Tài liệu bài học

| Loại | Định dạng | Học viên xem |
|---|---|---|
| Slide | `.ppt`, `.pptx` | Tải về (trình duyệt không mở trực tiếp) |
| PDF | `.pdf` | Xem trên trình duyệt |
| Video | `.mp4` (H.264), `.webm` | Phát và tua trên trình duyệt |

```mermaid
sequenceDiagram
    participant I as Giáo viên
    participant C as CourseService
    participant F as Volume
    participant H as Học viên
    I->>C: POST /chapters/{id}/lessons kèm file
    alt Thiếu file, sai định dạng hoặc quá dung lượng
        C-->>I: 422, 415 hoặc 413
    else Hợp lệ
        C->>F: Lưu file tên UUID
        C-->>I: 201
    end
    H->>C: GET /lessons/{id}
    C-->>H: Nội dung và danh sách tài liệu
    H->>C: GET /materials/{id}/url
    C-->>H: URL có chữ ký, có hạn
    H->>C: GET /files/{id}?exp&sig
    C-->>H: File, hỗ trợ Range
```

- Thẻ `<video>` không gửi được header `Authorization`, nên dùng URL có chữ ký. Ai có URL đều xem được đến khi hết hạn.
- Kiểm tra cả đuôi file và nội dung đầu file, không tin `Content-Type` do client gửi.
- Lưu file lỗi hoặc transaction rollback thì xóa file đã ghi.
- Backup volume `materials` cùng với database.
- VPS 40 GB còn chứa image và log, nên demo bằng video ngắn.
- Giới hạn upload phải cho phép ở cả gateway và proxy phía trước (nếu có).
