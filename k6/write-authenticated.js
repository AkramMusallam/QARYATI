import http from 'k6/http';
import exec from 'k6/execution';
import { check, sleep } from 'k6';
import { api, governorates, login, village } from './fixtures.js';

export const options = {
  stages: [
    { duration: '10s', target: 10 },
    { duration: '25s', target: 25 },
    { duration: '10s', target: 0 },
  ],
  thresholds: { checks: ['rate==1'], http_req_failed: ['rate<0.01'] },
};

export function setup() {
  return { headers: login(), prefix: Date.now() };
}

export default function ({ headers, prefix }) {
  const data = village(`write-${prefix}-${exec.scenario.iterationInTest}`, governorates[0]);
  const created = http.post(`${api}/villages`, JSON.stringify(data), { headers });
  if (check(created, {
    'create returns 201 and the new village': (r) => r.status === 201 && Number.isInteger(r.json('id')) && r.json('currentNameAr') === data.currentNameAr,
  })) {
    const id = created.json('id');
    const update = { ...data, elevation: 795 };
    const updated = http.put(`${api}/villages/${id}`, JSON.stringify(update), {
      headers,
      tags: { name: 'PUT /api/v1/villages/:id' },
    });
    check(updated, {
      'update returns 200 with the same ID and new elevation': (r) => r.status === 200 && r.json('id') === id && r.json('elevation') === update.elevation,
    });
  }
  sleep(0.5);
}
