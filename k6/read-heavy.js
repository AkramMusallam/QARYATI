import http from 'k6/http';
import { check, sleep } from 'k6';
import { api, governorates } from './fixtures.js';

export const options = {
  stages: [
    { duration: '15s', target: 20 },
    { duration: '30s', target: 50 },
    { duration: '15s', target: 0 },
  ],
  thresholds: { checks: ['rate==1'], http_req_failed: ['rate<0.01'] },
};

const keyword = governorates[0];

export default function () {
  const list = http.get(`${api}/villages?page=0&size=10&sort=currentNameAr,asc`);
  check(list, {
    'list returns 10 of the 100 villages': (r) => r.status === 200 && r.json('content').length === 10 && r.json('page.totalElements') === 100,
  });

  const search = http.get(`${api}/villages?search=${encodeURIComponent(keyword)}&page=0&size=5`);
  check(search, {
    'Arabic search returns matching villages': (r) => r.status === 200 && r.json('page.totalElements') === 25
      && r.json('content').length === 5 && r.json('content').every((item) => item.currentNameAr.includes(keyword)),
  });

  const stats = http.get(`${api}/villages/stats/governorates`);
  check(stats, {
    'statistics contain 25 villages per governorate': (r) => r.status === 200 && r.json().length === 4
      && governorates.every((name) => r.json().some((item) => item.governorate === name && item.villagesCount === 25)),
  });
  sleep(0.3);
}
