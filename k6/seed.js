import http from 'k6/http';
import { check, fail } from 'k6';
import { api, governorates, login, village } from './fixtures.js';

export const options = { vus: 1, iterations: 1, thresholds: { checks: ['rate==1'] } };

export default function () {
  const headers = login();
  const empty = http.get(`${api}/villages?size=1`);
  if (empty.status !== 200 || empty.json('page.totalElements') !== 0) {
    fail('Seed requires an empty database');
  }
  for (let index = 0; index < 100; index += 1) {
    const data = village(`fixture-${index + 1}`, governorates[index % governorates.length]);
    const response = http.post(`${api}/villages`, JSON.stringify(data), { headers });
    if (!check(response, {
      'fixture created with expected ID': (r) => r.status === 201 && r.json('id') === index + 1,
    })) {
      fail(`Fixture ${index + 1} failed with HTTP ${response.status}`);
    }
  }
}
