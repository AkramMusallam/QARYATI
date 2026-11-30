import http from 'k6/http';
import { check, fail } from 'k6';

export const api = 'http://127.0.0.1:18083/api/v1';
export const governorates = ['القدس', 'رام الله والبيرة', 'نابلس', 'الخليل'];

export function login() {
  if (!__ENV.K6_ADMIN_PASSWORD) {
    fail('Set K6_ADMIN_PASSWORD for the isolated test database');
  }
  const response = http.post(`${api}/auth/login`, JSON.stringify({
    username: 'admin',
    password: __ENV.K6_ADMIN_PASSWORD,
  }), { headers: { 'Content-Type': 'application/json' } });
  const valid = check(response, {
    'login returns an admin JWT': (r) => r.status === 200 && Boolean(r.json('token')) && r.json('role') === 'ADMIN',
  });
  if (!valid) {
    fail(`Benchmark login failed with HTTP ${response.status}`);
  }
  return {
    'Content-Type': 'application/json',
    Authorization: `Bearer ${response.json('token')}`,
  };
}

export function village(suffix, governorate) {
  return {
    currentNameAr: `${governorate} - قرية اختبار ${suffix}`,
    currentNameEn: `Benchmark village ${suffix}`,
    governorate,
    latitude: 31.95,
    longitude: 35.23,
    elevation: 780,
  };
}
