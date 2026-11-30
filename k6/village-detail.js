import http from 'k6/http';
import { check, sleep } from 'k6';
import { api } from './fixtures.js';

export const options = {
  vus: 20,
  duration: '30s',
  thresholds: { checks: ['rate==1'], http_req_failed: ['rate<0.01'] },
};

export default function () {
  const detail = http.get(`${api}/villages/1`);
  check(detail, {
    'detail returns the expected fixture': (r) => r.status === 200 && r.json('id') === 1 && r.json('currentNameEn') === 'Benchmark village fixture-1',
  });
  sleep(0.05);
}
