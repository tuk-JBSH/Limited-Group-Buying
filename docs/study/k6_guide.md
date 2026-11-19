# k6 부하 테스트 사용법 (이 프로젝트의 스크립트로 배우기)

> 이 프로젝트의 `load-tests/` 스크립트(`order_concurrency_test.js`, `payment_race.js`)를 예로 설명한다.
> 개념은 k6 공식 문서와 같은 용어를 쓴다. 버전은 이 프로젝트에서 쓴 k6 v2.3.0 기준으로 확인했다.

## 1. k6가 뭔가
- **부하 테스트 도구.** 가상 사용자(VU, Virtual User)가 스크립트대로 HTTP 요청을 보내고, 응답 시간과 오류를 집계한다.
- 스크립트는 **JavaScript**로 쓰고, 실행기는 Go로 만들어진 단일 실행 파일이다(Node.js가 아님. `npm` 패키지를 그대로 못 쓴다).
- 이 프로젝트에서 부하 테스트로 하는 일: **"재고 100에 1,000명이 동시에 주문하면?"**, **"결제 200건이 몰리면 일반 조회까지 느려지나?"** 같은 질문에 숫자로 답하기.

## 2. 실행 방법

### 설치
- 실행 파일 하나면 된다. 공식 문서(`grafana.com/docs/k6`)의 설치 방법(패키지 관리자, 바이너리 다운로드, 도커)을 따른다.
- 이 프로젝트에서는 `grafana/k6` 도커 이미지에서 실행 파일만 꺼내서 WSL에서 직접 썼다.
  ```bash
  docker create --name k6tmp grafana/k6:latest
  docker cp k6tmp:/usr/bin/k6 ./k6 && docker rm k6tmp
  ./k6 version
  ```

### 도커로 실행하지 않은 이유 (겪은 문제)
- k6를 **컨테이너**로 돌리면 `localhost`가 컨테이너 자신이다. 앱이 WSL에서 돌고 있으면 `host.docker.internal`로 접속해도 **연결이 거부**됐다(`Connection refused`). 요청이 0ms에 전부 실패해서 알아챘다.
- 해결: k6 **실행 파일을 호스트(WSL)에서 직접** 실행했다.

### 기본 명령
```bash
k6 run script.js                          # 스크립트의 options대로 실행
k6 run --vus 10 --duration 30s script.js  # 옵션을 명령줄로 덮어쓰기
k6 run -e BASE_URL=http://localhost:8080 script.js   # 환경 변수 전달(스크립트에서 __ENV.BASE_URL)
k6 run --quiet script.js                  # 진행 표시줄을 숨김
k6 run --out json=result.json script.js   # 모든 지표를 파일로
```
프로젝트 루트에서 실행기를 쓰면 앱 기동, DB 시드, 반복 측정을 한꺼번에 한다:
```bash
SEED_ORDERS=200 PAYMENT_FAKE_LATENCY_MS=1000 K6_SCRIPT=payment_race.js \
PAY_VUS=200 READ_VUS=50 load-tests/run_race.sh <jar> <라벨> 1000 250 5
```

## 3. 스크립트의 뼈대

```js
import http from 'k6/http';          // HTTP 요청
import { check } from 'k6';          // 응답 검증
import { Counter } from 'k6/metrics';// 사용자 정의 지표

export const options = { ... };       // ① 부하 모양과 합격 기준

export function setup() { ... }       // ② 테스트 시작 전 한 번(선택)

export default function () { ... }    // ③ VU가 반복해서 실행하는 본문

export function teardown(data) { ... }// ④ 끝난 뒤 한 번(선택)

export function handleSummary(data) { ... } // ⑤ 결과 출력 가공(선택)
```

### 실행 순서(라이프사이클)
1. **init**: 파일 최상위 코드. VU마다 한 번 실행된다(여기서 요청을 보내지 않는다).
2. **setup**: 전체에서 한 번.
3. **default 함수**(또는 `exec`로 지정한 함수): VU가 **반복**해서 실행. 한 번 실행 = **iteration(반복)**.
4. **teardown**: 전체에서 한 번.
5. **handleSummary**: 결과를 받아서 원하는 모양으로 내보냄.

## 4. 핵심 개념

| 용어 | 뜻 |
|---|---|
| **VU** | 가상 사용자. 스크립트를 따로 실행하는 실행 단위(이 프로젝트에서는 "서로 다른 사용자 1,000명" = VU 1,000개) |
| **iteration** | VU가 default 함수를 한 번 실행하는 것 |
| **scenario** | 부하의 모양 하나(누가, 몇 명이, 얼마나 오래, 어떤 함수를). 여러 개를 동시에 돌릴 수 있다 |
| **executor** | 시나리오가 VU와 반복을 어떻게 배분할지 정하는 방식 |
| **threshold** | 합격 기준(예: p95가 500ms 미만). 어기면 테스트가 실패(종료 코드 비정상) |
| **check** | 응답이 기대와 맞는지 검사. 실패해도 테스트는 계속된다 |
| **metric** | 측정값(`http_req_duration` 등) |

### executor 비교 (이 프로젝트에서 쓴 것 표시)
| executor | 하는 일 | 쓰는 때 |
|---|---|---|
| `shared-iterations` | 전체 반복 횟수를 VU들이 나눠 처리 | 총 N건을 최대한 빨리 |
| **`per-vu-iterations`** (사용) | VU마다 정해진 횟수 | **VU마다 서로 다른 사용자가 한 번씩**(동시 출발) |
| **`constant-vus`** (사용) | VU 수를 고정하고 시간 동안 반복 | 일정한 동시 접속자 수 유지 |
| `ramping-vus` | 단계별로 VU 수를 늘리고 줄임 | 점진적 부하 증가 |
| `constant-arrival-rate` | 초당 N번씩 반복을 **시작** | 초당 요청 수(RPS)를 고정 |
| `ramping-arrival-rate` | 시작 속도를 단계별로 변경 | 요청 속도를 점진적으로 올림 |

우리 `order_concurrency_test.js`는 `per-vu-iterations`(`vus: 1000, iterations: 1`)로 **1,000명이 거의 동시에 한 번씩 주문**하게 했다(주문 폭주 상황).

### 닫힌 모델과 열린 모델 (꼭 알아둘 것)
- **닫힌 모델**(`*-vus`, `*-iterations`): 응답을 받아야 다음 요청을 보낸다. **서버가 느려지면 요청도 느리게 들어가서** 서버가 받는 부하가 줄어든다.
- **열린 모델**(`*-arrival-rate`): 서버 응답과 상관없이 정해진 속도로 요청을 시작한다. 실제 사용자 도착과 더 비슷하다.
- 닫힌 모델은 서버가 느려졌을 때 지연이 **과소평가**되는 경향이 있다(coordinated omission이라고 부름). 지속 처리량(RPS)을 재려면 열린 모델이 낫다. 우리 측정은 "한꺼번에 몰린 버스트 한 번"이라 닫힌 모델이 의도에 맞았다.

## 5. 요청을 보내고 검사하기

```js
const res = http.post(`${BASE_URL}/api/v1/orders`,
    JSON.stringify({ gid: 1, qty: 1, deliveryAddress: '서울' }),
    { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` } });

check(res, { '201 또는 409': (r) => r.status === 201 || r.status === 409 });
```

- `res.status`, `res.body`, `res.timings`(단계별 시간)를 쓸 수 있다.
- **check는 합격 기준이 아니다.** 통과율만 `checks` 지표에 쌓인다. 합격 기준은 threshold로 둔다.
- 우리 스크립트는 상태 코드별로 **Counter**를 올려서 "201 몇 건, 409 몇 건, 5xx 몇 건"을 직접 셌다(정합성 확인용).

### 인증 토큰을 k6 안에서 만들기
- 사용자 1,000명을 로그인시키면 비밀번호 해시(bcrypt) 때문에 느리다. 그래서 `k6/crypto`로 **HS256 JWT를 직접 서명**했다(`header.payload`를 `JWT_SECRET`으로 HMAC).
- 앱이 쓰는 토큰 형식(`sub`=uid, `role`, `iat`, `exp`)과 같게 만들어야 한다. 사용자(uid)는 DB에 미리 있어야 한다(`load-tests/seed.sql`).

## 6. 지표 읽는 법

### 내장 지표 (자주 보는 것)
| 지표 | 뜻 |
|---|---|
| `http_reqs` | 보낸 요청 수 |
| `http_req_duration` | **요청에서 응답 완료까지 시간** = 보내기 + 서버 대기 + 받기 (연결 수립 시간은 제외) |
| `http_req_waiting` | 서버가 응답을 만들 때까지 기다린 시간(TTFB, 서버 처리 시간에 가장 가까움) |
| `http_req_failed` | 실패한 요청의 비율(기본: 상태 코드가 200~399 밖이면 실패) |
| `iterations` | 완료한 반복 수 |
| `vus` | 현재 VU 수 |

### 사용자 정의 지표 종류
`Counter`(누적 횟수), `Gauge`(마지막 값), `Rate`(비율), `Trend`(값의 분포: 최솟값, 중앙값, 백분위 등).

### 평균을 믿지 마라 — 백분위(percentile)
- **평균(avg)**: 몇몇 느린 요청이 끌어올려서 대표성이 약하다.
- **중앙값(med, p50)**: 절반은 이보다 빠르다.
- **p95**: 95%의 요청이 이 시간 안에 끝났다. **느린 쪽 5%의 경험**을 보여 준다.
- **p99, max**: 더 극단. 우리 결제 폭주 실험에서 일반 조회의 **중앙값은 멀쩡해 보이는데 최댓값만 20초**였던 적이 있다. 결제가 끝난 뒤의 빠른 요청이 중앙값을 지배했기 때문이다.
- 기본 요약에는 p99가 없다. 넣으려면:
  ```js
  export const options = { summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'count'] };
  ```

### 태그와 하위 지표(sub-metric) — 구간별로 따로 재기
- 요청에 `tags: { window: 'storm' }`를 붙이면 지표를 태그별로 나눌 수 있다.
- **하위 지표가 요약에 나오게 하려면 threshold를 선언**해야 한다(합격 기준이 목적이 아니라 하위 지표를 만들기 위한 선언).
  ```js
  thresholds: { 'http_req_duration{scenario:reads,window:storm}': ['max>=0'] }
  ```
- 우리는 이걸로 "결제가 몰린 처음 10초 동안 보낸 조회만" 따로 쟀다(`payment_race.js`).

### 합격 기준(threshold) 쓰는 법
```js
thresholds: {
  http_req_duration: ['p(95)<500'],   // p95가 500ms 미만이어야 통과
  http_req_failed: ['rate<0.01'],     // 실패율 1% 미만
}
```
어기면 종료 코드가 0이 아니다(CI에서 부하 테스트를 합격/불합격으로 쓸 수 있다).

## 7. 환경 변수와 실행 시 값 전달
```js
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const VUS = Number(__ENV.VUS || 1000);
```
- `k6 run -e VUS=500 script.js` 또는 셸의 환경 변수가 `__ENV`로 들어온다(**문자열**이라 `Number()`로 바꾼다).
- 시나리오 안에서 현재 VU와 반복 번호가 필요하면 `k6/execution` 모듈을 쓴다.
  ```js
  import exec from 'k6/execution';
  exec.scenario.iterationInTest;     // 시나리오 안에서 유일한 반복 번호(0부터)
  exec.vu.idInTest;                  // 테스트 전체에서 유일한 VU 번호
  exec.instance.currentTestRunDuration; // 테스트 시작 후 경과 시간(ms)
  ```
  우리는 결제자마다 `iterationInTest`로 자기 주문(`oid = index + 1`)을 골랐다.

## 8. 결과 내보내기: handleSummary
테스트가 끝나면 `handleSummary(data)`가 호출된다. `data.metrics`에서 원하는 값을 꺼내 **파일과 화면 출력**을 정한다.
```js
export function handleSummary(data) {
  const d = data.metrics.http_req_duration.values;
  const out = { p95: Math.round(d['p(95)']), max: Math.round(d.max) };
  return { stdout: `RESULT p95=${out.p95}ms\n`, 'result.json': JSON.stringify(out) };
}
```
- 우리 실행기(`run_race.sh`)는 이 `RESULT ...` 줄을 `grep`으로 모아 한 줄씩 보여 주고, JSON 파일은 `load-tests/results/`에 남긴다(깃에는 올리지 않음).

## 9. 이 프로젝트의 부하 테스트 구성

| 파일 | 역할 |
|---|---|
| `load-tests/order_concurrency_test.js` | 재고 100에 1,000명이 동시에 주문 1건씩(주문 폭주). 201/409/5xx를 센다 |
| `load-tests/payment_race.js` | 결제 200명 동시 + 일반 조회 50명을 **두 시나리오로 동시에**. 결제가 몰린 구간의 조회만 따로 측정 |
| `load-tests/seed.sql` | 측정 전용 DB에 판매자·상품·공동구매·사용자·(결제 전) 주문을 채움 |
| `load-tests/run_race.sh` | DB 초기화 → 앱(jar) 기동 → 시드 → k6 반복 실행 → DB 상태 확인 → 앱 종료 |

## 10. 부하 테스트에서 겪는 함정 (이 프로젝트에서 실제로 겪은 것)
1. **컨테이너 네트워크:** k6를 컨테이너로 돌리면 호스트의 앱에 못 닿을 수 있다(위 2절). 요청이 0ms에 전부 실패하면 먼저 연결을 의심한다.
2. **워밍업:** 첫 실행은 JVM이 덜 데워져서 느리다. **첫 회는 버리고** 이후 여러 번 재서 중앙값을 본다.
3. **부하 생성기와 서버가 같은 머신:** CPU와 메모리를 나눠 쓴다. 절대값은 환경에 따라 달라진다. **같은 머신, 같은 시각에 전후를 비교**하고, 순서 효과를 줄이려고 교차(A→B→B→A)로 잰다.
4. **평균 대신 중앙값과 백분위**를 쓴다. 특히 일부 요청만 막히는 문제는 최댓값과 p95에서 드러난다.
5. **상태 초기화:** 매 실행 전에 DB를 같은 상태로 만든다(재현성). 안 그러면 두 번째 실행이 첫 실행의 결과를 보고 다르게 동작한다.
6. **설정이 덮어쓴다:** 테스트용 설정 파일이 따로 있으면 운영 설정이 적용되지 않는다. 측정할 때 **어떤 설정으로 앱이 떴는지** 확인한다(OSIV 사례, `docs/study/osiv.md`).
7. **VU 수 ≠ 초당 요청 수:** 같은 VU 수라도 응답이 빠르면 요청이 많이 나간다. RPS를 맞추려면 도착률 executor를 쓴다.
8. **변수를 하나씩 바꾼다.** 구조(분리)와 설정(OSIV)을 동시에 바꾸면 무엇이 효과였는지 모른다. 우리는 구조만, 설정만, 둘 다를 따로 측정했다.
9. **측정이 끝난 뒤 정리:** 부하 대상 앱 프로세스, 측정용 DB 컨테이너가 남지 않게 한다(포트 충돌로 다음 측정이 오염된다). 컨테이너는 `docker rm -fv`로 지운다(`-v` 없이 지우면 익명 볼륨이 남는다). 대량 데이터 측정은 **Docker 가상 디스크(`docker_data.vhdx`)를 키우고 안에서 지워도 줄지 않는다**(2026-11-12 경험: 한 번의 50만 건 측정으로 약 17GB 증가). 압축(`Optimize-VHD`)은 사용자가 Windows에서 해야 한다.

## 11. 결과를 보고하는 법
- 조건(환경, 데이터 크기, 설정, 횟수)을 숫자 옆에 적는다.
- 전후는 **같은 조건**에서만 비교한다.
- 이유를 아는 것과 추정하는 것을 구분한다("가설"이라고 적는다).
- 한계(머신, 횟수, 가짜 PG의 고정 지연 등)를 문서에 같이 남긴다.
- 이 프로젝트의 기록: `docs/troubleshooting/level_1.md`(사례), `docs/metrics.md`(수치 원장).

## 12. 연습해 보기
1. 재고 10, 구매자 100명으로 주문 폭주를 돌려 201이 10건, 409가 90건인지 본다(`load-tests/run_race.sh <jar> <라벨> 10 100 3`, 인자는 순서대로 재고·구매자 수·측정 횟수).
2. `payment_race.js`에서 `PAYMENT_FAKE_LATENCY_MS`를 0, 500, 1000, 2000으로 바꿔 결제 중앙값이 어떻게 변하는지 그려 본다.
3. `constant-arrival-rate`로 초당 50건씩 주문 조회를 30초간 보내고 p95를 본다(`rate: 50, timeUnit: '1s', duration: '30s', preAllocatedVUs: 20`).
4. threshold를 추가해서 `p(95)<500`을 어기게 만들고 종료 코드(`echo $?`)를 확인한다.

## 13. 치트시트
```bash
k6 version
k6 run script.js
k6 run -e KEY=VALUE script.js
k6 run --vus 50 --duration 20s script.js
k6 run --quiet --out json=out.json script.js
```
```js
export const options = {
  scenarios: { s: { executor: 'per-vu-iterations', vus: 100, iterations: 1, maxDuration: '60s' } },
  thresholds: { http_req_duration: ['p(95)<1000'] },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max', 'count'],
};
```

## 8. 측정 전 환경 점검 (WSL에서 겪은 것)
- **시계 동기화 데몬:** `systemctl is-active systemd-timesyncd`가 `inactive`인지 확인한다. 켜져 있으면 벽시계가 1–10초 점프해서 p99·최대 지연이 5–7초씩 부풀 수 있다(Case 13). 2026-11-19부터 `sudo systemctl disable systemd-timesyncd`로 영구 비활성화했다(서비스 이름 끝의 `d` 주의). 점프가 의심되면 `python3 -I load-tests/clock_check.py`.
- **경과 시간은 단조 시계로:** 직접 쓰는 스크립트는 `time.monotonic()`을 쓴다(`time.time()`은 벽시계라 점프한다). k6의 내부 타이머는 영향이 적다.
- **Docker와 포트:** 측정 전용 MySQL(3308)을 새로 만들고, 앱이 쓰는 8080 포트가 비어 있는지 확인한다. 끝나면 `docker rm -fv`와 `docker volume prune -f`만 쓴다(개발 DB 볼륨 보호).
- **MySQL 컨테이너는 마지막 서버 로그(`port: 3306  MySQL Community`)가 나올 때까지 기다린다.** 초기화 중 임시 서버가 핑에 응답해도 앱이 연결에 실패한다.
- **측정 조건을 문서에 같이 적는다:** 데이터 건수, 앱 설정(풀·스레드·TTL), 같은 jar로 번갈아 측정했는지, 회차 수.
- **한글 시드는 클라이언트 문자셋을 지정한다:** `docker exec ... mysql`로 한글이 든 SQL을 넣을 때 컨테이너의 `LANG`이 비어 있으면 클라이언트가 `latin1`로 연결해 한글이 두 번 인코딩되어 저장된다(예: `콘서트 라이트스틱`이 `ì½˜ì„œíŠ¸…`로 보임, 글자 수 25·바이트 51). `--default-character-set=utf8mb4`를 붙인다. 이미 측정에 쓴 시드(`seed_list.sql` 등)의 한글 이름은 이렇게 들어갔을 가능성이 크지만, 모든 비교가 같은 시드를 썼고 값이 고정 문자열이라 **비교에는 영향이 없어 바꾸지 않았다**(바꾸면 이전 측정과 조건이 달라진다).

