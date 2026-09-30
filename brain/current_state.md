# Current State

## 📌 Project Overview
- **Project Name:** 한정수량 공동구매 (Limited Group Buying) - 백엔드 포트폴리오
- **Goal:** 사전 엔지니어링 답안지(스포일러)를 배제하고, **요구사항 단계적 확장 → 문제 직접 관측 → 기술 선택지 가이드북 기반 최적 대안 결정 & 트러블슈팅** 축적형 기술 포트폴리오 구축.
- **Current Phase:** Phase 3 재시작 (2026-09-22, 기존 엔티티/레포지토리 전량 삭제 후 재작성 중 — 사유는 하단 Architecture Decisions Log 참고)

---

## ⚖️ Core Tone & Judgment Principles (에이전트 판단 원칙)
1. **확률적·조건부 어휘 사용:** 엔지니어링 한계 및 예외 가능성을 인정하며, 단정적 표현 대신 `~할 가능성이 높다`, `~한 상황에서 유효하다`, `~할 위험이 존재한다` 등 엔지니어링 신뢰성을 확보한다.
2. **기회비용(Trade-off) 명시:** 기술/대안 제시 시 기본적인 장단점과 전제 조건을 함께 서술한다.
3. **문서 및 합의 기반 사전 검증 (Consensus & Verification First):** 공식 문서(`docs/project_principles.md 4장`) 및 합의된 스펙을 엄격히 준수하며, 미합의 사안은 임의로 단정하지 않고 사용자에게 사전 질문을 통해 확인 후 진행한다.

---

## 🏗 Immutable Official Tech Stack & Infrastructure (불변 기준 스펙)
* **Language & Runtime:** Java 21 LTS (`21.0.10+`)
* **Framework:** Spring Boot 4.0.6 (Spring Framework 7, Jakarta EE 10+)
* **Data Access:** Spring Data JPA 4.x (Hibernate 6/7)
* **Build Tool:** Gradle 8.14 (Wrapper)
* **Infrastructure (Docker):** Docker Engine 29.x / Docker Compose v5.x (`docker-compose.yml`)
* **Main Database:** MySQL 8.0 (`mysql:8.0`, 컨테이너 3306 / 호스트 `${MYSQL_PORT:-3307}`)
* **Local/Test DB:** H2 Database 2.x (In-Memory)
* **Cache & Lock:** Redis 7.x (`redis:7.2-alpine`, Port: 6379), Redisson 3.x
* **Load Testing & Observability:** k6 (`grafana/k6:latest`, `load-tests/`), CountDownLatch, Spring Boot Actuator, Micrometer/Prometheus
* **API Documentation:** OpenAPI 3.0.3 / Swagger UI (`docs/openapi.yaml`, `springdoc-openapi 3.1.1`)

---

## 🎯 Active Tasks & Milestones

### [완료된 마일스톤]
- [x] **Phase 0:** 포트폴리오 원칙 헌장 수립 ([docs/project_principles.md](../docs/project_principles.md))
- [x] **Phase 0:** 기술 선택지 & 트레이드오프 가이드북 수립 ([docs/technical_options_and_tradeoffs.md](../docs/technical_options_and_tradeoffs.md))
- [x] **Phase 0:** 순수 제품 요구사항 정의서 Pure PRD v1.0 ([docs/requirements_v0.1.md](../docs/requirements_v0.1.md))
- [x] **Phase 1:** 도메인 데이터 모델링 & Mermaid ERD & 데이터 사전 통합 ([docs/requirements_v0.1.md 7장](../docs/requirements_v0.1.md#L182-L260))
- [x] **Phase 2:** RESTful API 규격 & DTO 명세서 ([docs/api_specification.md](../docs/api_specification.md)) & OpenAPI 3.0 스펙 ([docs/openapi.yaml](../docs/openapi.yaml))
- [x] **Phase 3 세팅:** Spring Boot 4.0.6 + Java 21 LTS + Gradle 8.14 Wrapper 프로젝트 환경 구축 및 컴파일 검증 완료
- [x] **Phase 3 인프라:** Docker Compose (`MySQL 8.0`, `Redis 7.2`, `k6`), k6 테스트 시나리오 스크립트 작성 완료
- [x] **(폐기됨, 2026-09-22)** ~~도메인 엔티티 & DAO 구축~~ — 학습 목적상 사용자 본인이 직접 재작성하기로 결정, 전량 삭제 (git 히스토리 `227e247` 커밋에 보존). 패키지 구조도 계층형 검토 후 패키지-바이-피처로 전환.

---

## 🗂 Architecture Decisions Log (2026-09-22)

- **패키지 구조:** 계층형(`entity/`, `service/`, `controller/` 최상위) vs 패키지-바이-피처(`domain/order/`, `domain/payment/`... 각 도메인 내부에 계층) vs 풀 DDD 검토 → **패키지-바이-피처 채택**. 사유: 계층형은 포폴 평가자에게 익숙하지만 도메인이 늘수록 관련 없는 파일들이 한 폴더에 섞임. 풀 DDD(애그리거트/값객체/도메인이벤트)는 신입 포폴 기준 오적용 리스크(용어만 쓰고 원칙은 못 지키는 경우 감점)가 커서 보류. 절충안으로 `domain/{기능}/` 안에 Controller/Service/Repository/Entity/DTO를 함께 두고, 공통 코드(응답, 예외, 보안, 설정)는 `global/`에 두는 국내 실무 최다 형태로 확정(2026-09-30).
- **`application.yml` 프로필 분리:** 방식 A(`application-{profile}.yml` + `spring.profiles.active`)와 방식 B(`src/test/resources`의 클래스패스 우선순위로 테스트 시 자동 오버라이드) 중 **현재는 방식 B 채택** — `local`/`test` 두 환경뿐이라 방식 B가 더 단순함. **`prod` 배포 환경이 실제로 생기는 시점에 방식 A로 전환할 것** (환경 3개 이상부터는 프로필 파일 분리가 명확함).
- **DB 호스트 포트 분리 (2026-09-30):** 로컬 MySQL과 충돌 → 컨테이너 내부 포트(3306)는 유지하고 호스트 매핑만 `3307`로 변경. `docker-compose.yml`은 `${MYSQL_PORT:-3307}:3306`, `application.yml`은 `${MYSQL_PORT:3307}`로 환경변수화. `.env`는 gitignore, `.env.example`만 커밋. Redis(6379)는 충돌이 없어 유지, 사용 시점에 동일 방식 적용 예정.
- **`ddl-auto` 정책:** 현재는 `update`로 빠르게 개발. **Flyway 도입 시점에 `validate`로 전환 + 그 시점 스키마를 `V1__init.sql`로 스냅샷 예정.** `ddl-auto`는 DDL(스키마)만 제어하며 DML(INSERT 등 데이터)과는 무관 — Flyway와 병행 시 `update`를 쓰면 안 되는 이유는 "중복 삽입 방지"가 아니라 스키마 소유권이 Flyway/Hibernate 둘로 나뉘어 환경별 스키마가 재현 불가능하게 틀어질 수 있기 때문.

---

## 🚀 Next Actionable TODOs (다음 세션 작업 가이드)

> **진행 방식 변경 (2026-09-22):** 사용자가 Java/Spring 학습을 병행하며 진행하는 것으로 전환. AI는 개념 설명 및 리뷰만 담당하고, 엔티티/서비스/컨트롤러 등 핵심 코드는 **사용자가 직접 타이핑**한다. 보일러플레이트성 설정(YAML, 폴더 스캐폴딩 등)은 AI가 즉시 처리해도 무방하다는 합의(2026-09-22)가 있음.

### 진행 방식: 세로 슬라이스 (2026-09-30 재정립)
기능 하나를 **Entity → Repository → Service → Controller → 테스트**까지 관통해 끝내고 다음 기능으로 넘어간다. (엔티티 일괄 작성 방식 폐기 — 피드백이 늦고 happy-path 우선 원칙과 어긋남)

**슬라이스 1개의 공통 절차 (매번 동일)**
1. 요구사항 읽기 → 이 기능이 *무엇*을 해야 하는지 한 문장으로 말해보기
2. ERD/데이터 사전 확인 → Entity 필드·제약조건 작성
3. API 명세 확인 → Request/Response DTO, URL, 상태코드 작성
4. Repository(파생 쿼리) → Service(규칙·트랜잭션) → Controller(입출구) 순으로 작성
5. 테스트로 검증 (Repository 슬라이스 테스트 → Service 테스트 → API 호출)
6. 슬라이스 종료 체크: 명세와 대조 / 커밋

**문서 매핑 (슬라이스별 참조 위치)**
| 슬라이스 | 요구사항 ([requirements_v0.1.md](../docs/requirements_v0.1.md)) | API 명세 ([api_specification.md](../docs/api_specification.md)) | 코드 위치 |
|---|---|---|---|
| S0 공통 | §4 비기능 | §1.3 응답 포맷, §1.4 상태코드, §6 에러코드 | `global/response`, `global/exception` |
| S1 User | §2.1, §7.2 User | §2.1 회원가입 | `domain/user` |
| S2 Address | §2.1, §7.2 Address | §2.4~2.5 | `domain/address` |
| S3 Seller·Product | §2.1~2.2, §7.2 | §2.3, §3.1 | `domain/seller`, `domain/product` |
| S4 GroupBuying | §2.2, §5.1 상태 머신 | §3.2~3.4 | `domain/groupbuying` |
| S5 Order | §2.3, §5.2, §6 예외 | §4.1~4.5 | `domain/order` |
| S6 Payment | §2.4, §5.2 | §5.1~5.2 | `domain/payment` |
| S7 동시성 | §4.1 정합성 목표 | — | `docs/troubleshooting/level_1.md` (참고: `technical_verification_goals.md`, `technical_options_and_tradeoffs.md`) |
| S8 보안 | §2.1 | §2.2 로그인 | `global/security` |

### S0. 공통 인프라 (앱이 뜨고 에러가 규격대로 나가는 상태)
- [x] `application.yml`(MySQL) / `src/test/resources/application.yml`(H2) 분리 (방식 B)
- [x] `docker compose up -d mysql` 기동 확인 (2026-09-30, 호스트 포트 3307)
- [ ] `global/response/ApiResponse.java`, `ErrorDetail.java`
- [ ] `global/exception/BusinessException.java`(추상) + `GlobalExceptionHandler.java`
- [ ] 앱 `bootRun` ↔ DB 연결 확인 (선행: 컴파일 에러를 내는 `domain/order/CreateOrderRequest.java`는 S5 작업 전까지 이동/삭제 — 사용자 판단) + `springdoc-openapi 3.1.1`이 Boot 4.0.6과 호환되는지 함께 확인

### S1. User — 회원가입 (첫 관통 연습, 관계 없음)
- [ ] `User` 엔티티 (`uid`, `email`(unique), `password`, `name`, `createdAt`) + `UserRepository`(`existsByEmail`)
- [ ] `SignUpRequest`/`SignUpResponse` DTO, `UserService.signUp`, `UserController` `POST /api/v1/users` (비밀번호 암호화는 S8 이전까지 임시 처리, 명시적으로 기록)
- [ ] 테스트 + 이메일 중복 예외는 이 슬라이스에서 처음 도입 (첫 `BusinessException` 구현체)

### S2. Address — 1:N 연관관계 학습
- [ ] `Address`(`@ManyToOne User`) + 등록/목록 API, 연관관계 주인·지연로딩 학습

### S3. Seller / Product — 1:0..1, M:N 학습
- [ ] `Seller`(`@OneToOne`), `Product`, `ProductSeller`(중간 엔티티) + 판매자 등록·상품 등록 API

### S4. GroupBuying — 비즈니스 메서드 + 상태 머신
- [ ] `GroupBuying` + `GroupBuyingStatus`, 재고(`qty_limited`/`qty_sold`)·판매기간 메서드, 개설/목록/상세 API (목록은 페이징 도입)

### S5. Order — 주문 생성 happy path (락/동시성 제외)
- [ ] `Order` + `OrderStatus`, `POST /api/v1/orders` (`X-User-Id` 임시 인증), 재고 차감 기본 흐름
- [ ] 5분 만료(`expires_at`), 상태 불변성(`Rule-ORD-03`), 취소 API는 기본 흐름 통과 후 추가

### S6. Payment — 결제 승인
- [ ] `Payment` + `PaymentStatus`, 결제 승인/조회 API, 주문 상태 연동

### S7. 동시성 트러블슈팅 (기존 Phase 3 STEP 1~3 계획 재사용)
- [ ] 락 없이 100 스레드 동시 주문 테스트 → 오버셀 직접 관측
- [ ] `@Lock(PESSIMISTIC_WRITE)` 도입 후 재검증, k6 1,000~2,000건 부하, HikariCP 병목 관측
- [ ] 원자적 쿼리 / Redis 분산락 비교 후 리포트 작성 (`docs/troubleshooting/level_1.md`)

### S8. Spring Security + JWT (전역 도입, 마지막)
- [ ] `global/security/`에 `SecurityConfig`, `JwtTokenProvider`, `JwtAuthenticationFilter`, 비밀번호 BCrypt 적용, `X-User-Id` 임시 인증 제거


---

## ⚠️ Known Issues / Risk Items
- **(변경됨, 런타임 미검증) springdoc 버전:** Boot 4.0.6에 맞춰 `springdoc-openapi` 2.6.0 → 3.1.1로 상향 (2026-09-30, 의존성 해석까지만 확인). S0의 `bootRun` 시 `/swagger-ui.html` 기동 여부로 최종 검증.
- **(정리 필요) 중복 스킬 디렉터리:** `.agent/`와 `.agents/` 양쪽에 동일한 `session-bootstrap`이 존재. 사용하는 쪽 하나만 남길지 결정 필요.
- **(해결됨, 2026-09-30) Docker 3306 포트 충돌:** `ports are not available: exposing port TCP 0.0.0.0:3306 ... 500` 에러의 실제 원인은 Windows 로컬 `MySQL80` 서비스(mysqld)의 3306 점유. Docker Desktop 재시작으로는 해결되지 않음. 진단: `Get-NetTCPConnection -LocalPort 3306`.
