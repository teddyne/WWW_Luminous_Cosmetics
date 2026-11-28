# LUMINOUS — Website bán mỹ phẩm

Đồ án nhóm môn WWW — website bán mỹ phẩm xây bằng Spring Boot + Thymeleaf + MariaDB.

- **Demo:** https://luminous-shop.onrender.com
- **Công nghệ:** Java 21, Spring Boot 4.1.1, Thymeleaf, Spring Data JPA, MariaDB (local) / TiDB Cloud (deploy), Render

## 1. Cấu trúc thư mục

```
src/main/java/com/luminous/
├── controller/            # điều khiển request, trả về tên template
│   ├── admin/             # trang quản trị: Admin*Controller (10 class)
│   ├── auth/              # đăng nhập, đăng ký, captcha
│   ├── home/              # trang chủ
│   ├── menu/              # trang menu
│   ├── product/           # trang sản phẩm của shop
│   ├── shop/              # trang phụ của shop
│   └── skinquiz/          # trắc nghiệm da, chu trình
├── service/               # xử lý nghiệp vụ, gọi repository
│   ├── admin/             # Admin*Service (7 class)
│   ├── auth/              # đăng nhập, captcha
│   ├── product/           # sản phẩm của shop
│   ├── skinquiz/          # trắc nghiệm da, chu trình
│   ├── FileStorageService # lưu file ảnh (dùng chung, để ở package cha)
│   └── ProductImage       # đường dẫn ảnh sản phẩm (dùng chung)
├── repository/            # truy vấn database (JPA)
│   ├── category/          # loại sản phẩm
│   ├── order/             # đơn hàng, chi tiết đơn, thanh toán, tích điểm
│   ├── product/           # sản phẩm, biến thể, ảnh sản phẩm
│   ├── review/            # đánh giá
│   ├── skinquiz/          # kết quả trắc nghiệm, chu trình
│   ├── voucher/           # khuyến mãi và phạm vi áp dụng
│   ├── UserRepository     # tài khoản (dùng chung, để ở package cha)
│   └── RoleRepository     # vai trò (dùng chung, để ở package cha)
├── model/                 # entity JPA + enum
│   ├── Orders, User, Product, Category, Voucher, Payment, ...
│   └── enums/
│       └── CategoryStatus, DiscountType, OrderStatus, SalesChannel,
│           PaymentMethod, PaymentStatus, VoucherScope, VoucherApplicableScope...
├── dto/                   # form nhận dữ liệu và dòng hiển thị
├── config/                # cấu hình web, bảo mật, định dạng
└── security/              # đăng nhập, phân quyền

src/main/resources/
├── templates/
│   ├── admin/             # giao diện trang quản trị
│   ├── homepage/          # giao diện trang chủ (template home.html)
│   └── ...                # giao diện các trang shop khác
├── static/
│   ├── css/               # admin.css, style.css
│   ├── js/                # admin.js
│   └── images/products/   # ảnh sản phẩm, chia theo thư mục tên loại
├── database/
│   ├── migrations/        # 003_admin.sql ... 008_order_walkin.sql
│   └── seed_orders_reviews.sql  # dữ liệu đơn hàng, đánh giá mẫu (chạy 1 lần)
└── bill/                  # hóa đơn đã lưu, dạng bill/<mã đơn>.html
```

## 2. Quy định

### 2.1. Đặt class đúng thư mục

- Class có tên chứa `Admin` thì để trong thư mục `admin/` của tầng đó.
- Class khác để trong thư mục theo tên tính năng (ví dụ `product/`, `skinquiz/`).
- Class dùng chung cho nhiều tính năng thì để ở package cha.
- `dto/`, `model/`, `security/`, `config/` giữ nguyên, không chia thư mục con.
- Khi đổi thư mục của class thì xóa file ở đường dẫn cũ, nếu không sẽ trùng bean.

### 2.2. Enum

- Enum nằm trong `model/`, không tạo thư mục `enums/` riêng.
- Enum lưu xuống database dạng chuỗi (`@Enumerated(EnumType.STRING)`), đổi enum không cần migration.
- Form và tham số request giữ kiểu chuỗi, service chuyển sang enum bằng hàm `from()` và dùng giá trị mặc định khi chuỗi không hợp lệ (không trả lỗi 400).

### 2.3. Database

- Mọi thay đổi cột, bảng đều viết thành file migration mới trong `database/migrations/`, đặt tên số tiếp theo (ví dụ `009_...`), chạy theo thứ tự, mỗi file chỉ chạy một lần.
- Không sửa các migration đã chạy.
- Entity phải khớp database vì `ddl-auto=validate`.

### 2.4. Tiền tệ

- Hiển thị tiền bằng `Vnd.format()`.
- Ô nhập tiền dùng class `money-input` (kiểu text, không đặt min/step).

### 2.5. Bảo mật form

- Mọi form POST đều có token CSRF, viết kèm `th:if="${_csrf != null}"`.

### 2.6. Ảnh sản phẩm

- Lưu vào `static/products/<slug-loại>/<id>/images/` (tên thư mục là dạng slug của tên loại hiện tại).
- Đổi tên loại không dời thư mục cũ, xóa loại không xóa thư mục.
- Ảnh tối đa 5MB, chỉ nhận jpg / jpeg / png / webp / gif.

### 2.7. Đơn hàng

- Trạng thái chỉ chuyển theo luồng: `PENDING → CONFIRMED → SHIPPING → DELIVERED → COMPLETED`.
- Đơn hủy (`CANCELLED`) phải có lý do và có thể mở lại thành `PENDING`.
- Doanh thu chỉ tính đơn `COMPLETED`.
- Đơn hoàn thành cộng 1 điểm cho mỗi 1.000đ, cộng đúng một lần.
- Đơn khách vãng lai lưu `userID = NULL`, không tạo tài khoản, không tích điểm.

### 2.8. Hóa đơn

- Nút **Lưu hóa đơn** ghi file `bill/<mã đơn>.html` vào thư mục gốc project (lưu lại thì ghi đè).
- In hóa đơn dùng hết chiều rộng trang.

### 2.9. Giao file

- Chỉ gửi file đã thay đổi.
- Khi giao lại file trùng tên với project thì giữ nguyên mọi hàm và logic cũ, chỉ thêm mới.
- Không ghi đè bản gốc, chỉ sửa đúng chỗ đã gọi tên.

### 2.10. Code

- Code ngắn gọn, dễ đọc, dễ hiểu.

## 3. Thanh toán

### 3.1. Tài khoản thẻ VNPay sandbox để test thanh toán

| | |
| --- | --- |
| Số thẻ | 9704198526191432198 |
| Tên chủ thẻ | NGUYEN VAN A |
| Ngày phát hành | 07/15 |
| OTP | 123456 |

### 3.2. Khóa và cấu hình

- VNPay sandbox: `vnpay.tmn-code` + `vnpay.hash-secret` trong `application.properties` (đăng ký tại https://pay.vnpaytest.vn/dev-registration).
- MoMo sandbox: 3 khóa (partner code, access key, secret key) + return-url/ipn-url trong `application.properties`.
- VietQR: cấu hình tài khoản nhận tiền trong trang Cài đặt > Thanh toán (ngân hàng + số tài khoản + tên chủ tài khoản).

### 3.3. Cách test từng phương thức

- COD: đặt hàng bình thường, không cần gì thêm.
- VNPay: chọn VNPay khi thanh toán, dùng thẻ test NCB 9704198526191432198, NGUYEN VAN A, 07/15, OTP 123456. Không quét mã QR VNPay sandbox bằng app ngân hàng thật — bấm xác nhận sẽ trừ tiền thật.
- VietQR: chọn chuyển khoản, quét mã bằng app ngân hàng, chuyển đúng số tiền, nội dung là mã đơn; bấm "Tôi đã chuyển khoản"; admin vào chi tiết đơn bấm "Xác nhận đã nhận tiền" sau khi thấy tiền vào tài khoản.
- MoMo: chọn Ví MoMo, trang MoMo hiện mã QR. Thanh toán thẻ trên sandbox hiện bị chặn (nhà phát hành sandbox từ chối cả 3 thẻ test, lỗi 1002) và không tải được app MoMo Test. Để kiểm chứng luồng MoMo phía shop, dùng tool IPN giả lập `MomoIpnGiaLap.java`: `java MomoIpnGiaLap.java <mã đơn> <tổng tiền>` - đơn sẽ chuyển sang "Đã thanh toán".

### 3.4. Lưu ý chung

- Tự hủy đơn chưa trả: VNPay/MoMo 30 phút, VietQR 24 giờ, COD không tự hủy.
- Kho trừ ngay khi tạo đơn; hủy đơn hoàn lại kho, điểm và lượt voucher.
