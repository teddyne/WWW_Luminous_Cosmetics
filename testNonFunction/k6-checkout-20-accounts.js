import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const TEST_PASSWORD = __ENV.TEST_PASSWORD || '';

const ordersSuccess = new Counter('orders_success');

export const options = {
  scenarios: {
    checkout20acc: {
      executor: 'per-vu-iterations',
      vus: 20,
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

  // Email rieng cua VU nay: 18 tai khoan khach that co san trong DB
  // (theo thu tu userID 3-20) + 2 tai khoan bo sung test21, test22.
  const EMAILS = [
    'haidang@gmail.com',
    'giahan@gmail.com',
    'minanh.le@gmail.com',
    'quocbao.pham@gmail.com',
    'ngoctram.vo@gmail.com',
    'hoangphuc.dang@gmail.com',
    'thuthao.huynh@gmail.com',
    'thanhson.bui@gmail.com',
    'ngocmai.nguyen@gmail.com',
    'quochuy.tran@gmail.com',
    'phuonglinh.do@gmail.com',
    'vantuan.hoang@gmail.com',
    'kimoanh.phan@gmail.com',
    'giabao.ly@gmail.com',
    'myduyen.truong@gmail.com',
    'vanduc.nguyen@gmail.com',
    'hongnhung.mai@gmail.com',
    'minhquan.cao@gmail.com',
    'test21@luminous.test',
    'test22@luminous.test',
  ];
  const testEmail = EMAILS[__VU - 1];

  // 1. Dang nhap: lay CSRF token o trang login roi POST /login.
  let res = http.get(`${BASE_URL}/login`, { tags: { name: 'login-page' } });
  const loginCsrf = extract(res.body, /name="_csrf" value="([^"]+)"/);
  check(loginCsrf, { 'lay duoc CSRF login': (t) => t !== null });
  res = http.post(`${BASE_URL}/login`, {
    username: testEmail,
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
  check(ids.length >= 20, { 'du san pham khac nhau cho moi VU': (ok) => ok });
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

  // 4. Them vao gio (moi tai khoan co gio hang rieng trong DB).
  res = http.post(`${BASE_URL}/cart/add`, {
    variantId: variantId,
    quantity: '1',
    _csrf: detailCsrf,
  }, { tags: { name: 'cart-add' } });
  check(res, { 'them gio 200': (r) => r.status === 200 });
  sleep(1);

  // 5. Mo trang checkout cua dung mon vua chon, lay CSRF + idempotencyKey +
  //    expectedTotal + dia chi da chon san (radio addressId duoc check).
  //    2 tai khoan bo sung co dia chi mac dinh tu file seed; 18 tai khoan
  //    khach that dung dia chi da luu neu co, khong co thi dung dia chi moi
  //    o buoc 6.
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

  // 6. Dat hang, thanh toan COD. Neu tai khoan chua co dia chi mac dinh thi
  //    dung dia chi moi (du phong khi file seed chua duoc chay).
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
