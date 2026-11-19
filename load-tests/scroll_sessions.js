import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

// 무한 스크롤 세션 시뮬레이션: 사용자가 첫 페이지부터 위에서 아래로 순서대로 내려간다(임의 페이지 이동이 아님).
//   MODE=offset : GET /api/v1/groupbuyings?page=i&size=20      (기존 방식)
//   MODE=cursor : GET /api/v1/groupbuyings/feed?size=20&cursor=<직전 응답의 nextCursor>
//   세션은 도착률(open model)로 시작하고, 한 세션 안의 요청은 순차이다(사이에 짧은 대기).
//   RATES: 초당 세션 수를 쉼표로(예: 5,10,20)   SECONDS: 단계 지속 시간(기본 40)   THINK: 요청 사이 대기 초(기본 0.1)
//   세션 깊이(스크롤한 페이지 수): 70% 3페이지, 25% 20페이지, 5% 100페이지. 평균 약 12.1요청/세션. 상태 분포는 목록 측정과 같다.
// 측정 전 확인(WSL): `systemctl is-active systemd-timesyncd`가 inactive여야 한다(2026-11-19부터 영구 비활성화, docs/troubleshooting/level_1.md Case 13).
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SECRET = __ENV.JWT_SECRET || 'dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm';
const MODE = (__ENV.MODE || 'offset');
const RATES = (__ENV.RATES || '5,10,20').split(',').map(Number);
const SECONDS = Number(__ENV.SECONDS || 40);
const THINK = Number(__ENV.THINK || 0.1);
const RESULT_FILE = __ENV.RESULT_FILE || `load-tests/results/last_scroll_${MODE}.json`;
const BUCKETS = ['p000-004', 'p005-019', 'p020-049', 'p050-099'];   // 가장 깊은 세션이 100페이지(0~99)까지라 그 이상의 구간은 비어 있다

function bucketOf(page) { return page < 5 ? BUCKETS[0] : page < 20 ? BUCKETS[1] : page < 50 ? BUCKETS[2] : BUCKETS[3]; }

const scenarios = {};
const thresholds = {};
RATES.forEach((rate, i) => {
    scenarios[`rate_${rate}`] = {
        executor: 'constant-arrival-rate', rate, timeUnit: '1s', duration: `${SECONDS}s`, startTime: `${i * (SECONDS + 15)}s`,
        preAllocatedVUs: 100, maxVUs: 1500, exec: 'scroll', tags: { sps: String(rate) },
    };
    thresholds[`dropped_iterations{scenario:rate_${rate}}`] = ['count>=0'];
    BUCKETS.forEach((b) => { thresholds[`http_req_duration{sps:${rate},bucket:${b}}`] = ['max>=0']; });
});
export const options = { summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'count'], scenarios, thresholds };

const errors = new Counter('scroll_errors');
function b64url(o) { return encoding.b64encode(JSON.stringify(o), 'rawurl'); }
function token() {
    const now = Math.floor(Date.now() / 1000);
    const head = b64url({ alg: 'HS256', typ: 'JWT' });
    const body = b64url({ sub: '2', role: 'USER', iat: now, exp: now + 7200 });
    return `${head}.${body}.${crypto.hmac('sha256', SECRET, `${head}.${body}`, 'base64rawurl')}`;
}
export function setup() { return { token: token() }; }

const STATUSES = ['', '', '', 'ONGOING', 'ENDED', 'UPCOMING', 'SOLD_OUT'];
function sessionDepth() { const r = Math.random(); return r < 0.70 ? 3 : r < 0.95 ? 20 : 100; }

export function scroll(data) {
    const status = STATUSES[Math.floor(Math.random() * STATUSES.length)];
    const depth = sessionDepth();
    const headers = { Authorization: `Bearer ${data.token}` };
    const statusQuery = status ? `&status=${status}` : '';
    let cursor = null;
    for (let page = 0; page < depth; page++) {
        const url = MODE === 'cursor'
            ? `${BASE_URL}/api/v1/groupbuyings/feed?size=20${statusQuery}${cursor ? `&cursor=${cursor}` : ''}`
            : `${BASE_URL}/api/v1/groupbuyings?page=${page}&size=20${statusQuery}`;
        const res = http.get(url, { headers, tags: { bucket: bucketOf(page) } });
        if (res.status !== 200) { errors.add(1); return; }
        if (MODE === 'cursor') {
            const d = res.json('data');
            if (!d.hasNext) return;          // 목록 끝: 세션 종료(상태에 따라 항목 수가 적을 수 있다)
            cursor = d.nextCursor;
        } else if (res.json('data.last')) {
            return;
        }
        sleep(THINK);
    }
}

export function handleSummary(data) {
    const out = { mode: MODE, seconds: SECONDS, think: THINK, steps: {} };
    const lines = [];
    RATES.forEach((rate) => {
        const step = { buckets: {}, dropped: 0 };
        const d = data.metrics[`dropped_iterations{scenario:rate_${rate}}`];
        step.dropped = d ? d.values.count : 0;
        let total = 0;
        BUCKETS.forEach((b) => {
            const m = data.metrics[`http_req_duration{sps:${rate},bucket:${b}}`];
            const v = m ? m.values : null;
            if (v && v.count > 0) {
                total += v.count;
                step.buckets[b] = { n: v.count, med: Math.round(v.med), p95: Math.round(v['p(95)']), p99: Math.round(v['p(99)']) };
            }
        });
        step.requests = total;
        out.steps[rate] = step;
        const cells = BUCKETS.map((b) => (step.buckets[b] ? `${b}=${step.buckets[b].med}/${step.buckets[b].p95}` : `${b}=-`)).join(' ');
        lines.push(`${rate} sess/s: req=${total} dropped=${step.dropped} med/p95(ms) ${cells}`);
    });
    out.errors = data.metrics.scroll_errors ? data.metrics.scroll_errors.values.count : 0;
    return { stdout: `RESULT ${MODE}\n${lines.join('\n')}\nerrors=${out.errors}\n`, [RESULT_FILE]: JSON.stringify(out, null, 2) };
}
