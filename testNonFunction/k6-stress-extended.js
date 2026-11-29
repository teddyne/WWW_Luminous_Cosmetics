import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

export const options = {
  stages: [
    { duration: '2m', target: 50 },
    { duration: '2m', target: 100 },
    { duration: '2m', target: 200 },
    { duration: '2m', target: 300 },
    { duration: '2m', target: 500 },
    { duration: '2m', target: 1000 },
    { duration: '2m', target: 1000 },
    { duration: '2m', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.05'],
  },
};

function pickProductId(body) {
  const ids = [...body.matchAll(/\/products\/(\d+)/g)].map((m) => m[1]);
  if (ids.length === 0) {
    return null;
  }
  return ids[Math.floor(Math.random() * ids.length)];
}

export default function () {
  let res = http.get(`${BASE_URL}/`, { tags: { name: 'home' } });
  check(res, { 'trang chu 200': (r) => r.status === 200 });

  res = http.get(`${BASE_URL}/products`, { tags: { name: 'products' } });
  check(res, { '/products 200': (r) => r.status === 200 });
  const productId = pickProductId(res.body);

  if (productId) {
    res = http.get(`${BASE_URL}/products/${productId}`, { tags: { name: 'product-detail' } });
    check(res, { 'chi tiet SP 200': (r) => r.status === 200 });
  }

  res = http.get(`${BASE_URL}/products?q=son`, { tags: { name: 'search' } });
  check(res, { 'tim kiem 200': (r) => r.status === 200 });

  sleep(1);
}
