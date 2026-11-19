# 모니터링(Actuator + Micrometer): 포화 때 병목 가르기

## 1. 무엇이 추가됐나
- `spring-boot-starter-actuator`: 앱이 자기 상태를 `/actuator/*`로 내놓는다. 지표는 Micrometer가 모은다.
- 노출은 `health`, `metrics`만(`application.yml`의 `management.endpoints.web.exposure.include`). `health`만 로그인 없이 열고(`SecurityConfig`) `metrics`는 JWT가 필요하다. 상세 정보는 숨긴다(`show-details: never`).
- 헬스체크는 DB 연결까지 검사한다. 로드밸런서 헬스체크를 `/actuator/health`로 쓰면 "앱은 떠 있는데 DB가 끊긴" 상태도 비정상으로 잡는다(AWS 측정에서는 `/api/v1/none`의 401·404를 성공으로 쳐서 이 상태를 놓쳤다).

## 2. 읽는 지표와 뜻
| 지표(`/actuator/metrics/<이름>`) | 뜻 | 병목 판단 |
|---|---|---|
| `hikaricp.connections.active` / `.max` | 쓰는 중인 DB 연결 / 풀 크기 | active가 max에 붙어 있으면 풀이 꽉 참 |
| `hikaricp.connections.pending` | 연결을 못 얻어 기다리는 스레드 수 | **0이 아니면 풀 때문에 대기**(풀이 작거나 DB가 느려 연결이 안 돌아옴) |
| `tomcat.threads.busy` / `tomcat.threads.config.max` | 일하는 스레드 / 상한(기본 200) | busy가 max에 붙으면 처리 스레드 부족 |
| `process.cpu.usage` | 앱 프로세스 CPU(0~1) | 높고 pending은 0이면 앱 CPU가 병목 |
| `jvm.memory.used`(`area:heap`), `jvm.gc.pause` | 힙 사용량, GC 일시정지 횟수·시간 | GC 횟수·시간이 급증하면 메모리 압박 |
| `http.server.requests`(`uri:` 태그) | 요청 수·누적 시간·최대 | 두 번 읽은 차이로 초당 요청 수와 평균 응답 시간 계산 |

## 3. 병목을 가르는 순서 (가설을 세우고 숫자로 확인)
1. 응답이 느려졌다 → `hikari_pending`이 0보다 큰가? **크면** 풀·DB 쪽(요청이 연결을 기다리는 중).
2. pending이 0이면 → `tomcat_busy`가 `tomcat_max`에 붙었나? 붙었으면 스레드 부족.
3. 둘 다 아니고 `cpu_process`가 높으면 앱 CPU. 둘 다 낮은데 느리면 **DB(또는 네트워크)**를 의심하고 DB 쪽 지표(CPU, 읽은 행 수)를 본다.
4. 이 숫자들은 한 번에 하나만 믿지 않는다. 같은 구간의 DB 지표와 함께 본다.

## 4. 수집 스크립트
- `python3 load-tests/sample_metrics.py <앱 주소> <지속 초> [간격 초] > out.csv`
- 부하(`k6`)와 **동시에** 돌리고, CSV로 시간별 풀·스레드·CPU·초당 요청·평균 응답(ms)을 본다.
- 주의 두 가지(처음 검증하다 실제로 겪음):
  - 경과 시간은 `time.monotonic()`으로 잰다. 벽시계(`time.time()`)는 동기화 데몬 때문에 뒤로 점프해서 시간 열이 되돌아가고 수집이 길어졌다.
  - 지표 조회 자체도 `http.server.requests`에 잡히므로, 우리 API의 `uri` 태그(기본 `/api/v1/groupbuyings`)로만 센다.
