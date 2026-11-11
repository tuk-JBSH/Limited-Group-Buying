import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import { check } from 'k6';

// 목록 API(GET /api/v1/groupbuyings)의 페이지 깊이별 응답 시간.
// 깊이(page)마다 시나리오 하나를 차례로 실행하고, 깊이를 태그로 붙여 구간별로 따로 집계한다.
//   LIST_STATUS: ONGOING | ENDED | UPCOMING | SOLD_OUT | (빈 값 = 전체)
//   DEPTHS: 쉼표로 구분한 page 값들(예: 0,100,1000,10000)   PAGE_SIZE: 한 페이지 크기(기본 20)
//   VUS: 깊이마다 동시 요청자 수(기본 5)   SECONDS: 깊이마다 반복 시간(기본 15)
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SECRET = __ENV.JWT_SECRET || 'dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm';
const STATUS = __ENV.LIST_STATUS || '';
const SIZE = Number(__ENV.PAGE_SIZE || 20);
const DEPTHS = (__ENV.DEPTHS || '0,100,1000,10000').split(',').map(Number);
const VUS = Number(__ENV.VUS || 5);
const SECONDS = Number(__ENV.SECONDS || 15);
const RESULT_FILE = __ENV.RESULT_FILE || 'load-tests/results/last_list.json';

const scenarios = {};
const thresholds = {};
DEPTHS.forEach((page, i) => {
    scenarios[`page_${page}`] = {
        executor: 'constant-vus', vus: VUS, duration: `${SECONDS}s`, startTime: `${i * (SECONDS + 3)}s`,
        exec: 'list', env: { PAGE: String(page) }, tags: { page: String(page) },
    };
    thresholds[`http_req_duration{page:${page}}`] = ['max>=0'];   // 구간별 하위 지표를 만들기 위한 선언(합격 기준 아님)
});

export const options = {
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'count'],
    scenarios,
    thresholds,
};

function b64url(obj) {
    return encoding.b64encode(JSON.stringify(obj), 'rawurl');
}

function token() {
    const now = Math.floor(Date.now() / 1000);
    const head = b64url({ alg: 'HS256', typ: 'JWT' });
    const body = b64url({ sub: '2', role: 'USER', iat: now, exp: now + 3600 });
    return `${head}.${body}.${crypto.hmac('sha256', SECRET, `${head}.${body}`, 'base64rawurl')}`;
}

export function setup() {
    return { token: token() };
}

export function list(data) {
    const page = __ENV.PAGE;
    const qs = `page=${page}&size=${SIZE}` + (STATUS ? `&status=${STATUS}` : '');
    const res = http.get(`${BASE_URL}/api/v1/groupbuyings?${qs}`, { headers: { Authorization: `Bearer ${data.token}` } });
    check(res, { '200': (r) => r.status === 200 });
}

export function handleSummary(data) {
    const out = { status: STATUS || 'ALL', size: SIZE, vus: VUS, seconds: SECONDS, depths: {} };
    DEPTHS.forEach((page) => {
        const m = data.metrics[`http_req_duration{page:${page}}`];
        if (!m) return;
        const v = m.values;
        out.depths[page] = { n: v.count, med: Math.round(v.med), p95: Math.round(v['p(95)']), max: Math.round(v.max) };
    });
    const lines = DEPTHS.filter((p) => out.depths[p]).map((p) => {
        const d = out.depths[p];
        return `RESULT status=${out.status} page=${p} n=${d.n} med=${d.med}ms p95=${d.p95}ms max=${d.max}ms`;
    }).join('\n') + '\n';
    return { stdout: lines, [RESULT_FILE]: JSON.stringify(out, null, 2) };
}
