import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const TEST_EMAIL = __ENV.TEST_EMAIL || 'giahan@gmail.com';
const TEST_PASSWORD = __ENV.TEST_PASSWORD || '';
const CHECKOUT_VU = Math.min(parseInt(__ENV.CHECKOUT_VU || '20', 10), 20);

const ordersSuccess = new Counter('orders_success');

export const options = {
  scenarios: {
    checkout: {
      executor: 'per-vu-iterations',
      vus: CHECKOUT_VU,
      iterations: 1,
      maxDuration: '10m',
    },
  },
  thresholds: {
    'http_req_duration{name:checkout-submit}': ['p(95)<3000'],
    checks: ['rate==1'],
  },
};

function extract(body, pattern) {
  const m = body.match(pattern);
  return m ? m[1] : null;
}

export default function () {
  if (!TEST_PASSWORD) {
    throw new Error('Thieu TEST_PASSWORD: chay kem TEST_PASSWORD=\'<mat-khau>\' k6 run ...');
  }

  // 1. Dang nhap: lay CSRF token o trang login roi POST /login.
  let res = http.get(`${BASE_URL}/login`, { tags: { name: 'login-page' } });
  const loginCsrf = extract(res.body, /name="_csrf" value="([^"]+)"/);
  check(loginCsrf, { 'lay duoc CSRF login': (t) => t !== null });
  res = http.post(`${BASE_URL}/login`, {
    username: TEST_EMAIL,
    password: TEST_PASSWORD,
    _csrf: loginCsrf,
  }, { tags: { name: 'login-submit' } });
  check(res, { 'dang nhap thanh cong': (r) => !r.url.includes('/login') });
  if (res.url.includes('/login')) {
    return;
  }

  // 2. Chon san pham theo so thu tu VU (moi VU 1 san pham khac nhau).
  // Trang /products 1 trang chi co 12 san pham (PAGE_SIZE = 12) nen phai
  // gom ca 3 trang (toi da 36 id) thi 20 VU moi khong trung nhau.
  const ids = [];
  for (let page = 1; page <= 3; page++) {
    res = http.get(`${BASE_URL}/products?page=${page}`, { tags: { name: 'products' } });
    for (const m of res.body.matchAll(/\/products\/(\d+)/g)) {
      if (!ids.includes(m[1])) {
        ids.push(m[1]);
      }
    }
    if (ids.length >= 20) {
      break;
    }
  }
  check(ids.length >= CHECKOUT_VU, { 'du san pham khac nhau cho moi VU': (ok) => ok });
  if (ids.length === 0) {
    return;
  }
  const productId = ids[(__VU - 1) % ids.length];

  // 3. Mo chi tiet SP, lay CSRF + variantId dau tien (bien the mac dinh).
  res = http.get(`${BASE_URL}/products/${productId}`, { tags: { name: 'product-detail' } });
  const detailCsrf = extract(res.body, /name="_csrf" value="([^"]+)"/);
  const variantId = extract(res.body, /name="variantId"[^>]*value="(\d+)"/);
  check(variantId, { 'lay duoc variantId': (v) => v !== null });
  if (!variantId || !detailCsrf) {
    return;
  }

  // 4. Them vao gio.
  res = http.post(`${BASE_URL}/cart/add`, {
    variantId: variantId,
    quantity: '1',
    _csrf: detailCsrf,
  }, { tags: { name: 'cart-add' } });
  check(res, { 'them gio 200': (r) => r.status === 200 });
  sleep(1);

  // 5. Mo trang checkout cua dung mon vua chon, lay CSRF + idempotencyKey +
  //    expectedTotal + dia chi da chon san (radio addressId duoc check).
  res = http.get(`${BASE_URL}/checkout?selectedVariantIds=${variantId}`, { tags: { name: 'checkout-page' } });
  const checkoutCsrf = extract(res.body, /name="_csrf" value="([^"]+)"/);
  const idempotencyKey = extract(res.body, /name="idempotencyKey" value="([^"]+)"/);
  const expectedTotal = extract(res.body, /name="expectedTotal" value="([^"]+)"/);
  const addressId = extract(res.body, /name="addressId" value="(\d+)"[^>]*checked/);
  check(checkoutCsrf, { 'lay duoc CSRF checkout': (t) => t !== null });
  check(idempotencyKey, { 'lay duoc idempotencyKey': (k) => k !== null });
  check(expectedTotal, { 'lay duoc expectedTotal': (t) => t !== null });
  if (!checkoutCsrf || !idempotencyKey || !expectedTotal) {
    return;
  }

  // 6. Dat hang, thanh toan COD. Neu tai khoan chua luu dia chi thi dung dia
  //    chi moi (nen luu san 1 dia chi truoc de tranh tao nhieu dia chi rac).
  const form = {
    action: 'place',
    selectedVariantIds: variantId,
    paymentMethod: 'COD',
    idempotencyKey: idempotencyKey,
    expectedTotal: expectedTotal,
    _csrf: checkoutCsrf,
  };
  if (addressId) {
    form.addressId = addressId;
  } else {
    form.recipientName = __ENV.TEST_RECIPIENT || 'Khach kiem thu';
    form.phone = __ENV.TEST_PHONE || '0900000000';
    form.province = __ENV.TEST_PROVINCE || 'TP. Ho Chi Minh';
    form.ward = __ENV.TEST_WARD || 'Phuong 1';
    form.detailAddress = __ENV.TEST_ADDRESS || '123 Duong kiem thu';
  }
  res = http.post(`${BASE_URL}/checkout/submit`, form, { tags: { name: 'checkout-submit' } });
  const ok = check(res, { 'dat hang thanh cong': (r) => r.url.includes('/checkout/success') });
  if (ok) {
    ordersSuccess.add(1);
  }
  sleep(1);
}
