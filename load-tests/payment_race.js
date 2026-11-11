import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

// S8 부하 측정: 결제 폭주 + 같은 시간대의 일반 조회.
// 서버의 가짜 PG가 응답을 늦게 주면(PAYMENT_FAKE_LATENCY_MS), 결제 요청이 DB 커넥션을 PG 응답까지 쥐는 구조에서는
// 커넥션 풀이 말라 결제와 무관한 조회 API까지 느려지거나 실패한다. 그 정도를 잰다.
//   - payments: PAY_VUS명이 각자 자기 주문(oid = n, uid = n + 1)을 결제 (seed.sql의 SEED_ORDERS = PAY_VUS 필요)
//   - reads: READ_VUS명이 READ_SECONDS초 동안 계속 내 주문 목록을 조회(DB 커넥션 1개가 필요한 평범한 요청)
//
// 실행 예: SEED_ORDERS=200 PAYMENT_FAKE_LATENCY_MS=1000 K6_SCRIPT=payment_race.js \
//          PAY_VUS=200 READ_VUS=50 load-tests/run_race.sh <jar> <라벨> 1000 250 5
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SECRET = __ENV.JWT_SECRET || 'dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm';
const PAY_VUS = Number(__ENV.PAY_VUS || 200);
const READ_VUS = Number(__ENV.READ_VUS || 50);
const READ_SECONDS = Number(__ENV.READ_SECONDS || 25);
const STORM_WINDOW_SEC = Number(__ENV.STORM_WINDOW_SEC || 10);   // 결제가 몰린 구간(테스트 시작 후 이 시간 동안)에 보낸 조회만 따로 잰다
const FIRST_PAYER_UID = 2;
const FIRST_READER_UID = FIRST_PAYER_UID + PAY_VUS;
const RESULT_FILE = __ENV.RESULT_FILE || 'load-tests/results/last_payment.json';

export const options = {
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'count'],
    scenarios: {
        payments: { executor: 'per-vu-iterations', vus: PAY_VUS, iterations: 1, maxDuration: '180s', exec: 'pay' },
        reads: { executor: 'constant-vus', vus: READ_VUS, duration: `${READ_SECONDS}s`, exec: 'read' },
    },
    thresholds: {   // 시나리오별 하위 지표를 만들기 위한 항목이다(실패 기준이 아님)
        'http_req_duration{scenario:payments}': ['max>=0'],
        'http_req_duration{scenario:reads}': ['max>=0'],
        'http_req_duration{scenario:reads,window:storm}': ['max>=0'],
    },
};

const pay201 = new Counter('pay_201_created');
const pay200 = new Counter('pay_200_existing');
const pay409 = new Counter('pay_409');
const pay502 = new Counter('pay_502_pg_failure');
const pay5xx = new Counter('pay_5xx');
const payOther = new Counter('pay_other');
const read200 = new Counter('read_200');
const readError = new Counter('read_error');

function b64url(obj) {
    return encoding.b64encode(JSON.stringify(obj), 'rawurl');
}

function tokenOf(uid) {
    const now = Math.floor(Date.now() / 1000);
    const head = b64url({ alg: 'HS256', typ: 'JWT' });
    const body = b64url({ sub: String(uid), role: 'USER', iat: now, exp: now + 3600 });
    return `${head}.${body}.${crypto.hmac('sha256', SECRET, `${head}.${body}`, 'base64rawurl')}`;
}

export function pay() {
    const index = exec.scenario.iterationInTest;   // 0..PAY_VUS-1, 결제자마다 유일
    const res = http.post(`${BASE_URL}/api/v1/payments/request`,
        JSON.stringify({ oid: index + 1, amount: 99000, pgProvider: 'LOSS_PAYMENTS' }),
        { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${tokenOf(FIRST_PAYER_UID + index)}` } });
    if (res.status === 201) pay201.add(1);
    else if (res.status === 200) pay200.add(1);
    else if (res.status === 409) pay409.add(1);
    else if (res.status === 502) pay502.add(1);
    else if (res.status >= 500 || res.status === 0) pay5xx.add(1);
    else payOther.add(1);
}

export function read() {
    const uid = FIRST_READER_UID + (exec.vu.idInTest % READ_VUS);
    const window = exec.instance.currentTestRunDuration < STORM_WINDOW_SEC * 1000 ? 'storm' : 'after';
    const res = http.get(`${BASE_URL}/api/v1/orders?page=0&size=1`,
        { headers: { Authorization: `Bearer ${tokenOf(uid)}` }, tags: { window } });
    if (res.status === 200) read200.add(1);
    else readError.add(1);
}

export function handleSummary(data) {
    const count = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
    const dur = (tag) => {
        const m = data.metrics[`http_req_duration{${tag}}`];
        if (!m) return null;
        const v = m.values;
        return { n: v.count, med: Math.round(v.med), p95: Math.round(v['p(95)']), p99: Math.round(v['p(99)']), max: Math.round(v.max) };
    };
    const out = {
        pay_vus: PAY_VUS, read_vus: READ_VUS,
        pay_201: count('pay_201_created'), pay_200: count('pay_200_existing'), pay_409: count('pay_409'),
        pay_502: count('pay_502_pg_failure'), pay_5xx: count('pay_5xx'), pay_other: count('pay_other'),
        read_200: count('read_200'), read_error: count('read_error'),
        payments_ms: dur('scenario:payments'), reads_ms: dur('scenario:reads'), reads_storm_ms: dur('scenario:reads,window:storm'),
        total_ms: Math.round(data.state.testRunDurationMs),
    };
    const p = out.payments_ms || {};
    const r = out.reads_ms || {};
    const st = out.reads_storm_ms || {};
    const line = `RESULT pay201=${out.pay_201} pay200=${out.pay_200} pay409=${out.pay_409} pay5xx=${out.pay_5xx} `
        + `payMed=${p.med}ms payP95=${p.p95}ms payMax=${p.max}ms | read200=${out.read_200} readErr=${out.read_error} `
        + `readMax=${r.max}ms | 폭주구간(${STORM_WINDOW_SEC}s) 조회 n=${st.n} med=${st.med}ms p95=${st.p95}ms max=${st.max}ms total=${out.total_ms}ms\n`;
    return { stdout: line, [RESULT_FILE]: JSON.stringify(out, null, 2) };
}
