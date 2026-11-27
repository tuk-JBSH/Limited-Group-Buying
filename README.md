# 한정수량 공동구매 (Limited Group Buying)

한정판 음반·아티스트 굿즈를 **정해진 수량만큼만** 공동구매로 파는 서비스의 백엔드입니다. 동시에 몰리는 주문에서도 재고가 틀어지지 않게 하고, 데이터가 커져도 목록이 느려지지 않게 하는 데 집중했습니다. 모든 개선은 **문제를 직접 재현하고 측정한 뒤** 적용했고, 개선이 통하지 않은 것도 그대로 기록했습니다.

> 이 문서의 수치는 모두 [`docs/metrics.md`](docs/metrics.md)(측정 원장)에 조건과 함께 있는 값만 옮겼습니다.

## 기술 스택
| 영역 | 사용 |
|---|---|
| 언어·프레임워크 | Java 21, Spring Boot 4.0.9 (Spring Framework 7), Spring Security + JWT |
| 데이터 | MySQL 8.x (로컬 8.0, AWS 8.4), Spring Data JPA(Hibernate 7), Flyway 마이그레이션 V1–V8 |
| 운영 지표 | Spring Boot Actuator(Micrometer): `health` 공개, `metrics`는 로그인 필요 |
| 테스트 | JUnit 5, Testcontainers(MySQL), MockMvc. 테스트 474개(측정 전용 2개는 건너뜀), 변이 확인으로 테스트 품질 점검 |
| 부하·측정 | k6, `Innodb_rows_read`, CloudWatch, 자체 지표 수집 스크립트 |
| 프런트(시연용) | 정적 HTML + Tailwind CSS v4 + Preline 테마 토큰(빌드 결과 커밋, 외부 CDN 없음) |
| CI·인프라 | GitHub Actions(Gradle 빌드·테스트), Docker Compose(로컬 DB), AWS(측정용으로 만들고 지움, 자동화 스크립트) |

## 주요 기능과 API
| 영역 | 엔드포인트 |
|---|---|
| 인증·탈퇴 | `POST /api/v1/auth/signup`, `POST /api/v1/auth/login`, `DELETE /api/v1/users/me`(soft delete) |
| 배송지 | `POST·GET /api/v1/users/addresses`, `DELETE /api/v1/users/addresses/{addressNum}` |
| 판매자·상품 | `POST /api/v1/users/sellers`, `POST /api/v1/products` |
| 공동구매 | `POST /api/v1/groupbuyings`, `GET /api/v1/groupbuyings`(offset), **`GET /api/v1/groupbuyings/feed`(커서, 무한 스크롤)**, `GET /api/v1/groupbuyings/{gid}` |
| 주문 | `POST /api/v1/orders`, `GET /api/v1/orders`, `GET /api/v1/orders/{oid}`, `POST /api/v1/orders/{oid}/cancel` |
| 결제(가짜 PG) | `POST /api/v1/payments/request`, `GET /api/v1/payments/{paymentId}` |

명세는 [`docs/api_specification.md`](docs/api_specification.md), OpenAPI는 [`docs/openapi.yaml`](docs/openapi.yaml), 실행 중에는 `/swagger-ui.html`.

## 설계 요약
- **재고 정합성:** 주문 생성은 사용자·공동구매에 `PESSIMISTIC_WRITE` 잠금을 순서대로 걸고, 재고 증감은 원자적 조건부 `UPDATE`(영향 행 수 0이면 품절·거절)로 처리합니다. 취소·결제·만료 경로도 같은 잠금 순서(주문 → 공동구매)를 지킵니다.
- **결제:** 외부 PG 호출을 DB 트랜잭션 밖으로 분리(`begin` → PG 호출 → `complete`/`fail`)하고 `open-in-view`를 껐습니다. PG가 실패하면 재고를 보상 복구합니다.
- **회원 탈퇴:** 주문·결제 기록을 남기려고 행을 지우지 않고 익명화합니다. 진행 중 주문이 있으면 거절하고, 주문 생성과 같은 사용자 행 잠금으로 경합을 막습니다(동시 20회에서 수정 전 위반 11회 → 수정 후 0회). 탈퇴한 사용자의 토큰은 인증 필터가 요청마다 확인해 차단합니다([`docs/study/soft_delete_withdraw.md`](docs/study/soft_delete_withdraw.md)).
- **만료 배치:** 결제되지 않은 주문을 100건씩 묶어 취소하고 재고를 복구합니다(실패한 묶음만 건별로 재시도).
- **목록 조회:** 두 단계 조회(id만 페이지 → `IN` + `join fetch`), 상태별 인덱스(생성열 포함), 건수(`totalElements`) 5초 로컬 캐시, 커서 방식 추가.

## 측정으로 확인한 것 (핵심)
| 문제 | 해결 | 측정 결과 (조건은 링크의 문서) |
|---|---|---|
| 동시 주문 오버셀 | `PESSIMISTIC_WRITE` | 재고 10에 100명 동시, 락 없음 저장 주문 20–21건·교착 79–80건 → **10건·교착 0** ([Case 1](docs/troubleshooting/level_1.md)). k6 재고 100에 1,000명: 락 없음 201 응답 197–202건·5xx 약 80% → **100 / 409 900 / 5xx 0** ([Case 4](docs/troubleshooting/level_1.md)) |
| 락 구간이 길어 처리 지연 | 원자적 조건부 `UPDATE` | 같은 세션 비교 p95 3,590 → 2,574ms(약 **-28%**), 1,000건 완료 4,072 → 2,805ms(약 **-31%**) ([Case 7](docs/troubleshooting/level_1.md)) |
| 결제·취소·만료의 경합 | 잠금 순서 통일 | 취소 200인데 결제 완료된 주문 5–8건/20쌍 → **0**, 같은 주문 동시 결제의 PG 호출 10–19회 → **1회** ([Case 2·3](docs/troubleshooting/level_1.md)) |
| PG 지연이 커넥션을 붙잡아 조회까지 막힘 | PG 호출 분리 + OSIV 끔 | 결제 중앙값 11,039 → 1,449ms(약 **-87%**), 폭주 구간 일반 조회 중앙값 10,381 → 22ms(**-99.8%**). 둘 중 하나만으로는 개선 없음 ([Case 8](docs/troubleshooting/level_1.md)) |
| 만료 배치가 건별 트랜잭션이라 느림 | 100건 묶음 처리 | 정합성을 위해 건별 트랜잭션+잠금으로 바꾸자 한 트랜잭션보다 약 12배 느려졌고(903 → 10,864ms), 같은 세션에서 묶음 처리로 5,476 → 725ms(중앙값, 약 **7.5배**)로 줄였습니다 ([Case 11·12](docs/troubleshooting/level_1.md)) |
| 목록이 데이터에 선형으로 느려짐(50만 건) | 덮는 인덱스 + 두 단계 조회 | ENDED page 1000 중앙값 43,594 → **97ms**, 정렬 임시 파일 +296,000 → +8 ([Case 9·10](docs/troubleshooting/level_1.md)) |
| 건수 쿼리가 목록을 포화시킴 | `totalElements` 5초 로컬 캐시 | 로컬 20만 건: 140/s에서 포화하던 것이 포화 없음, 요청당 읽은 행 약 13.4만 → 약 6.3천(약 **21배**). AWS 약한 DB: 포화 도착률 30–40/s → **200–300/s** ([Case 14–16](docs/troubleshooting/level_1.md)) |
| 정렬 맨 앞의 활성 행을 건너뛰느라 읽는 행이 많음 | 생성열 `is_sold_out` + 복합 인덱스, `ENDED`를 `endAt` 정렬 | ENDED 0페이지 20,019 → **19**, SOLD_OUT 6,047 → **19**, 요청당 가중 평균 약 4,300 → 약 500행(약 **8.6배**, 계산값) ([Case 17](docs/troubleshooting/level_1.md)) |

## 측정으로 확인한 한계와 효과가 없었던 것
정직하게 남기는 부분입니다. 포트폴리오의 신뢰는 이쪽에서 나온다고 생각합니다.
- **커서(keyset) 목록은 읽는 행을 일정하게 만들었지만(요청당 약 1,010 → 약 46행, 약 22배) 응답 시간과 DB CPU는 구분되지 않았습니다.** 로컬과 AWS의 약한 DB(`db.t3.micro`) 모두 같았습니다. 약 1천 행의 인덱스 스캔은 CPU 비용이 작다는 것이 가설입니다([Case 17 후속 5, Case 18](docs/troubleshooting/level_1.md)). 이 API는 무한 스크롤 요구사항을 가정한 설계이고, 성능 개선을 주장하지 않습니다.
- **앱 서버를 2대로 늘려도 처리량이 눈에 띄게 늘지 않았습니다.** DB가 천장인 것으로 추정(DB CPU 91%, 앱 CPU 약 30%)하고, 서버별 로컬 캐시 때문에 `totalElements`가 서로 약 2.7초 어긋나는 것을 직접 확인했습니다([Case 16](docs/troubleshooting/level_1.md)).
- **락은 정합성의 대가로 지연을 늘렸습니다.** 오버셀 방지 후 p95가 약 22% 늘었습니다([Case 4](docs/troubleshooting/level_1.md)). 커넥션 풀을 5→100으로 늘려도 개선이 없었고, 병목은 재고 행 락의 직렬화였습니다([Case 5](docs/troubleshooting/level_1.md)).
- **측정하지 않은 것:** Redis(코드에서 쓰지 않음, Compose에 컨테이너 정의만 있음), 쓰기 동시성에서의 인덱스 비용, 수천 페이지 깊이의 커서 효과, 운영 환경 부하. 측정 환경은 로컬 한 대와 짧은 AWS 실험이라 **절대값을 운영 성능으로 일반화하지 않습니다.**

## 로컬 실행
```bash
cp .env.example .env            # DB_PASSWORD, MYSQL_ROOT_PASSWORD, JWT_SECRET(32바이트 이상, 필수)을 정한다 (.env는 git에 올라가지 않는다)
docker compose up -d mysql      # MySQL 8.0 (포트 3307)
./gradlew bootRun               # Flyway가 스키마를 만든다
```
- Swagger UI: `http://localhost:8080/swagger-ui.html`, 헬스체크: `http://localhost:8080/actuator/health`
- **개발 DB를 Flyway 도입 이전에 만들었다면** `Found non-empty schema(s) ... but no schema history table` 오류가 납니다. 이때는 `baselineOnMigrate`로 우회하지 말고(스키마가 V1과 달라 어긋납니다) 개발 DB의 테이블을 비워 Flyway가 V1–V8을 처음부터 만들게 합니다.
- 테스트: `./gradlew test` (Docker 필요: Testcontainers가 MySQL 컨테이너를 띄운다)
- 부하 측정 스크립트와 사용법: [`load-tests/`](load-tests), AWS 환경 자동 생성·측정·삭제: [`load-tests/aws/bench.py`](load-tests/aws/bench.py)

## 무한 스크롤 시연 페이지
앱을 띄우고 `http://localhost:8080/feed-demo.html`을 열면 됩니다. 회원가입 후 로그인하면 상태 탭(전체·예정·진행 중·품절·종료), **커서(`/feed`) 대 offset(`/groupbuyings`) 방식 전환**, 한 번에 불러올 개수, 불러온 항목·요청 횟수·마지막 응답 시간·다음 커서를 보면서, 바닥에 닿을 때마다 다음 페이지를 이어서 불러옵니다. 개발 DB가 비어 있으면 `load-tests/seed_demo.sql`로 시연용 데이터 600건을 넣습니다(기존 데이터를 지우지 않음. 파일 머리말의 명령처럼 **`--default-character-set=utf8mb4`를 붙여야** 한글이 깨지지 않습니다).

| 다크 | 라이트 |
|---|---|
| ![다크](docs/images/feed-demo-dark.png) | ![라이트](docs/images/feed-demo-light.png) |

> 위 스크린샷은 서버 대신 **가짜 응답으로 렌더링한 화면 미리보기**입니다(디자인 확인용). 서버 연동은 `FeedDemoPageTest`와 서비스·컨트롤러 통합 테스트(HTTP로 커서를 끝까지 따라가 offset과 비교)로 확인했습니다.

- 정적 파일 두 곳(`/feed-demo.html`, `/feed-demo/**`)만 로그인 없이 열리고, 데이터 API는 그대로 로그인이 필요합니다. 토큰은 메모리에만 두고, 서버에서 받은 문자열은 `textContent`로만 넣습니다.
- 스타일은 Tailwind CSS v4 + Preline 테마 토큰으로 빌드한 CSS 한 파일입니다([`frontend/README.md`](frontend/README.md)). 빌드 결과를 커밋해서 Java 쪽에는 Node가 필요 없습니다.

## 배포 자동화(CD)
GitHub Actions 수동 실행(`Deploy`)으로 JAR를 만들어 S3에 올리고, SSM으로 서버(EC2)에서 교체·재시작합니다. `/actuator/health`가 200이 아니면 직전 JAR로 되돌리고 워크플로를 실패시킵니다. 이 흐름을 AWS에서 실제로 실행해 첫 배포 성공(워크플로 2분 24초)과 롤백(깨진 JAR 배포 후 복구)을 확인했고, 시험용 리소스는 모두 삭제했습니다.

- 인증은 GitHub OIDC를 쓰려 했으나 무료 플랜에서 막혀 있어(서비스 제어 정책의 명시적 거부) 최소 권한 IAM 사용자 키를 썼습니다. 운영에서는 OIDC를 권장합니다.
- 한계: 수동 실행, 단일 서버(교체 중 짧은 중단), 롤백 직후 헬스체크 보강 코드는 실행 시험을 하지 않았습니다.
- 자세한 내용과 검증 표: [`docs/aws_notes.md`](docs/aws_notes.md)의 "수동 배포(CD) 구성과 검증", 배포 대상 생성·삭제: [`load-tests/aws/cd_env.py`](load-tests/aws/cd_env.py)

## 문서 지도
| 문서 | 내용 |
|---|---|
| [`docs/metrics.md`](docs/metrics.md) | 측정 원장(날짜·조건·근거). 수치는 여기 있는 것만 인용 |
| [`docs/troubleshooting/level_1.md`](docs/troubleshooting/level_1.md) | 문제 18건: 재현 → 원인 → 해결 → 전후 측정(Case 1~18) |
| [`docs/api_specification.md`](docs/api_specification.md), [`docs/openapi.yaml`](docs/openapi.yaml) | API 명세 |
| [`docs/aws_notes.md`](docs/aws_notes.md) | AWS 계정 제약, 자동화 도구, 리소스 삭제 확인 |
| [`docs/study/`](docs/study) | 학습 노트(람다·스트림, OSIV, k6, 모니터링, 캐시 동시성, [커서 페이지네이션](docs/study/keyset_cursor.md), [수동 배포·AWS 개념](docs/study/cd_aws.md), [핵심 백엔드 문제 지도](docs/study/backend_problems_map.md), [폴더 구조](docs/study/project_structure.md), [Spring 기초](docs/study/spring_basics.md), [리눅스·AWS 서버 기초](docs/study/linux_aws_basics.md), [회원 탈퇴(soft delete)](docs/study/soft_delete_withdraw.md), 상황→도구 사전 등) |

## 개발 방식
학습을 겸한 개인 프로젝트입니다. Java 본 코드는 대부분 직접 작성했고(일부 수정은 AI), 설계 논의와 코드 리뷰에 AI 도구(Claude Code)를 썼습니다. 테스트, 측정 스크립트, 문서, 배포 워크플로와 AWS 스크립트, 시연 페이지는 AI가 작성한 비중이 큽니다. AI가 쓴 테스트는 일부 대상에서 변이 확인으로 점검했습니다([`docs/metrics.md`](docs/metrics.md) B).
