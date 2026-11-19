import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import { Counter } from 'k6/metrics';

// 목록 API만 일정한 도착률(open model)로 보내면서 도착률을 단계별로 올려 포화 지점을 찾는다.
//   RATES: 쉼표로 구분한 초당 요청 수(예: 20,40,80,120,160)   SECONDS: 단계마다 지속 시간(기본 40)
//   상태 필터·페이지는 혼합 부하(mixed_sustained.js)와 같은 분포(필터 없음 비중 높음, 80%는 앞 5페이지)
// 측정 전 확인(WSL): `systemctl is-active systemd-timesyncd`가 inactive여야 한다(2026-11-19부터 영구 비활성화, docs/troubleshooting/level_1.md Case 13).
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SECRET = __ENV.JWT_SECRET || 'dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm';
const RATES = (__ENV.RATES || '20,40,80,120,160').split(',').map(Number);
const SECONDS = Number(__ENV.SECONDS || 40);
const RESULT_FILE = __ENV.RESULT_FILE || 'load-tests/results/last_list_rate.json';

const scenarios = {};
const thresholds = {};
RATES.forEach((rate, i) => {
    scenarios[`rate_${rate}`] = {
        executor: 'constant-arrival-rate', rate, timeUnit: '1s', duration: `${SECONDS}s`, startTime: `${i * (SECONDS + 5)}s`,
        preAllocatedVUs: 50, maxVUs: 400, exec: 'list', tags: { rps: String(rate) },
    };
    thresholds[`http_req_duration{rps:${rate}}`] = ['max>=0'];
    thresholds[`dropped_iterations{scenario:rate_${rate}}`] = ['count>=0'];
});
export const options = { summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'count'], scenarios, thresholds };

const errors = new Counter('list_errors');
function b64url(o) { return encoding.b64encode(JSON.stringify(o), 'rawurl'); }
function token() {
    const now = Math.floor(Date.now() / 1000);
    const head = b64url({ alg: 'HS256', typ: 'JWT' });
    const body = b64url({ sub: '2', role: 'USER', iat: now, exp: now + 7200 });
    return `${head}.${body}.${crypto.hmac('sha256', SECRET, `${head}.${body}`, 'base64rawurl')}`;
}
export function setup() { return { token: token() }; }
const STATUSES = ['', '', '', 'ONGOING', 'ENDED', 'UPCOMING', 'SOLD_OUT'];
export function list(data) {
    const status = STATUSES[Math.floor(Math.random() * STATUSES.length)];
    const page = Math.random() < 0.8 ? Math.floor(Math.random() * 5) : Math.floor(Math.random() * 200);
    const res = http.get(`${BASE_URL}/api/v1/groupbuyings?page=${page}&size=20${status ? `&status=${status}` : ''}`,
        { headers: { Authorization: `Bearer ${data.token}` } });
    if (res.status !== 200) errors.add(1);
}
export function handleSummary(data) {
    const out = { seconds: SECONDS, steps: {} };
    const lines = [];
    RATES.forEach((rate) => {
        const m = data.metrics[`http_req_duration{rps:${rate}}`];
        const d = data.metrics[`dropped_iterations{scenario:rate_${rate}}`];
        const v = m ? m.values : null;
        const step = v ? { n: v.count, med: Math.round(v.med), p95: Math.round(v['p(95)']), p99: Math.round(v['p(99)']), dropped: d ? d.values.count : 0 } : null;
        out.steps[rate] = step;
        if (step) lines.push(`${rate}/s: n=${step.n} med=${step.med} p95=${step.p95} p99=${step.p99} dropped=${step.dropped}`);
    });
    out.errors = data.metrics.list_errors ? data.metrics.list_errors.values.count : 0;
    return { stdout: `RESULT\n${lines.join('\n')}\nerrors=${out.errors}\n`, [RESULT_FILE]: JSON.stringify(out, null, 2) };
}
