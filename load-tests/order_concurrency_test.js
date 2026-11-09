import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import { Counter } from 'k6/metrics';

// S8 부하 측정: 한정 재고 공동구매에 서로 다른 사용자 VUS명이 동시에 주문 1건씩 보낸다(주문 폭주).
// 사용자 토큰은 JWT_SECRET으로 k6 안에서 직접 서명한다(HS256, 앱의 JwtTokenProvider와 같은 형식: sub=uid, role).
// 사용자(uid)는 DB에 미리 있어야 한다: load-tests/seed.sql 참고.
//
// 실행 예(프로젝트 루트, k6 실행 파일 설치 필요):
//   BASE_URL=http://localhost:8080 VUS=1000 GID=1 FIRST_BUYER_UID=2 RESULT_FILE=load-tests/results/last.json \
//     k6 run load-tests/order_concurrency_test.js
// (WSL 등에서 k6를 도커 컨테이너로 돌리면 host.docker.internal이 앱에 닿지 않을 수 있어 실행 파일을 직접 쓴다.)
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SECRET = __ENV.JWT_SECRET || 'dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm';
const GID = Number(__ENV.GID || 1);
const FIRST_BUYER_UID = Number(__ENV.FIRST_BUYER_UID || 2);
const VUS = Number(__ENV.VUS || 1000);
const RESULT_FILE = __ENV.RESULT_FILE || 'load-tests/results/last.json';

export const options = {
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
    scenarios: {
        order_race: {
            executor: 'per-vu-iterations',   // VU마다 정확히 한 번, 전원이 거의 동시에 출발
            vus: VUS,
            iterations: 1,
            maxDuration: '120s',
        },
    },
};

const created = new Counter('orders_201_created');
const existing = new Counter('orders_200_existing');
const outOfStock = new Counter('orders_409_out_of_stock');
const serverError = new Counter('orders_5xx');
const otherClientError = new Counter('orders_other_4xx');

function b64url(obj) {
    return encoding.b64encode(JSON.stringify(obj), 'rawurl');
}

function tokenOf(uid) {
    const now = Math.floor(Date.now() / 1000);
    const head = b64url({ alg: 'HS256', typ: 'JWT' });
    const body = b64url({ sub: String(uid), role: 'USER', iat: now, exp: now + 3600 });
    const signature = crypto.hmac('sha256', SECRET, `${head}.${body}`, 'base64rawurl');
    return `${head}.${body}.${signature}`;
}

export default function () {
    const uid = FIRST_BUYER_UID + __VU - 1;
    const res = http.post(`${BASE_URL}/api/v1/orders`,
        JSON.stringify({ gid: GID, qty: 1, deliveryAddress: '서울특별시 강남구 테헤란로 123' }),
        { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${tokenOf(uid)}` } });

    if (res.status === 201) {
        created.add(1);
    } else if (res.status === 200) {
        existing.add(1);
    } else if (res.status === 409) {
        outOfStock.add(1);
    } else if (res.status >= 500) {
        serverError.add(1);
    } else {
        otherClientError.add(1);
    }
}

export function handleSummary(data) {
    const count = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
    const duration = data.metrics.http_req_duration.values;
    const out = {
        vus: VUS,
        created_201: count('orders_201_created'),
        existing_200: count('orders_200_existing'),
        out_of_stock_409: count('orders_409_out_of_stock'),
        server_error_5xx: count('orders_5xx'),
        other_4xx: count('orders_other_4xx'),
        http_req_duration_ms: {
            avg: Math.round(duration.avg), med: Math.round(duration.med), p90: Math.round(duration['p(90)']),
            p95: Math.round(duration['p(95)']), p99: Math.round(duration['p(99)']), max: Math.round(duration.max),
        },
        total_ms: Math.round(data.state.testRunDurationMs),
    };
    const line = `RESULT vus=${out.vus} 201=${out.created_201} 409=${out.out_of_stock_409} 5xx=${out.server_error_5xx} other4xx=${out.other_4xx} `
        + `avg=${out.http_req_duration_ms.avg}ms p95=${out.http_req_duration_ms.p95}ms p99=${out.http_req_duration_ms.p99}ms `
        + `max=${out.http_req_duration_ms.max}ms total=${out.total_ms}ms\n`;
    return { stdout: line, [RESULT_FILE]: JSON.stringify(out, null, 2) };
}
