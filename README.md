# Luminous — Shop mỹ phẩm

Spring Boot 4.1.1 + Java 21 + Thymeleaf + MariaDB + Redis.

## Yêu cầu

- JDK 21, Maven 3.9+
- Docker Desktop (chạy MariaDB + Redis), hoặc cài MariaDB + Redis trực tiếp trên máy
- File `pom.xml` đặt ở thư mục gốc của project (cùng cấp với `src/`)

## Cách 1 — Docker chạy MariaDB + Redis, app chạy bằng Maven (khuyên dùng)

### Bước 1. Chạy database và cache

Đặt file `docker-compose.yml` ở thư mục gốc của project, rồi chạy:

```bash
docker compose up -d
```

Lệnh này chạy 2 container:

| Container          | Ảnh          | Cổng trên máy host | Dùng làm gì |
| `luminous-mariadb` | `mariadb:11` | `127.0.0.1:3307`   | Database, khớp `spring.datasource.url` trong `application.properties` (`localhost:3307/LUMINOUS_DB`) |
| `luminous-redis`   | `redis:7`    | `127.0.0.1:6379`   | Cache sản phẩm (`spring.data.redis.host/port`, mặc định `localhost:6379`) |

Kiểm tra 2 container đã chạy chưa:

```bash
docker ps
docker exec luminous-redis redis-cli ping
```

Lệnh cuối phải trả về `PONG`. Dừng lại bằng `docker compose down` (dữ liệu vẫn giữ trong volume; muốn xóa sạch database thì thêm `-v`).

### Bước 2. Chạy file `luminous_db.sql` 

File SQL nằm ở `src/main/resources/database/luminous_db.sql`. **Không chạy file này trên máy host** (máy host không có MariaDB). Chạy nó **bên trong container `luminous-mariadb`** bằng lệnh sau, gõ tại thư mục gốc của project:

```bash
docker exec -i luminous-mariadb mariadb -uroot -proot123456 < src/main/resources/database/luminous_db.sql
```

Lệnh này đẩy file SQL từ máy host vào container để MariaDB thực thi. File tự tạo database (`DROP DATABASE IF EXISTS` rồi `CREATE DATABASE LUMINOUS_DB`) nên không cần tạo database tay trước. Sau đó chạy các file migration trong `src/main/resources/database/migrations/` theo thứ tự số (nếu có), cùng một cách:

```bash
docker exec -i luminous-mariadb mariadb -uroot -proot123456 < src/main/resources/database/migrations/013_order_edit_history.sql
```

Lưu ý: `ddl-auto=validate` nên app không tự tạo bảng, bắt buộc chạy SQL trước khi chạy app.

### Bước 3. Cấu hình `application.properties`

Mở `src/main/resources/application.properties` và điền đúng thông tin của bạn:

- Tài khoản/mật khẩu MariaDB (`spring.datasource.username`, `spring.datasource.password`) — phải trùng với tài khoản trong `docker-compose.yml` (mặc định `root` / `root123456`). Đổi mật khẩu thì đổi cả hai chỗ.
- Mail gửi OTP (`spring.mail.username`, `spring.mail.password` — dùng App Password của Gmail).
- Khóa Gemini (`app.ai.gemini.api-key`) để dùng trợ lý AI; để trống thì AI dùng chế độ dự phòng.
- Google OAuth (`client-id`, `client-secret`), VNPay, MoMo nếu dùng đăng nhập/thanh toán đó.
- Không commit key và mật khẩu thật vào Git.

### Bước 4. Chạy app

```bash
mvn clean install
mvn spring-boot:run
```

Hoặc build jar rồi chạy: `java -jar target/luminous-0.1.0.jar`. Mở trình duyệt: `http://localhost:8080`.

### Bước 5. Đăng nhập thử (tài khoản demo có sẵn trong `luminous_db.sql`)

| Vai trò     | Email                 | Mật khẩu       |
|-------------|-----------------------|----------------|
| Quản trị    | `admin@luminous.vn`   | `Luminous@123` |
| Khách hàng  | `thanhtruc@gmail.com` | `Luminous@123` |

## Redis dùng để 

Redis chỉ làm cache sản phẩm (cache-aside, TTL 300 giây): lần đầu mở trang sản phẩm thì đọc từ MariaDB rồi ghi vào cache, lần sau đọc từ cache nên nhanh hơn. App tự kết nối `localhost:6379`, không cần cấu hình thêm. Nếu Redis tắt thì app vẫn chạy và đọc từ database (chậm hơn).

## Cách 2 — Không dùng Docker

Cài MariaDB và Redis trực tiếp trên máy. Chạy file SQL bằng MySQL client hoặc MySQL Workbench/DBeaver: kết nối tới MariaDB rồi import `src/main/resources/database/luminous_db.sql` (file tự tạo database, không cần tạo tay). Lưu ý: MariaDB cài trực tiếp thường chạy cổng `3306`, trong khi `application.properties` đang trỏ `3307` — hoặc đổi cổng MariaDB thành `3307`, hoặc sửa `spring.datasource.url` trong `application.properties` thành `3306`. Redis cài trực tiếp chạy mặc định ở `6379`, không cần sửa gì.

## Cách 3 — Chạy cả app trong Docker

Dùng bộ deploy trong `Luminous_deploy_Oracle_0d/` (gồm `Dockerfile`, `docker-compose.yml` chạy chung app + MariaDB + Redis, và `HUONG_DAN_DEPLOY.md`). Cách này đóng gói cả app thành container, phù hợp khi đưa lên máy chủ, không phù hợp khi đang code và sửa trực tiếp trên máy.

## Tài liệu API

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

## Kiểm thử

```bash
mvn test
```

Test dùng H2 (không cần MariaDB). Postman collection đặt trong repository (thư mục gốc).

## Cấu trúc thư mục

```
src/main/java/com/luminous/
  LuminousApplication.java   Lớp chạy chính
  config/                    Cấu hình Security, AI, cache, upload
  controller/                MVC (web) và REST API (/api)
  service/                   Nghiệp vụ: shop, admin, AI, thanh toán, hoàn tiền
  repository/                Truy vấn JPA theo từng nhóm bảng
  model/                     Entity JPA (đúng tên bảng/cột trong luminous_db.sql)
  dto/                       DTO trả cho view và API, không trả trực tiếp entity
  security/                  Đăng nhập, phân quyền, OAuth2
src/main/resources/
  application.properties     Cấu hình app, DB, mail, Redis, AI, thanh toán
  database/                  luminous_db.sql và các file migration
  templates/                 Giao diện Thymeleaf (khách, admin)
  static/                    CSS, JS, ảnh
src/test/                    Unit test và integration test
```

