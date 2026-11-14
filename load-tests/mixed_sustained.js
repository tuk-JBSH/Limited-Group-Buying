import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

// S8 혼합·지속 부하: 목록·상세·내 주문 조회와 주문→결제/취소 흐름을 일정한 도착률로 계속 보낸다(open model).
// 같은 시간에 서버의 만료 배치가 돌고(run_mixed.sh가 만료 주문을 주기적으로 주입), 가짜 PG가 지연된다.
//   LIST_RPS / DETAIL_RPS / MYORDERS_RPS / ORDER_RPS: 초당 요청(주문 흐름은 초당 시작 수)  DURATION: 초(기본 300)
//   주문 흐름(구매자 1명 = 1회): 주문 생성 → 0.5~2초 뒤 70% 결제 / 15% 취소 / 15% 방치
//   BUYERS: 구매자 수(ORDER_RPS × DURATION 이상이어야 사용자가 겹치지 않는다)
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SECRET = __ENV.JWT_SECRET || 'dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm';
const DURATION = Number(__ENV.DURATION || 300);
const LIST_RPS = Number(__ENV.LIST_RPS || 40);
const DETAIL_RPS = Number(__ENV.DETAIL_RPS || 10);
const MYORDERS_RPS = Number(__ENV.MYORDERS_RPS || 15);
const ORDER_RPS = Number(__ENV.ORDER_RPS || 8);
const BUYERS = Number(__ENV.BUYERS || 3000);
const LIST_ROWS = Number(__ENV.LIST_ROWS || 200000);
const RESULT_FILE = __ENV.RESULT_FILE || 'load-tests/results/last_mixed.json';
const NAMES = ['LIST', 'DETAIL', 'MYORDERS', 'ORDER_CREATE', 'PAY', 'CANCEL'];
const MINUTES = Math.ceil(DURATION / 60);

function arrival(rate, fn, vus) {
    return { executor: 'constant-arrival-rate', rate, timeUnit: '1s', duration: `${DURATION}s`, preAllocatedVUs: vus, maxVUs: vus * 8, exec: fn };
}

const thresholds = {};
NAMES.forEach((n) => {
    thresholds[`http_req_duration{name:${n}}`] = ['max>=0'];   // 하위 지표 생성용 선언(합격 기준 아님)
    for (let m = 0; m < MINUTES; m++) thresholds[`http_req_duration{name:${n},minute:${m}}`] = ['max>=0'];
});

export const options = {
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'count'],
    scenarios: {
        list: arrival(LIST_RPS, 'list', 20),
        detail: arrival(DETAIL_RPS, 'detail', 10),
        myorders: arrival(MYORDERS_RPS, 'myOrders', 10),
        flow: arrival(ORDER_RPS, 'buyerFlow', 30),
    },
    thresholds,
};

const classes = {};
NAMES.forEach((n) => ['2xx', '4xx', '5xx', 'fail'].forEach((c) => { classes[`${n}_${c}`] = new Counter(`st_${n}_${c}`); }));
const flowDone = new Counter('flow_pay_done');
const flowCancel = new Counter('flow_cancel_done');
const flowAbandon = new Counter('flow_abandoned');

function b64url(obj) {
    return encoding.b64encode(JSON.stringify(obj), 'rawurl');
}

function tokenOf(uid) {
    const now = Math.floor(Date.now() / 1000);
    const head = b64url({ alg: 'HS256', typ: 'JWT' });
    const body = b64url({ sub: String(uid), role: 'USER', iat: now, exp: now + 7200 });
    return `${head}.${body}.${crypto.hmac('sha256', SECRET, `${head}.${body}`, 'base64rawurl')}`;
}

function minute() {
    return String(Math.min(MINUTES - 1, Math.floor(exec.instance.currentTestRunDuration / 60000)));
}

function call(name, method, path, uid, body) {
    const res = http.request(method, `${BASE_URL}${path}`, body ? JSON.stringify(body) : null, {
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${tokenOf(uid)}` },
        tags: { name, minute: minute() },
    });
    const s = res.status;
    if (res.timings.duration > 2000) console.warn(`SLOW name=${name} ms=${Math.round(res.timings.duration)} at=${new Date().toISOString()}`);   // 느린 요청의 시각(원인 추적용)
    const cls = s >= 200 && s < 300 ? '2xx' : s >= 400 && s < 500 ? '4xx' : s >= 500 ? '5xx' : 'fail';
    classes[`${name}_${cls}`].add(1);
    return res;
}

const STATUSES = ['', '', '', 'ONGOING', 'ENDED', 'UPCOMING', 'SOLD_OUT'];   // 필터 없음 비중을 높게

export function list() {
    const status = STATUSES[Math.floor(Math.random() * STATUSES.length)];
    const page = Math.random() < 0.8 ? Math.floor(Math.random() * 5) : Math.floor(Math.random() * 200);
    call('LIST', 'GET', `/api/v1/groupbuyings?page=${page}&size=20${status ? `&status=${status}` : ''}`, 2);
}

export function detail() {
    call('DETAIL', 'GET', `/api/v1/groupbuyings/${1 + Math.floor(Math.random() * Math.min(LIST_ROWS, 1000))}`, 2);
}

export function myOrders() {
    call('MYORDERS', 'GET', `/api/v1/orders?page=0&size=20`, 2 + Math.floor(Math.random() * BUYERS));
}

export function buyerFlow() {
    const uid = 2 + (exec.scenario.iterationInTest % BUYERS);
    const created = call('ORDER_CREATE', 'POST', '/api/v1/orders', uid, { gid: 1, qty: 1, deliveryAddress: '서울특별시 강남구' });
    if (created.status !== 201 && created.status !== 200) return;
    const oid = created.json('data.oid');
    sleep(0.5 + Math.random() * 1.5);
    const r = Math.random();
    if (r < 0.7) {
        call('PAY', 'POST', '/api/v1/payments/request', uid, { oid, amount: 99000, pgProvider: 'LOSS_PAYMENTS' });
        flowDone.add(1);
    } else if (r < 0.85) {
        call('CANCEL', 'POST', `/api/v1/orders/${oid}/cancel`, uid);
        flowCancel.add(1);
    } else {
        flowAbandon.add(1);
    }
}

export function handleSummary(data) {
    const val = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
    const dur = (tag) => {
        const m = data.metrics[`http_req_duration{${tag}}`];
        if (!m) return null;
        const v = m.values;
        return { n: v.count, med: Math.round(v.med), p95: Math.round(v['p(95)']), p99: Math.round(v['p(99)']), max: Math.round(v.max) };
    };
    const endpoints = {};
    const lines = [];
    NAMES.forEach((n) => {
        const d = dur(`name:${n}`) || {};
        const st = { '2xx': val(`st_${n}_2xx`), '4xx': val(`st_${n}_4xx`), '5xx': val(`st_${n}_5xx`), fail: val(`st_${n}_fail`) };
        const perMinute = [];
        for (let m = 0; m < MINUTES; m++) perMinute.push(dur(`name:${n},minute:${m}`));
        endpoints[n] = { ...d, status: st, perMinute };
        lines.push(`${n}: n=${d.n} med=${d.med} p95=${d.p95} p99=${d.p99} max=${d.max} | 2xx=${st['2xx']} 4xx=${st['4xx']} 5xx=${st['5xx']} fail=${st.fail}`);
    });
    const out = {
        duration_s: DURATION, rates: { LIST_RPS, DETAIL_RPS, MYORDERS_RPS, ORDER_RPS }, endpoints,
        flow: { paid: val('flow_pay_done'), cancelled: val('flow_cancel_done'), abandoned: val('flow_abandoned') },
        dropped_iterations: val('dropped_iterations'), total_ms: Math.round(data.state.testRunDurationMs),
    };
    return { stdout: `RESULT\n${lines.join('\n')}\nflow paid=${out.flow.paid} cancelled=${out.flow.cancelled} abandoned=${out.flow.abandoned} dropped=${out.dropped_iterations} total=${out.total_ms}ms\n`, [RESULT_FILE]: JSON.stringify(out, null, 2) };
}
