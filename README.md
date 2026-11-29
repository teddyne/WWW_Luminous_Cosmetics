# Kiểm thử phi chức năng Luminous — k6 + VisualVM

Bộ này test hiệu năng và bộ nhớ **không cần Spring Boot Actuator, không sửa code backend**.
Kết quả để sau này đưa lên Grafana (giai đoạn sau) thì chạy k6 kèm `--out json=...`
như các lệnh dưới — file JSON giữ lại làm đầu vào cho Grafana.

## 0. Bộ này gồm gì

| File | Dùng để làm gì |
| --- | --- |
| `k6-load.js` | Load Test: 50 VU, chỉ đọc (trang chủ, /products, chi tiết SP, tìm kiếm). Ngưỡng: p95 < 2s, lỗi < 1%. |
| `k6-stress.js` | Stress Test: leo dần 50 → 100 → 200 VU, chỉ đọc. Không chấm đạt/không đạt theo p95, chỉ ghi p95 ở từng mốc để tìm điểm gãy. Ngưỡng duy nhất: lỗi < 5%. |
| `k6-stress-extended.js` | Stress Test mở rộng: leo dần 50 → 100 → 200 → 300 → 500 → 1000 VU, chỉ đọc. Tìm điểm gãy thật của hệ thống. Ngưỡng duy nhất: lỗi < 5%. |
| `k6-checkout.js` | Test đặt hàng (bản cũ): tối đa 20 VU dùng chung 1 tài khoản `giahan@gmail.com`, mỗi VU 1 sản phẩm khác nhau, thanh toán COD. Ngưỡng: đặt hàng p95 < 3s, cả 20 đơn đều thành công. |
| `k6-checkout-20-accounts.js` | Test đặt hàng (bản mới theo góp ý giảng viên): 20 VU, mỗi VU 1 tài khoản riêng (18 tài khoản khách thật có sẵn trong DB + 2 tài khoản bổ sung `test21@luminous.test`, `test22@luminous.test`), session/giỏ hàng riêng, mỗi VU 1 sản phẩm khác nhau, thanh toán COD. Ngưỡng: đặt hàng p95 < 3s, cả 20 đơn đều thành công. |
| `seed-them-2-tai-khoan.sql` | Tạo 2 tài khoản bổ sung (`test21@luminous.test`, `test22@luminous.test`) + 1 địa chỉ giao hàng mặc định cho mỗi tài khoản (18 tài khoản khách kia đã có sẵn trong DB). Chạy 1 lần trước khi chạy `k6-checkout-20-accounts.js`. Chạy lại không lỗi, không tạo trùng. |
| `kiem-tra-don-hang.sql` | Kiểm tra đơn hàng sau test 20 tài khoản: mỗi tài khoản đúng 1 đơn, chi tiết đúng SP/số lượng/giá, kho không âm, không đơn trùng, tổng tiền khớp. |

**Quy tắc khi chạy test: mỗi lần chỉ chạy 1 test.** Chạy chồng 2 test sẽ
làm sai số liệu (đã gặp: stress + checkout chạy chồng nhau làm bước đặt
hàng chậm tới 30 giây). Trước khi chạy test mới, kiểm tra không còn test
nào đang chạy:

```bash
pgrep -fl k6
```
## 1. Chuẩn bị (làm 1 lần)

**Cài k6** (Mac, dùng Homebrew):

```bash
brew install k6
k6 version
```

**Cài VisualVM** (Mac):

```bash
brew install --cask visualvm
```

Nếu brew báo không có cask thì tải trực tiếp ở https://visualvm.github.io/download.html,
giải nén rồi mở file `visualvm` trong thư mục `bin`.

   ```bash
   mysql -h 127.0.0.1 -P 3307 -u root LUMINOUS_DB < seed-them-2-tai-khoan.sql
   ```

   Kiểm tra đã tạo đủ chưa (phải ra 2):

   ```bash
   mysql -h 127.0.0.1 -P 3307 -u root LUMINOUS_DB -e "SELECT COUNT(*) FROM \`User\` WHERE email IN ('test21@luminous.test','test22@luminous.test');"
   ```

## 2. Load Test — 50 VU

```bash
cd testNonFunction
BASE_URL=http://localhost:8080 k6 run --out web-dashboard --out json=ket-qua-load.json k6-load.js
```

## 3. Stress Test — 50 → 100 → 200 VU

```bash
BASE_URL=http://localhost:8080 k6 run --out web-dashboard --out json=ket-qua-stress.json k6-stress.js
```

## 3.1. Stress Test mở rộng — 50 → 100 → 200 → 300 → 500 → 1000 VU

```bash
BASE_URL=http://localhost:8080 k6 run --out web-dashboard --out json=ket-qua-stress-mo-rong.json k6-stress-extended.js
```

## 4. Test đặt hàng — tối đa 20 VU, mỗi VU 1 đơn

```bash
# Dem so don truoc khi chay
mysql -h 127.0.0.1 -P 3307 -u root LUMINOUS_DB -e "SELECT COUNT(*) FROM Orders;"

TEST_PASSWORD='Luminous@123' BASE_URL=http://localhost:8080 k6 run --out web-dashboard --out json=ket-qua-checkout.json k6-checkout.js
```

## 4.1. Test đặt hàng 20 tài khoản riêng — 20 VU, mỗi VU 1 đơn


```bash
# Chay file seed truoc (chi can chay 1 lan, xem muc 1 buoc 6). Dem so don truoc khi chay:
mysql -h 127.0.0.1 -P 3307 -u root LUMINOUS_DB -e "SELECT COUNT(*) FROM Orders;"

TEST_PASSWORD='Luminous@123' BASE_URL=http://localhost:8080 k6 run --out web-dashboard --out json=ket-qua-checkout-20acc.json k6-checkout-20-accounts.js
```
