# Current State

## 📌 Project Overview
- **Project Name:** 한정수량 공동구매 (Limited Group Buying) - 백엔드 포트폴리오
- **Goal:** 사전 엔지니어링 답안지(스포일러)를 배제하고, **요구사항 단계적 확장 → 문제 직접 관측 → 기술 선택지 가이드북 기반 최적 대안 결정 & 트러블슈팅** 축적형 기술 포트폴리오 구축.
- **Current Phase:** Phase 3 진입 완료 (Project Base & Entity/Repository 구축 완료 ➡️ Next: Phase 3 STEP 1 Baseline 비즈니스 로직 및 정합성 테스트 구현)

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
* **Main Database:** MySQL 8.0 (`mysql:8.0`, Port: 3306)
* **Local/Test DB:** H2 Database 2.x (In-Memory)
* **Cache & Lock:** Redis 7.x (`redis:7.2-alpine`, Port: 6379), Redisson 3.x
* **Load Testing & Observability:** k6 (`grafana/k6:latest`, `load-tests/`), CountDownLatch, Spring Boot Actuator, Micrometer/Prometheus
* **API Documentation:** OpenAPI 3.0.3 / Swagger UI (`docs/openapi.yaml`, `springdoc-openapi 2.6.0`)

---

## 🎯 Active Tasks & Milestones

### [완료된 마일스톤]
- [x] **Phase 0:** 포트폴리오 원칙 헌장 수립 ([docs/project_principles.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/project_principles.md))
- [x] **Phase 0:** 기술 선택지 & 트레이드오프 가이드북 수립 ([docs/technical_options_and_tradeoffs.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/technical_options_and_tradeoffs.md))
- [x] **Phase 0:** 순수 제품 요구사항 정의서 Pure PRD v1.0 ([docs/requirements_v0.1.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/requirements_v0.1.md))
- [x] **Phase 1:** 도메인 데이터 모델링 & Mermaid ERD & 데이터 사전 통합 ([docs/requirements_v0.1.md 7장](file:///c:/Users/JSH/Limited-Group-Buying/docs/requirements_v0.1.md#L182-L260))
- [x] **Phase 2:** RESTful API 규격 & DTO 명세서 ([docs/api_specification.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/api_specification.md)) & OpenAPI 3.0 스펙 ([docs/openapi.yaml](file:///c:/Users/JSH/Limited-Group-Buying/docs/openapi.yaml))
- [x] **Phase 3 세팅:** Spring Boot 4.0.6 + Java 21 LTS + Gradle 8.14 Wrapper 프로젝트 환경 구축 및 컴파일 검증 완료
- [x] **Phase 3 인프라:** Docker Compose (`MySQL 8.0`, `Redis 7.2`, `k6`), k6 테스트 시나리오 스크립트 작성 완료
- [x] **도메인 엔티티 & DAO 구축:** `User`, `Seller`, `Address`, `Product`, `ProductSeller`, `GroupBuying`, `Order`, `Payment` 엔티티 및 Repository 구현 완료

---

## 🚀 Next Actionable TODOs (다음 세션 작업 가이드)

### 0순위: 도메인 엔티티 & DAO/DTO 구조 및 제약조건 정합성 사전 검토 (Architecture & Constraint Review)
- [ ] **0-1. 엔티티 & DB 제약조건 검토:**
  - ERD([requirements_v0.1.md 7장](file:///c:/Users/JSH/Limited-Group-Buying/docs/requirements_v0.1.md#L182-L260))와 비교하여 테이블명, 컬럼명, 제약조건(Not Null, Unique, FK, Enum 문자열 매핑), 인덱스 설정이 요구사항에 부합하는지 꼼꼼히 점검.
- [ ] **0-2. DAO(Repository) & DTO 계층 분리 검토:**
  - 도메인 엔티티가 컨트롤러(API) 계층에 직접 노출되지 않도록 [docs/api_specification.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/api_specification.md)에 명세된 Request/Response DTO와의 분리 및 변환 로직 설계 점검.
- [ ] **0-3. 비즈니스 정책 및 라이프사이클 반영 검토:**
  - 5분 결제 유효시간(`expires_at`), 상태 불변성(`Rule-ORD-03`: `PAYMENT_COMPLETED` 확정 후 취소/대기 불가), 잔여 재고 계산(`qty_limited - qty_sold`) 로직이 엔티티/도메인 레벨에 완전하게 반영되었는지 검토.

### 1순위: Phase 3 STEP 1 (Baseline 재고 차감 비즈니스 로직 및 정합성 테스트)
- [ ] **1-1. 주문/재고 차감 서비스(`OrderService` / `GroupBuyingService`) 구현:**
  - 비관적 락(`@Lock(LockModeType.PESSIMISTIC_WRITE)`)을 활용하여 `GroupBuying` 엔티티를 조회하고 `qty_sold` 증가 및 `Order` 생성
  - 1인당 1개 구매 조건 검증
  - 예외 처리 (재고 부족 시 `OUT_OF_STOCK`, 판매 기간 외 주문 시 `INVALID_PERIOD`)
- [ ] **1-2. 주문 REST 컨트롤러(`OrderController`) 및 DTO 매핑 구현**
- [ ] **1-3. 멀티스레드 정합성 검증 테스트(`OrderConcurrencyTest.java`):**
  - `ExecutorService` & `CountDownLatch`(100개 스레드) 환경에서 한정 수량 100개 상품에 대해 100건 동시 요청 시 정확히 100건 성공 및 초과 판매 0건 증명

### 2순위: Phase 3 STEP 2 (대규모 부하 테스트 및 HikariCP 병목 관측)
- [ ] Docker Compose (`limited-gb-mysql`) 기동 후 k6 또는 JUnit으로 1,000~2,000건 동시 부하 인입
- [ ] 비관적 락 Row Lock 점유 시간 증가로 인한 HikariCP 커넥션 풀 대기열 병목, Latency 급증, TPS 저하 현상 로그 및 메트릭 계측

### 3순위: Phase 3 STEP 3 (원자적 쿼리 / Redis Fast-Fail 최적화 & 트러블슈팅 문서화)
- [ ] 단일 원자적 쿼리(`UPDATE ... WHERE qty_sold < qty_limited`)로 전환 후 TPS / Latency 비교
- [ ] 트러블슈팅 리포트 작성 (`docs/troubleshooting/level_1.md`)


---

## ⚠️ Known Issues / Risk Items
- None (모든 도메인 엔티티 및 빌드 세팅 정상 컴파일 완료, Git 커밋 동기화됨)
