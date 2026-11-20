# Current State

## 📌 Project Overview
- **Project Name:** 한정수량 공동구매 (Limited Group Buying) - 백엔드 포트폴리오 (도메인: 한정판 음반·아티스트 굿즈, 2026-09-30 결정)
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

- **패키지 구조:** 계층형(`entity/`, `service/`, `controller/` 최상위) vs 패키지-바이-피처(`domain/order/`, `domain/payment/`... 각 도메인 내부에 계층) vs 풀 DDD 검토 → **패키지-바이-피처 채택**. 사유: 계층형은 포폴 평가자에게 익숙하지만 도메인이 늘수록 관련 없는 파일들이 한 폴더에 섞임. 풀 DDD(애그리거트/값객체/도메인이벤트)는 신입 포폴 기준 오적용 리스크가 커서 보류. `domain/{기능}/` 안에 Controller/Service/Repository/Entity/DTO를 함께 두고, 공통 코드는 `common/`(도메인 비의존: `response/`, `exception/`에 ErrorCode·BusinessException·GlobalExceptionHandler)과 `global/`(Spring 설정·인프라: `config/`, `security/`)로 나눈다(2026-09-30 확정).
- **`application.yml` 프로필 분리:** 방식 A(`application-{profile}.yml` + `spring.profiles.active`)와 방식 B(`src/test/resources`의 클래스패스 우선순위로 테스트 시 자동 오버라이드) 중 **현재는 방식 B 채택** — `local`/`test` 두 환경뿐이라 방식 B가 더 단순함. **`prod` 배포 환경이 실제로 생기는 시점에 방식 A로 전환할 것** (환경 3개 이상부터는 프로필 파일 분리가 명확함).
- **도메인 스킨 변경 (2026-09-30):** 한정판 음반·아티스트 굿즈 공동구매로 설정. 핵심 로직은 동일. 엔티티 이름은 범용 유지(`Product` 등)하고 `Product.category`(`ALBUM`/`GOODS`)만 추가, 문서 예시(PRD·API 명세·OpenAPI)만 갱신. 스트리밍·Kafka 등 확장은 S7 이후 선택 항목(기한은 유연). `docs/ERD.pdf`는 `category` 미반영 — Mermaid ERD(requirements §7)가 기준.
- **DB 호스트 포트 분리 (2026-09-30):** 로컬 MySQL과 충돌 → 컨테이너 내부 포트(3306)는 유지하고 호스트 매핑만 `3307`로 변경. `docker-compose.yml`은 `${MYSQL_PORT:-3307}:3306`, `application.yml`은 `${MYSQL_PORT:3307}`로 환경변수화. `.env`는 gitignore, `.env.example`만 커밋. Redis(6379)는 충돌이 없어 유지, 사용 시점에 동일 방식 적용 예정.
- **`ddl-auto` 정책:** 현재는 `update`로 빠르게 개발. **Flyway 도입 시점에 `validate`로 전환 + 그 시점 스키마를 `V1__init.sql`로 스냅샷 예정.** `ddl-auto`는 DDL(스키마)만 제어하며 DML(INSERT 등 데이터)과는 무관 — Flyway와 병행 시 `update`를 쓰면 안 되는 이유는 "중복 삽입 방지"가 아니라 스키마 소유권이 Flyway/Hibernate 둘로 나뉘어 환경별 스키마가 재현 불가능하게 틀어질 수 있기 때문.

---

## 🚀 Next Actionable TODOs (다음 세션 작업 가이드)

> **진행 방식 변경 (2026-09-22):** 사용자가 Java/Spring 학습을 병행하며 진행하는 것으로 전환. AI는 개념 설명 및 리뷰만 담당하고, 엔티티/서비스/컨트롤러 등 핵심 코드는 **사용자가 직접 타이핑**한다. 보일러플레이트성 설정(YAML, 폴더 스캐폴딩 등)은 AI가 즉시 처리해도 무방하다는 합의(2026-09-22)가 있음.

### 진행 방식: 세로 슬라이스 (2026-09-30 재정립)
기능 하나를 **Entity → Repository → Service → Controller → 테스트**까지 관통해 끝내고 다음 기능으로 넘어간다. (엔티티 일괄 작성 방식 폐기 — 피드백이 늦고 happy-path 우선 원칙과 어긋남)

**슬라이스 1개의 공통 절차 (매번 동일)**
0. **슬라이스 시작 전:** Known Issues의 미결 문서 이슈 중 이번 슬라이스에 해당하는 것을 결정하고 명세·ERD·openapi에 먼저 반영(결정 내용은 문서에 기록)
1. 요구사항 읽기 → 이 기능이 *무엇*을 해야 하는지 한 문장으로 말해보기
2. ERD/데이터 사전 확인 → Entity 필드·제약조건 작성
3. API 명세 확인 → Request/Response DTO, URL, 상태코드 작성
4. Repository(파생 쿼리) → Service(규칙·트랜잭션) → Controller(입출구) 순으로 작성
5. 테스트로 검증 (Repository 슬라이스 테스트 → Service 테스트 → API 호출)
6. 슬라이스 종료 체크: 명세와 대조 / 커밋

**문서 매핑 (슬라이스별 참조 위치)**
| 슬라이스 | 요구사항 ([requirements_v0.1.md](../docs/requirements_v0.1.md)) | API 명세 ([api_specification.md](../docs/api_specification.md)) | 코드 위치 |
|---|---|---|---|
| S0 공통 | §4 비기능 | §1.3 응답 포맷, §1.4 상태코드, §6 에러코드 | `common/response`, `common/exception` |
| S1 User·회원가입 | §2.1, §7.2 User | §2.1 회원가입 | `domain/user`, `global/config` |
| S2 로그인·JWT | §2.1 | §1.1 인증, §2.2 로그인 | `global/security` |
| S3 Address | §2.1, §7.2 Address | §2.4~2.5 | `domain/address` |
| S4 Seller·Product | §2.1~2.2, §7.2 | §2.3, §3.1 | `domain/seller`, `domain/product` |
| S5 GroupBuying | §2.2, §5.1 상태 머신 | §3.2~3.4 | `domain/groupbuying` |
| S6 Order | §2.3, §5.2, §6 예외 | §4.1~4.5 | `domain/order` |
| S7 Payment | §2.4, §5.2 | §5.1~5.2 | `domain/payment` |
| S8 동시성 | §4.1 정합성 목표 | — | `docs/troubleshooting/level_1.md` (참고: `technical_verification_goals.md`, `technical_options_and_tradeoffs.md`) |

> **인증 방침 (2026-09-30):** 임시 인증(`X-User-Id`)은 쓰지 않는다. S1에서 Security 기본 설정을 먼저 하고, S2 이후 모든 인증 API는 JWT의 `uid`를 사용한다.

### S0. 공통 인프라 (앱이 뜨고 에러가 규격대로 나가는 상태)
- [x] `application.yml`(MySQL) / `src/test/resources/application.yml`(H2) 분리 (방식 B)
- [x] `docker compose up -d mysql` 기동 확인 (2026-09-30, 호스트 포트 3307)
- [x] `common/response/ApiResponse.java`, `ErrorDetail.java`
- [x] `common/exception/ErrorCode.java`(enum) + `BusinessException`(추상) + `GlobalExceptionHandler`
- [x] 앱 `bootRun` ↔ DB 연결 확인 (2026-09-30) — Hikari 연결, Tomcat 8080, `/swagger-ui.html`·`/api-docs` 응답, springdoc 3.1.1 호환

### S1. User·회원가입 + Security 기본 설정 (첫 관통 연습) — 완료 (2026-10-10)
- [x] `ErrorCode`에 `DUPLICATE_EMAIL`(409), `INVALID_CREDENTIALS`(401) 추가 (명세 §6과 문구 일치)
- [x] `build.gradle`에 `spring-boot-starter-security` 추가, `global/config/SecurityConfig`(`/api/v1/auth/**`·swagger·`/api-docs` 허용, 나머지 인증 필요, CSRF 비활성, 세션 STATELESS) + `PasswordEncoder`(BCrypt) 빈
- [x] `User` 엔티티 (`uid`, `email`(unique), `password`(해시), `name`, `createdAt`) + `UserRepository`(`existsByEmail`)
- [x] `SignupRequest`(검증: 명세 §2.1 규칙, 테스트용 `@Builder`)/`SignupResponse` DTO(`from(User)`), `UserService.signup`(이메일 중복 시 `DuplicateEmailException`, 동시 가입으로 유니크 제약 위반 시에도 `DuplicateEmailException`으로 변환), `AuthController` `POST /api/v1/auth/signup`(201)
- [x] 개발 편의: `global/web/HomeController`(`/` → `/swagger-ui.html` 리다이렉트, 운영 배포 시 swagger와 함께 제외할 것)
- [x] `GlobalExceptionHandler`에 `HttpMessageNotReadableException` → 400 `INVALID_INPUT` 추가 (깨진 JSON이 500으로 나가던 문제 수정)
- [x] 응답 검증: 201 / 409 `DUPLICATE_EMAIL` / 400 `INVALID_INPUT`(검증 위반·깨진 JSON), DB의 비밀번호는 BCrypt 해시(`$2a$10$`, 60자)
- [x] 테스트: `UserServiceTest`(Mockito 단위, 중복 예외·비밀번호 암호화 저장), `AuthControllerTest`(`@SpringBootTest`+`MockMvc`+H2 롤백, 4개 시나리오). 변이 확인(서비스를 일부러 깨뜨려 테스트가 실패하는지 확인) 완료
- [x] CI: `.github/workflows/ci.yml`(GitHub Actions, JDK 21, `./gradlew build`), 비공개 저장소 `tuk-JBSH/Limited-Group-Buying`에서 통과 확인

### S2. 로그인·JWT — 완료 (2026-10-15)
- [x] (시작 전 결정, 2026-10-10) 액세스 토큰만 / 만료 3600초 / HS256 / 비밀키는 환경변수 / subject는 `uid`만 → 명세 §2.2에 반영
- [x] jjwt 0.13.0 의존성, `JwtProperties`(record, `@ConfigurationProperties`+검증), `JwtTokenProvider`(생성·검증·uid 추출), `JwtAuthenticationFilter`를 `global/security`에 작성하고 `SecurityConfig` 필터 체인에 연결
- [x] `POST /api/v1/auth/login`(`AuthService.login`, 실패 시 이메일 없음/비밀번호 불일치 모두 `INVALID_CREDENTIALS` 401), 인증 사용자 `uid`는 `@AuthenticationPrincipal Long uid`로 꺼냄
- [x] 인증 실패(토큰 없음/만료/위조) 응답을 `JwtAuthenticationEntryPoint`로 401 `UNAUTHORIZED` + `ApiResponse` 형식으로 통일 (명세 §6에 `UNAUTHORIZED`, `NOT_SUPPORTED_HTTP_METHOD` 추가)
- [x] `GlobalExceptionHandler`에 매핑되지 않은 경로 404 `RESOURCE_NOT_FOUND`, 지원하지 않는 메서드 405 추가 (기존에는 500)
- [x] 테스트(AI 작성): `JwtTokenProviderTest`, `AuthServiceTest`, `AuthLoginControllerTest`, `JwtAuthenticationIntegrationTest`(테스트 전용 보호 엔드포인트 사용). 전체 31개, 변이 확인 완료
- [x] PR #1(squash)로 `main`에 병합, CI 통과. 이후 슬라이스부터 기능 브랜치+PR 흐름 사용
- (미구현, 필요 시 추가) 타이밍 공격 방어(이메일 없을 때 더미 해시 비교), 403 `AccessDeniedHandler`(S4에서 구현), 로그인 시도 횟수 제한

### S3. Address — 1:N 연관관계 학습 — 완료 (2026-10-18, PR #2)
- [x] (시작 전 결정, 2026-10-15) 범위는 명세대로 **등록·목록만**(수정·삭제는 필요 시 추가) / 응답 DTO 하나로 통일하고 **`uid` 제외**(`addressNum`, `address`, 본인 리소스라 JWT로 충분) / `address` 필수·최대 255자(가정값) / 개수·중복 제한 없음 / 실패 응답 `400 INVALID_INPUT`·`401 UNAUTHORIZED` 추가 / URL은 `/api/v1/users/addresses` 유지(컬렉션은 복수형, `/orders`·`/users/sellers`와 일관) / 주문의 `deliveryAddress`는 문자열 스냅샷이라 `Address`를 참조하지 않음 → 명세 §2.4~2.5, openapi, requirements ADDRESS 행에 반영
- [x] `Address` 엔티티(`addressNum` PK, `@ManyToOne(fetch = LAZY) User`, `address`) + `AddressRepository`(사용자별 목록 파생 쿼리)
- [x] `AddressRegisterRequest`/`AddressResponse` DTO, `AddressService`(JWT `uid`로 본인 배송지만 등록·조회), `AddressController`(`@AuthenticationPrincipal Long uid`)
- [x] 학습 포인트: 연관관계의 주인(외래키 쪽), 지연 로딩, 목록 조회의 N+1 확인
- [x] 테스트(AI 작성): 서비스 단위 + 통합(등록 201, 검증 400, 토큰 없음 401, **다른 사용자의 배송지가 보이지 않음**)
- (결과) `Address`/`AddressRepository`(`findAllByUserUidOrderByAddressNumAsc`)/`AddressService`/`AddressController`(`@AuthenticationPrincipal Long uid`), `UnauthorizedException`(토큰은 유효하나 사용자가 없을 때 401). 테스트 13개(서비스 4·통합 9, 사용자 격리·정렬·경계값 포함), 변이 확인 완료. 파생 쿼리 이름이 길어지면 `@Query`, 동적 조건이 생기는 S5에서 QueryDSL 도입 여부 검토(Boot 4/Hibernate 7 호환성 먼저 확인).

### S4. Seller / Product — 1:0..1, M:N 학습 — 완료 (2026-10-27, PR #3)
- [x] (시작 전 결정, 2026-10-19) **역할은 DB(`USER.role`: `USER`/`SELLER`)가 기준이고 로그인 시 JWT의 `role` 클레임에 담는다**(요청마다 DB 조회 없음 → S8 커넥션 풀 측정 오염 방지, 판매자 등록 후 **재로그인 필요**를 명세에 명시). 판매자 전용 API는 시큐리티 권한(`hasRole('SELLER')`)으로 막고 `AccessDeniedHandler`로 403 `FORBIDDEN_ACCESS`를 `ApiResponse`로 응답 / 판매자 등록 응답에서 `uid` 제거 / 검증 가정값: `businessNum` `123-45-67890` 형식, `storeName` 필수·100자, 상품 `name` 필수·100자, `category` 필수(`ALBUM`/`GOODS`), `basePrice` 1 이상, `description` 선택·1000자 / 새 에러 코드 `ALREADY_SELLER`(409), `DUPLICATE_BUSINESS_NUM`(409) / `PRODUCT_SELLER`는 대리 키 `id` + `(sid, pid)` UNIQUE / 상품 조회 API는 S4 필수 범위 아님(S5 공동구매 조회에 포함) / 상품 등록은 신규 상품 + 요청자 매핑만. **기존 상품을 다른 판매자가 취급 목록에 추가하는 API는 시간이 남으면 구현**(같은 모델을 A·B 유통사가 각각 파는 의도, 구현 전까지는 같은 상품을 각자 등록하면 중복 상품이 생김) → 명세 §2.2~2.3·§3.1·§6, openapi, requirements에 반영
- [x] `Role` enum + `User.role` 컬럼(기본 `USER`), 로그인 시 토큰에 `role` 클레임 추가(`JwtTokenProvider`), `JwtAuthenticationFilter`가 클레임을 권한(`ROLE_*`)으로 설정
- [x] `AccessDeniedHandler`(403 `FORBIDDEN_ACCESS` + `ApiResponse`)와 `SecurityConfig`의 경로별 권한(`/api/v1/products` 등은 `SELLER`)
- [x] `Seller`(`@OneToOne User`, UNIQUE 외래키) + `SellerRepository` + 판매자 등록 서비스·API(`POST /api/v1/users/sellers`, 등록 시 `role`을 `SELLER`로 변경)
- [x] `Product`(+`ProductCategory` enum, `@Enumerated(STRING)`), `ProductSeller`(중간 엔티티) + 상품 등록 서비스·API(`POST /api/v1/products`, 상품과 취급 관계를 한 트랜잭션으로 저장)
- [x] 테스트(AI 작성): 서비스 단위 + 통합(판매자 등록 201/409/400, 재로그인 전 토큰은 `USER`라 상품 등록 403, 재로그인 후 201, 비판매자 403, 취급 관계 저장)
- [ ] (선택, 시간 남으면) 기존 상품을 내 취급 목록에 추가하는 API(`POST /api/v1/products/{pid}/sellers`, 404 `RESOURCE_NOT_FOUND`, 이미 취급 중이면 409 새 코드 필요) + 상품 조회 API
- (주의) 개발용 MySQL의 `users` 테이블에 `role` 컬럼을 NOT NULL로 추가하면 기존 행(`ddl-auto: update`)이 문제될 수 있음 → 개발 DB 데이터는 테스트용이라 컨테이너 볼륨을 초기화하거나 기존 행에 `USER`를 채움(Flyway 도입 전의 한계)
- (결과) `Role`/`User.role`/`becomeSeller()`, JWT `role` 클레임(없거나 모르는 값이면 `validateToken`이 false → 401), 필터의 `ROLE_*` 권한, `JwtAccessDeniedHandler`, `SecurityConfig`의 `/api/v1/products` `SELLER` 규칙, `Seller`(`@OneToOne`, `uid`·`businessNum` UNIQUE)·판매자 등록 API(`existsByUserUid`·`existsByBusinessNum` 확인 + 유일 제약 위반 변환), `Product`/`ProductCategory`/`ProductSeller`(`(sid, pid)` UNIQUE)·상품 등록 API(상품과 취급 관계 한 트랜잭션, 서비스에서 `Seller` 없으면 403 이중 방어). 테스트 다수(변이 확인 포함). 학습: 엔티티 생성자 규칙(`protected` 기본 생성자 vs `private`+`@Builder`), `unique`가 필요한 이유(동시 요청의 마지막 방어선), 요청 DTO는 필드가 아니라 메서드 파라미터

### S5. GroupBuying — 비즈니스 메서드 + 상태 머신 (브랜치 `feature/s5-groupbuying`, 2단계로 진행)
- [x] (시작 전 결정, 2026-10-27) **`status`는 조회 시 현재 시각·재고로 계산한 유효 상태로 응답**(`ENDED` > `SOLD_OUT` > `UPCOMING` > `ONGOING`), 컬럼은 ERD대로 유지 / **`discountRate`는 요청에서 받지 않고 서버가 `(기본가-할인가)/기본가×100`을 소수 첫째 자리로 반올림해 계산·저장**(미결 ③ 해결) / 목록 `status` 필터에 `SOLD_OUT` 추가 / 개설은 `SELLER`만, **자신이 취급하는 상품**만(아니면 403, 없는 `pid`는 404) / 검증(가정값, 9가 반복되는 자릿수 상한 규칙: 코드는 `9_999_999`처럼 밑줄 표기): `round` 1~99, `qtyLimited` 1~99,999, `priceGroupbuying`·`basePrice` 1~9,999,999(금액 상한 통일), 할인가 ≤ 기본가, `startAt` < `endAt`, `endAt`은 현재 이후, 실패는 400 `INVALID_INPUT`(`INVALID_PERIOD`는 주문용) / `(sid, pid, round)` UNIQUE → 409 `DUPLICATE_ROUND` / 목록·상세는 로그인 사용자 모두 / 목록 `size` 기본 20·최대 100, 정렬 `startAt` 내림차순 / `remainingQty`는 응답 시 계산 / **QueryDSL 미도입**(상태 조건 하나뿐, 파생 쿼리/`@Query` + `fetch join`) → 명세 §3.2~3.4·§6, openapi, requirements에 반영
- **S5-a**
  - [x] `GroupBuyingStatus` enum, `GroupBuying` 엔티티(`sid`/`pid` `@ManyToOne` LAZY, `qtyLimited`·`qtySold`, 기간, 가격, 할인율, `status`) + 도메인 메서드(유효 상태 계산, 재고 남음 확인 등), `(sid, pid, round)` UNIQUE
  - [x] `GroupBuyingRepository`, 개설 서비스·API(`POST /api/v1/groupbuyings`, `SELLER` 권한 규칙, `DUPLICATE_ROUND` 예외)
  - [x] 상세 조회 서비스·API(`GET /api/v1/groupbuyings/{gid}`, 상품·판매자 중첩 응답)
- **S5-b**
  - (결정, 2026-10-30) 상태 필터는 **상태별 조건을 쿼리로 표현**(`@Query` JPQL, `now`를 파라미터로: `UPCOMING`=`now<startAt`+재고 있음(판정 순서와 일치, 2026-10-30 A안 확정), `ONGOING`=`startAt≤now<endAt`+재고 있음, `SOLD_OUT`=`now<endAt`+재고 없음, `ENDED`=`now≥endAt`) / N+1은 **`join fetch`(product, seller)**로 해결 / 카운트 쿼리는 `countQuery`로 분리 / 응답은 `GroupBuyingListItemResponse` + 공용 `PageResponse<T>`(`common/response`) / 쿼리 수 테스트(hibernate 통계). `SOLD_OUT`은 결제 만료로 재고가 복구되면 `ONGOING`으로 돌아갈 수 있어 `ENDED`와 구분 유지
  - [x] `PageResponse<T>`(공용), `GroupBuyingListItemResponse`
  - [x] `GroupBuyingRepository`의 상태별 조회 쿼리(`join fetch` + `countQuery`)
  - [x] 목록 서비스·컨트롤러(`status`/`page`/`size` 검증, `size` 최대 100, 정렬 `startAt` 내림차순)
  - [x] 테스트(AI 작성): 상태 계산(경계 시각), 개설 검증·권한·중복, 목록 페이징·필터·N+1(쿼리 수), 상세 404
- (결과, 2026-11-01, PR #4 squash `a4201d8`) `GroupBuying`(유효 상태 계산·`remainingQty`)·개설/상세/목록 API, 상태별 `@Query` 5개(`join fetch`+`countQuery`), `PageResponse<T>`, 타입 불일치 400 핸들러. 테스트 도메인 10·서비스 12·통합 21·저장소 5 + 권한 규칙, 변이 확인 완료. 학습: 람다·스트림(`docs/study/lambda_stream.md`), JPQL, 경계값 테스트.
- (알려진 한계) 개설 시 `existsById`+`findById` 이중 조회 잔존(선택 정리), (해결됨) CI 액션 v5 상향(PR #5), 통합 테스트 DB는 Testcontainers MySQL로 전환(PR #6)

### S6. Order — 주문 생성 happy path (락/동시성 제외)
- [x] (PR #7, 2026-11-02) `Order` + `OrderStatus`, `POST /api/v1/orders`, 재고 선차감(`reserveStock`/`releaseStock`), 1인당 1개, 진행 중 주문 반환(200)
- [ ] 조회: 내 주문 목록 §4.2, 상세 §4.4(본인만). **§4.3 관리자 조회는 `ADMIN` 역할 도입 시 구현 예정**(현재 범위 아님, 2026-11-02 결정) / 목록 `createdAt` 내림차순·size 기본 20·최대 100 / 타인 주문 상세는 403 `FORBIDDEN_ACCESS`
- [x] S6-c 취소·만료 (브랜치 `feature/s6-order-cancel`, 결정 2026-11-03): `orders.cancelled_at` 컬럼 추가(Flyway `V2__add_orders_cancelled_at.sql`, NULL 허용) / 취소 API `POST /api/v1/orders/{oid}/cancel`: 본인 주문만, `ORDER_CREATED`만 가능, 그 외는 409 `ALREADY_PROCESSED_ORDER`, 취소 + 재고 복구(`releaseStock`)는 한 트랜잭션 / 만료는 `@Scheduled` 배치(가정값 1분 간격)가 `ORDER_CREATED`이고 `expires_at`이 지난 주문을 같은 규칙으로 취소 / 동시 취소·만료의 이중 복구는 상태 확인으로만 막고 락은 S8
  - [x] S6-c-1: `V2__add_orders_cancelled_at.sql`, `Order.cancelOrder(now)` 도메인 메서드 + 테스트
  - [x] S6-c-2: 취소 API(서비스·컨트롤러) + 테스트
  - [x] S6-c-3: 만료 배치(`OrderExpirationScheduler` `@Scheduled(fixedDelay)` + `OrderService.cancelExpiredOrders(now)`), 설정 `order.expiration.enabled`/`interval-ms`(테스트는 끔) + 테스트
  - (알려진 한계) 만료 배치는 목록 전체를 한 트랜잭션으로 처리해 한 건이 실패하면 전체가 롤백되고 다음 주기에 재시도된다. 서버가 여러 대이거나 사용자 취소와 겹치면 같은 주문을 동시에 처리할 수 있어 재고가 이중 복구될 수 있다 → S8(락)에서 정리

### S7. Payment — 결제 승인
- 결정 (2026-11-04, 브랜치 `feature/s7-payment`): 승인 응답은 새 결제 `201`, 이미 성공한 결제가 있으면 기존 결과 `200`(멱등) / 요청·응답 모두 `pgProvider`로 통일(허용값 `LOSS_PAYMENTS`, `CACAO_PAY`), 컬럼 `pg_provider` / 확인 순서: 주문 404 → 본인 403 → 성공 결제 있으면 200 → 상태 `ORDER_CREATED` 아니면 409 → 만료(`now ≥ expiresAt`) 400 `ORDER_EXPIRED` → 금액 불일치 400 `PAYMENT_AMOUNT_MISMATCH` → `PENDING` 저장 후 PG 호출 / PG 실패·타임아웃이면 결제 `FAILED` 기록 + 주문 취소·재고 복구 후 502 `PG_SERVICE_UNAVAILABLE`(실패 기록·보상은 롤백되지 않게 커밋) / 결제 조회는 본인 것만(403/404), `FAILED` 결제도 조회 / PG는 `PaymentGateway` 인터페이스 + 가짜 구현 / Flyway `V3__create_payment.sql`, 주문당 결제 시도는 여러 건 가능(유니크 없음, 성공은 서비스에서 한 건만)
  - [x] S7-a: `V3` 마이그레이션, `Payment`·`PaymentStatus`·`PgProvider`, `Order.completePayment()` 도메인 메서드 + 테스트
  - [x] S7-b: `PaymentGateway` + 가짜 구현, `PaymentService.requestPayment`(확인 순서, 성공·실패 보상), 결제 승인 API + 테스트
  - [x] S7-c: 결제 조회 API(본인만) + 테스트
  - (알려진 한계, S8에서 관측·해결) 같은 주문 동시 결제 요청 시 이중 승인·`Optional` 단건 조회 예외 위험 / 결제와 만료 배치·사용자 취소의 경합 / PG 호출이 DB 트랜잭션 안에서 일어나 커넥션을 점유 / 결제 만료 경계(`now == expiresAt`)는 서비스가 실제 시계를 써서 정각 테스트 불가
  - (완료, 2026-11-09) PR #12로 S7 전체 병합(테스트 296개). CI가 외부 서버 문제(Gradle 배포판 타임아웃·504, Maven Central 429)로 재실행됐고, `gradle-wrapper.properties`의 `networkTimeout`을 10초에서 60초로 올림

### 공통 리팩터링 (완료, 2026-11-09, PR #13)
- 에러별 예외 클래스 15개를 제거하고 **`throw new BusinessException(ErrorCode.X)`로 통일**한다. 새 에러는 `ErrorCode`에 값만 추가한다(클래스를 만들지 않는다). `orElseThrow(() -> new BusinessException(ErrorCode.X))`처럼 람다로 쓴다. 테스트는 `.isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.X)`로 검증한다
- 예외: **`PgServiceUnavailableException`은 유지**한다. `@Transactional(noRollbackFor = ...)`는 예외 클래스로만 지정할 수 있고 `catch`도 클래스로 구분하므로, 처리 방식이 다른 예외만 클래스로 둔다(`noRollbackFor`를 `BusinessException`으로 넓히면 모든 비즈니스 예외가 롤백되지 않아 안 됨). PG 호출을 트랜잭션 밖으로 빼는 구조 개선(`REQUIRES_NEW` 등)은 S8에서 검토
- 컨트롤러는 모두 `ResponseEntity.status(상태).body(ApiResponse.ok(...))`로 통일(201/200 분기는 `HttpStatus status = ... ? CREATED : OK`)
- (보류) `BaseEntity`: 시각을 엔티티 안에서 `now()`로 만들지 않고 인자로 받는 규칙 때문에 이득이 작아 S8 이후 재검토
- (프로젝트 마지막 커밋) 서식만 바뀐 `GroupBuying.java`·`GroupBuyingResponse.java` 변경은 `git stash`(`final-chore-format`)에 보관 중. 마지막에 `chore: doc/code format`으로 커밋
### S8. 동시성 트러블슈팅 (기존 Phase 3 STEP 1~3 계획 재사용)
- [x] 락 없이 100 스레드 동시 주문 테스트 → 오버셀 직접 관측 (2026-11-09: 재고 10에 주문 20~21건·`qtySold` 8~10·교착 79~80건, `OrderConcurrencyTest`, 기록: `docs/troubleshooting/level_1.md` Case 1)
- 측정값은 `docs/metrics.md`에 실측만 기록한다(예측·추정 금지, 전/후는 같은 조건)
- [ ] (S7에서 이월) 같은 주문의 동시 결제 요청(이중 승인, `Optional` 단건 조회 예외), 결제와 만료 배치·사용자 취소의 경합, PG 호출이 DB 트랜잭션 안에서 커넥션을 점유하는 문제를 재현하고 해결(PG 호출을 트랜잭션 밖으로 분리하는 구조 포함)
- [ ] `@Lock(PESSIMISTIC_WRITE)` 도입 후 재검증, k6 1,000~2,000건 부하, HikariCP 병목 관측 (2026-11-09 k6 1차: 재고 100에 1,000명 동시 주문, 락 없음 201 약 199건·5xx 약 80% → 락 후 201 100·409 900·5xx 0, p95 2,440→2,973ms. HikariCP 풀 5~100·Tomcat 스레드 50~400 관측 완료: 지연 변화 없음, 병목은 재고 행 락 직렬화(락 대기 = 풀 − 1). 2026-11-10 추가: 같은 사용자 동시 중복 주문 결함 발견·수정(사용자 락), 재고를 증감 UPDATE로 통일(같은 세션 비교: p95 3,590→2,574ms 약 -28%, 1,000건 완료 4,072→2,805ms 약 -31%, 락 대기 줄 길이는 동일). 2026-11-11 추가: PG 호출을 트랜잭션 밖으로 분리(`PENDING`을 "결제 진행 중" 표시로 사용, `PAYMENT_IN_PROGRESS` 409) + **OSIV 끄기**(둘 다 해야 효과: PG 1초·결제 200명 동시에서 결제 중앙값 11,039→1,449ms, 같은 시간대 일반 조회 중앙값 약 10초→22ms). 남음: 필요하면 Redis 선점, 혼합·지속 부하. (2026-11-13 추가: 만료 배치를 100건 묶음 처리로 변경 — 500건 중앙값 5,476→725ms 약 7.5배, 시간 대부분은 SQL 왕복(커밋 flush는 약 15%), 변이 16개 중 15개 검출. 기록: Case 11. 2026-11-13 추가: 묶음 크기 25/100/400 비교 — 무경합 처리는 400이 100보다 약 10% 빠르나 사용자 취소 최악 대기는 400이 약 300ms로 100의 약 70ms보다 훨씬 커서 100 유지. 기록: Case 12. 2026-11-13 추가: 혼합·지속 부하(5분 2회) — 응답 시간 악화·오류·교착 없음, 재고·결제 정합성 유지, 3배 부하에서 목록 때문에 포화(목록을 빼면 정상 복귀), WSL 시스템 시계가 약 32초마다 점프(멈춤이 아니라 NTP 데몬과 호스트 동기화 충돌, 데몬 중지 후 +1.2~1.5초로 감소)해 k6 p99·최대는 오염 → 데몬 중지 후 재측정에서 최대 5~6.9초 → 0.2~1.5초로 감소. 로컬은 p50·p95·정합성 기준, 정밀한 꼬리 지연(p99·최대)은 AWS에서. 기록: Case 13. 2026-11-14 추가: 목록만 도착률을 올려 재니 건수 쿼리를 상수로 바꾸면 요청당 읽는 행이 약 41배 줄고 140/s에서도 포화가 없음 — 포화 원인은 건수 쿼리 O(N). 다음: 건수 TTL 캐시 구현·전후 비교. 기록: Case 14) 기록: `docs/troubleshooting/level_1.md` Case 4) (2026-11-09 진행: 주문 생성에 `PESSIMISTIC_WRITE` 적용·재검증 완료 — 재고 10/100명에서 주문 10·`qtySold` 10·교착 0, 6회. 2026-11-09 추가: 사용자 취소·만료 배치까지 잠금 적용(주문 → 공동구매 순서, 만료 배치는 건별 트랜잭션, 대가로 500건 처리 약 12배 느려짐). 2026-11-09 추가: 결제·PG 보상 경로까지 잠금 적용(같은 주문 동시 결제 PG 호출 10~19번에서 1번으로, 결제와 취소 모순 5~8건에서 0건). 남음: PG 호출을 트랜잭션 밖으로 분리, 배치 처리량 개선 측정, k6, HikariCP)
- [ ] 원자적 쿼리 / Redis 분산락 비교 후 리포트 작성 (`docs/troubleshooting/level_1.md`)
- [x] **목록 API 대량 데이터 부하 측정 (2026-11-12, 50만 건):** 인덱스 없는 현재 구조는 모든 목록·건수 쿼리가 전체 스캔 + 파일 정렬이라 데이터에 선형으로 느려지고(ENDED page 1000 중앙값 16.5초, page 5000 47초), 인덱스만 추가해서는 안 빨라지며, **지연 조인 + 덮는 인덱스**가 깊은 offset을 15~23배 줄임(DB 수준). keyset은 필터가 없을 때만 우월. 상세는 `docs/troubleshooting/level_1.md` Case 9. **적용·검증 완료 (2026-11-12, 커밋 `fe2ab08`):** Flyway `V4`(덮는 인덱스) + 목록을 id 조회 → join fetch 두 단계로 변경. API 수준 전후: ENDED page 1000 43,594→97ms, 전체 page 10000 5,769→96ms, 정렬 임시 파일 +296k→+8, 재고 갱신 2만 번 쓰기 비용 차이 없음(3.12 vs 3.16초). 상세 Case 10. **남음:** 건수 쿼리 O(N)(다음 병목 후보), 커서 전환은 보류. 리뷰 메모: 서비스의 `gb == null` 검사 반복문은 항상 거짓인 죽은 코드(삭제하거나 `gbByGid.get(gid)` null 검사로 교체).
- [x] **목록 건수 5초 로컬 TTL 캐시 (2026-11-15):** id 조회는 `List<Long>`, 건수는 별도 쿼리 + `GroupBuyingCountCache`(상태별 `ConcurrentHashMap`, `compute` 안 재확인으로 만료 순간에도 건수 쿼리 1번). `totalElements`는 최대 5초(`groupbuying.list.count-ttl-ms`, 테스트 0) 오래될 수 있음(API 명세 §3.3 기록). 20만 건·목록만 20→140/s 같은 jar 2회씩: 기준 140/s 포화(중앙값 590~1,243ms, 누락 241~458) → 캐시 5~6ms·누락 0, 요청당 읽는 행 약 13.4만 → 약 6.3천(약 21배). 상세 level_1.md Case 15, metrics.md. 다음: AWS 배포 + 2대 측정(앱별 캐시 불일치 확인)
- [ ] (2026-11-02 기록) 목록 API 성능 측정 후 페이징 방식 결정: 대량 데이터(수십만~수백만 건)로 offset 페이징(깊은 페이지 `OFFSET`, `COUNT(*)` 비용, 실행 계획)을 k6로 측정 → 근거가 있으면 커서 방식(`(created_at, oid)` 기준)으로 전환하고 전/후 비교. 커서 전환은 응답의 `pageNumber`/`totalElements`가 사라져 API 명세·openapi·공동구매 목록(S5)까지 바뀌므로 S7 이후 별도 작업으로 한다. 필요한 인덱스는 Flyway `V4__...sql`로 추가(`V1`~`V3`은 사용 중). QueryDSL은 커서·동적 필터 조합이 필요해질 때 Boot 4(Hibernate 7) 호환성을 먼저 확인하고 도입 여부 결정(현재는 JPQL `@Query`로 충분)

### 개발 도구 메모: 코드 지도 (repomix)
- 생성 명령: `npx repomix --include "src/main/**" -o PROJECT_MAP.md` (생성 파일이라 `.gitignore`에 있고 커밋하지 않는다. 코드가 바뀌면 낡으므로 필요할 때 다시 만든다)
- `--compress`는 쓰지 않는다: 함수 본문과 함께 **어노테이션이 모두 사라져** 엔드포인트 경로(`@PostMapping`/`@GetMapping`), 트랜잭션 규칙(`noRollbackFor`), `@Query`를 지도에서 알 수 없다(2026-11-09 측정: 원본 27,618 토큰, 압축 18,208 토큰, 약 34% 감소, 어노테이션 보존 0)
- `src/main` 전체가 약 2.8만 토큰이라 이 규모에서는 토큰 절감 효과가 작다. 문서(`docs/`, `brain/`)까지 넣으면 지도가 오히려 커지므로 코드만 `--include`로 좁힌다

---

## ⚠️ Known Issues / Risk Items
- **(미결 문서 이슈, 해당 슬라이스 전에 결정):** ① (해결됨, 2026-11-04: 새 결제 `201`·이미 성공한 결제 `200`, §5.1 반영) ② (해결됨, 2026-11-04: 요청·응답 모두 `pgProvider`로 통일) ID/필드 표기 혼재(`paymentId` vs `oid`) ③ (해결됨, 2026-10-27: 서버가 계산해 저장) `discountRate`는 기본가·할인가로 계산 가능한 파생값 ④ (해결됨, 2026-11-01: S6은 진행 중 주문이 있으면 기존 주문을 200으로 반환, 동시 요청 보호는 S8) ⑤ 비밀번호 등급(`WEAK`/`RECOMMENDED`)을 응답에 노출할지 여부 ⑥ 명세 §2.1의 `email` 100자·`name` 50자 상한, §2.4의 `address` 255자 상한은 가정값
- **(해결됨, 2026-11-01, PR #6) 통합 테스트 DB:** H2에서 MySQL 8.0 Testcontainers로 전환(`MySqlTestContainerConfig`, `@ServiceConnection`, H2 의존성 제거). 로컬 테스트에는 Docker 실행이 필요하다. 락·격리 수준·제약 동작이 H2와 달라서 전환했다. CI(GitHub Actions 리눅스 러너)는 Docker를 제공하므로 워크플로는 거의 그대로 유지된다.
- **(해결됨, 2026-11-02) 스키마 관리 Flyway 전환:** `ddl-auto: update` 대신 `src/main/resources/db/migration/V*.sql`을 순서대로 적용한다(`V1__init_schema.sql` = S6-a까지의 엔티티와 같은 스냅샷, 제약 이름은 읽을 수 있게 정리). Hibernate는 `ddl-auto: validate`(운영·테스트 모두)로 엔티티와 테이블이 다르면 기동 시 실패한다. 적용된 마이그레이션 파일을 고치면 체크섬 불일치로 앱이 기동하지 않으므로 **한 번 적용된 V 파일은 절대 수정하지 말고 새 번호 파일을 추가한다**(예: S8의 `orders` 인덱스는 `V2__...sql`). 엔티티를 바꾸면 같은 PR에 마이그레이션 파일을 함께 넣는다.
  - 한계: `validate`는 누락된 테이블·컬럼은 잡지만 `INT`↔`BIGINT`, `ENUM`↔`VARCHAR` 같은 호환 타입 차이는 통과시킨다(변이 확인으로 확인함). V1은 Hibernate가 MySQL에 만든 DDL과 대조해 작성했다.
  - 개발 DB 초기화(기존 `ddl-auto: update`로 만든 테이블과 섞이지 않게, 개발 데이터는 삭제됨): `docker compose down -v` 후 `docker compose up -d mysql`. 이때 `.env`의 `DB_PASSWORD`로 DB 사용자가 새로 만들어진다.
- **(알려진 한계) 검증 실패 응답에 필드별 상세 없음:** `INVALID_INPUT`의 `message`가 고정 문구라 어느 필드가 왜 틀렸는지 응답으로 알 수 없다. 명세상 `code`/`message`만 정의되어 있어 현재는 명세대로 동작하며, 프론트 연동 시 필요하면 필드 오류 목록을 추가한다.
- **(해결됨, 2026-10-15) 인증 실패 시 403:** `JwtAuthenticationEntryPoint`로 401 `UNAUTHORIZED` + `ApiResponse`로 통일. 권한 부족(403) 처리는 역할이 생기는 S4에서 `AccessDeniedHandler`로 추가한다.
- **(작업 방식, 2026-10-14) Git 흐름:** 슬라이스당 기능 브랜치(`feature/s3-address` 등) → PR → CI 통과 확인 → squash 병합. CI 결과는 `gh run list --commit <SHA>`로 확인하고, 푸시 전 `git show :<파일>`로 스테이징 내용이 비어 있지 않은지 점검한다. 테스트 코드는 AI가 작성한다(2026-10-13).
- **(해결됨, 2026-11-02) 개발용 DB 비밀번호:** `application.yml`은 `${DB_USERNAME:appuser}`, `${DB_PASSWORD}`(기본값 없음)로, `docker-compose.yml`은 `.env`의 `DB_PASSWORD`·`MYSQL_ROOT_PASSWORD`(없으면 compose 실행 실패)로 바꿨다. 루트의 `.env`는 `spring.config.import`로 앱이 직접 읽는다(`.env.example` 참고). 이미 만들어진 MySQL 볼륨의 비밀번호는 환경변수를 바꿔도 안 바뀌므로 기존 값을 `.env`에 그대로 넣거나 볼륨을 초기화한다. **저장소를 Public으로 전환하기 전에는 커밋 작성자 이메일 공개 여부와 `HomeController`·swagger 노출도 확인할 것.**
- **(해결됨, 2026-11-02) springdoc 키 오타:** `spring doc:` → `springdoc:` (36602ec에서 생긴 오타). `/api-docs`가 다시 열리고 SecurityConfig의 허용 경로와 맞는다.
- **(작업 습관) 푸시 전 커밋 내용 확인:** `git status`의 `AM`/`MM`(스테이징과 작업본이 다름) 표시를 확인하고, 푸시 전에 `git show HEAD:<파일>`로 실제 커밋된 내용을 본다. (CI 파일이 빈 상태로 올라가 0초 만에 실패한 적 있음, 2026-10-10)
- **(알려진 한계, 2026-10-27) 판매자 등록의 동시 요청 에러 코드:** 같은 사용자의 더블 클릭 등 동시 요청에서는 `existsBy...` 확인을 둘 다 통과한 뒤 DB 유일 제약이 막는데, 이때 `SellerService`의 `catch`가 원인(`uid` vs `businessNum`)을 구분하지 않고 `DUPLICATE_BUSINESS_NUM`(409)으로 응답한다. 클라이언트에 주는 신호(409 충돌)는 같아 영향은 작음. 개선 후보: `catch`에서 원인을 로그로 남기기, S8에서 락을 배운 뒤 사용자 행 락으로 정리.
- **(해결됨, 2026-09-30) springdoc 버전:** Boot 4.0.6에 맞춰 2.6.0 → 3.1.1로 상향, `bootRun`에서 `/api-docs` 200 응답 확인.
- **(정리 필요) 중복 스킬 디렉터리:** `.agent/`와 `.agents/` 양쪽에 동일한 `session-bootstrap`이 존재. 사용하는 쪽 하나만 남길지 결정 필요.
- **(해결됨, 2026-09-30) Docker 3306 포트 충돌:** `ports are not available: exposing port TCP 0.0.0.0:3306 ... 500` 에러의 실제 원인은 Windows 로컬 `MySQL80` 서비스(mysqld)의 3306 점유. Docker Desktop 재시작으로는 해결되지 않음. 진단: `Get-NetTCPConnection -LocalPort 3306`.

- [x] **AWS 배포·측정 (2026-11-15):** 무료 플랜(크레딧 $100, 2027-05-15 만료), 리전 `ap-southeast-2` 고정, 관리형 역할 + `aws login`(키 없음), SSM 접속(SSH 없음), 보안 그룹 4개(부하→ALB→앱→DB), 앱 EC2 `t3.small` 2대 + RDS MySQL 8.4 `db.t3.micro` + 내부 ALB + 부하 발생기. 결과: 포화 도착률 TTL 0 30~40/s → 캐시 200~300/s, 앱 2대는 DB가 천장이라 처리량이 크게 늘지 않음(DB CPU 91%), 서버별 캐시 불일치 약 2.7초. 상세 level_1.md Case 16, docs/aws_notes.md. **리소스는 아직 삭제하지 않음(정리 전 비용 발생 중)**
- [x] **모니터링 (2026-11-17):** Spring Boot 4.0.6 → 4.0.9(jackson-databind CVE-2026-54512/54513/68497 해소, 스캐너에서 Jackson 항목 사라짐 확인), Actuator(`health` 공개, `metrics` 로그인 필요), `ActuatorEndpointTest`, 부하 중 지표 수집 `load-tests/sample_metrics.py`(풀 대기·톰캣 스레드·CPU·초당 요청). 검증 중 벽시계 점프(수집 시간 열이 되돌아감)와 자기 조회 집계를 발견해 단조 시계·`uri` 필터로 수정. 다음: 요청당 DB 작업 분해(깊은 offset 대 드문 상태 필터) → 결과로 커서 or 마지막 chore 커밋
- [x] **목록 DB 작업 줄이기 (2026-11-17):** Case 17 분해 측정(요청당 약 4,300행의 87%가 정렬 앞 활성 행 건너뛰기) → SOLD_OUT 생성열+복합 인덱스(V5, 6,047→19행), ENDED를 endAt 내림차순으로 변경(V6 인덱스, 요구사항 변경, 20,019→19행). 가중 평균 약 4,300 → 약 500행(계산). 남은 비용의 약 96%가 offset 깊이 비례 → 다음: 커서(keyset) 엔드포인트 추가(기존 offset API 유지), 200만 건 확장 측정, 앱 수준(k6) 확인
- [x] **커서(keyset) API (2026-11-19):** `GET /api/v1/groupbuyings/feed`(cursor·size·status, 응답 content·nextCursor·hasNext), 기존 offset API 유지, 명세 §3.3-1·openapi 반영, 전체 테스트 통과. DB 읽은 행은 깊이와 무관(약 20~38행, Case 17 후속 3). 다음: 스크롤 세션 k6 측정(offset 대 커서), 200만 건 확대 측정, (선택) 시연 페이지
- [x] **측정 환경 조치 (2026-11-19):** WSL의 `systemd-timesyncd`를 사용자가 `sudo systemctl disable`로 영구 비활성화. 측정 전에는 `systemctl is-active`로 `inactive` 확인만 한다(Case 13, `docs/study/k6_guide.md` §8).
- [x] **스크롤 세션 측정 (2026-11-19):** offset 대 cursor를 같은 jar로 번갈아 2회씩(20만 건, ≤40세션/s). 요청당 DB 읽은 행 약 1,010 → 약 46(22배)이지만 응답 시간·앱 지표는 구분 불가(DB가 병목이 아님). 포화 비교는 안 함. 다음: 더 높은 도착률 또는 약한 DB(AWS micro)에서 포화 지점 비교 여부 결정, 200만 건 확대 측정, (선택) 시연 페이지
- [x] **AWS 약한 DB 스크롤 세션 비교 (2026-11-19, 자동화):** `load-tests/aws/bench.py`로 만들기·측정·삭제를 자동화(약 $0.3, 삭제 확인 완료). db.t3.micro에서도 offset 대 cursor 응답 시간·DB CPU는 구분 불가, 요청당 읽은 행만 약 23배 차이(Case 18). 가설: 약 1천 행 인덱스 스캔은 CPU 영향이 작음. 성능으로 드러난 개선은 건수 캐시와 활성 행 건너뛰기 제거였음. 다음: (선택) 수천 페이지 깊이 실험, 시연 페이지, README·포트폴리오 정리, PR 병합(#26→#27→현재 브랜치), 마지막 서식 chore 커밋

- [x] **무한 스크롤 시연 페이지 (2026-11-19, PR #33·#34·#35):** Tailwind v4 + Preline 토큰, 커서 대 offset 토글, 시연용 시드(`seed_demo.sql`, utf8mb4 안내), 카드 대비 개선(`bg-surface`, `border-line-3`). 토큰은 메모리에만 두어 새로고침하면 다시 로그인(sessionStorage 전환은 사용자가 보류).
- [x] **수동 배포(CD) (2026-11-19, PR #36·#37·#39):** `deploy.yml`(S3 + SSM, 헬스체크 실패 시 롤백), `load-tests/aws/cd_env.py up|status|down`. 무료 플랜에서 OIDC가 SCP로 막혀 최소 권한 IAM 사용자 키를 썼고, 첫 배포 성공·롤백 시험 통과. 롤백 보강(PR #37)은 실행 시험을 하지 않음. 시험 리소스·키·Secrets는 모두 삭제하고 조회로 0을 확인.
- [x] **문서 정리 (2026-11-20):** 한 줄에 `~`가 둘 이상이면 취소선이 되는 문제를 en dash로 교체(PR #38), CD 구성·검증 문서(PR #39), 스터디 노트(`keyset_cursor.md`, `cd_aws.md`, `tool_map.md` 추가).
- [ ] **남은 일:** Redis 재고 선점 실험은 이 저장소를 포크해 별도로 진행(범위: 주문 생성 경로의 재고 선점만, 같은 1,000건 동시 요청으로 비교, "도입하지 않음"도 가능한 결과). 이 저장소는 마무리 상태. 다음 날 AWS 청구 화면에서 일별 비용이 0으로 떨어지는지 확인.
