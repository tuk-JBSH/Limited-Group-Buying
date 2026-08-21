# Brain History - Part 1

## 2026-08-10 14:24:01 KST
- **Action:** Project Bootstrapping & Requirements Definition (PRD v0.1)
- **Details:**
  - Auto-initialization of `brain/` memory architecture.
  - Formulated initial requirements specification focusing on core business flows vs. backend deep-dive validation goals for Limited Group Buying platform.
- **Tags:** `#init`, `#PRD`, `#requirements`

## 2026-08-10 21:26:12 KST
- **Action:** Add Project Principles & Technical Verification Goals Specs
- **Details:**
  - Established project development philosophy in `docs/project_principles.md`: Procedure-first approach (Domain -> ERD/Table -> API -> Step-by-step Assembly) instead of rapid MVP completion.
  - Detailed 9 backend verification scenarios in `docs/technical_verification_goals.md` (N+1, Index, Lock, Redis, Idempotency, Cache Stampede, Async Event, Circuit Breaker).
- **Tags:** `#principles`, `#verification_goals`, `#roadmap`

## 2026-08-10 21:32:40 KST
- **Action:** Re-align Project Framework to "Backend Portfolio Iterative Cycle"
- **Details:**
  - Shifted core mindset from pre-configured architecture to **Iterative Problem-Fix Cycles** (Stage-by-Stage Upgrade).
  - Explicitly defined Cycle 1 (1-item per buyer concurrency & over-selling observation) -> Cycle 2 (N-items expansion & quantity race) -> Cycle 3 (Query optimization & Index) -> Cycle 4 (Distributed Lock & Resilience).
  - Updated `docs/project_principles.md` & `docs/technical_verification_goals.md`.
- **Tags:** `#portfolio`, `#iterative_cycle`, `#troubleshooting_roadmap`

## 2026-08-10 21:34:25 KST
- **Action:** Synchronize All Project Artifacts Around "Principles Constitution v2.1"
- **Details:**
  - Standardized `docs/project_principles.md` to Portfolio Constitution v2.1: 4 Core Philosophy + 5-Step Lifecycle.
  - Re-aligned `docs/requirements_v0.1.md`, `docs/technical_verification_goals.md`, `brain/current_state.md`, and `implementation_plan.md` to strictly follow Principles v2.1.
- **Tags:** `#principles_v2.1`, `#synchronization`, `#portfolio_constitution`

## 2026-08-10 21:40:32 KST
- **Action:** Transition from Pre-Defined Issues to "Technical Options & Trade-offs Handbook"
- **Details:**
  - Removed spoiler-like outcome pre-definitions (`docs/technical_verification_goals.md`).
  - Created `docs/technical_options_and_tradeoffs.md`: A decision-making handbook specifying Option A, B, C... pros, cons, and dilemmas for Concurrency, Query Optimization, Caching, Idempotency, and Resilience.
  - Updated Principles Constitution to v3.0 & synchronized all brain/documentation files.
- **Tags:** `#options_handbook`, `#tradeoffs`, `#decision_tree`, `#principles_v3`

## 2026-08-10 21:47:11 KST
- **Action:** Refactor PRD Document (`docs/requirements_v0.1.md`) into Pure Product Specification (Pure PRD v1.0)
- **Details:**
  - Stripped all engineering solution spoilers, technical jargon, and predefined stack names (Redis, Kafka, Lock types, Saga Pattern, Idempotency-Key, Circuit Breaker, etc.) from the PRD document.
  - Re-focused PRD strictly on **Product Goals, Business Requirements, Functional Specs, Quality Level NFRs (0 Over-selling, Accuracy, Isolation), Business Constraints (State Machine, Immutability), and Business Exceptions**.
- **Tags:** `#pure_prd`, `#decoupling_engineering_solutions`, `#product_specification`

## 2026-08-10 21:57:15 KST
- **Action:** Enforce "Engineering Tone & Judgment Principles" across Brain Memory & Core Specifications
- **Details:**
  - Imprinted 2 core tone guidelines in `brain/current_state.md` & `docs/project_principles.md`:
    1) Use probabilistic/conditional phrasing (`~할 가능성이 높다`, `~한 상황에서 유효하다`, `~할 위험이 존재한다`) instead of absolute/exaggerated claims to prevent credibility loss.
    2) Always state trade-offs and prerequisites alongside any technological options.
  - Refined absolute expressions in `docs/requirements_v0.1.md` into sound engineering goals.
- **Tags:** `#tone_principles`, `#probabilistic_phrasing`, `#tradeoff_first`, `#credibility`

## 2026-08-21 17:35:40 KST
- **Action:** Integrate ERD Domain Schema into PRD & Unify Terminology Across Specifications
- **Details:**
  - Formally established Section 7 (Domain Model & ERD) in `docs/requirements_v0.1.md` with standard Mermaid ERD syntax.
  - Synchronized entity names (`USER`, `SELLER`, `PRODUCT`, `PRODUCT_SELLER`, `GROUPBUYING`, `ORDER`, `PAYMENT`, `ADDRESS`) and attribute names (`qty_limited`, `qty_sold`, `price_groupbuying`, `discount_rate`, `start_at`, `end_at`, `order_status`, `expires_at`, `txid` 등) across all PRD sections (1~6).
  - Added Data Dictionary & Naming Convention table mapping Korean business terms to ERD attributes.
- **Tags:** `#erd_sync`, `#domain_modeling`, `#terminology_unification`, `#phase1`

## 2026-08-21 17:38:30 KST
- **Action:** Complete Phase 2 REST API Specification & DTO Design
- **Details:**
  - Formulated `docs/api_specification.md` covering Auth/User/Seller, Product, GroupBuying, Order, and Payment endpoints.
  - Standardized RESTful URI principles: `GET /api/v1/orders` (Auth token-based user orders) and `GET /api/v1/users/{uid}/orders` (Admin/hierarchical user orders).
  - Defined standard ApiResponse envelope format, HTTP Status Code mapping, and custom business error codes (`OUT_OF_STOCK`, `INVALID_PERIOD`, `EXCEEDED_MAX_QUANTITY`, `ORDER_EXPIRED`, `ALREADY_PROCESSED_ORDER`, `PG_SERVICE_UNAVAILABLE`, `FORBIDDEN_ACCESS`).
  - Generated complete OpenAPI 3.0 / Swagger specification in `docs/openapi.yaml`.
- **Tags:** `#api_spec`, `#dto_design`, `#phase2`, `#restful_design`, `#openapi_swagger`

## 2026-08-21 17:53:20 KST
- **Action:** Initialize Git Repository & Create Root Commit
- **Details:**
  - Created standard `.gitignore` for Java/Gradle/IntelliJ.
  - Initialized Git repository and created root commit (`docs: establish project constitution, pure PRD, ERD, API spec, and OpenAPI 3.0`).
- **Tags:** `#git`, `#init`, `#commit`, `#milestone`

## 2026-08-21 18:06:30 KST
- **Action:** Enforce "Consensus & Verification First Rule" (사전 합의 및 임의 단정 금지 원칙 수립)
- **Details:**
  - Established workspace rule `.agents/rules/consensus_verification_rule.md` & `.agents/rules/engineering_tone_rules.md`.
  - Updated `docs/project_principles.md` (3대 판단 원칙으로 승격) 및 `brain/current_state.md`.
  - Corrected Spring Boot version to 4.0.0 as agreed with the user specification.
- **Tags:** `#rule`, `#consensus_first`, `#springboot_4`, `#constitution`

## 2026-08-21 18:18:15 KST
- **Action:** Enshrine Immutable Base Tech Stack & Version Specifications into Docs
- **Details:**
  - Added Section 4 "공식 기준 기술 스택 및 불변 버전 명세" to `docs/project_principles.md` with explicit versions: Java 21 LTS, Spring Boot 4.0.6, Spring Data JPA 4.x, Gradle 8.14, MySQL 8.0, Redis 7.x, OpenAPI 3.0.3, JUnit 5.
  - Linked baseline platform reference in `docs/technical_options_and_tradeoffs.md` and updated `build.gradle`.
- **Tags:** `#docs`, `#immutable_versions`, `#springboot_4_0_6`, `#project_constitution`

## 2026-08-21 18:27:45 KST
- **Action:** Add Docker, Redis, and Load Testing (k6) Infrastructure Specification
- **Details:**
  - Added Docker Engine 29.x, Redis 7.2-alpine, Redisson 3.x, k6 v0.50+, and Spring Actuator/Prometheus to `docs/project_principles.md` Section 4.
  - Created `docker-compose.yml` defining MySQL 8.0, Redis 7.x, and k6 container runners.
  - Created initial k6 concurrent load testing scenario in `load-tests/order_concurrency_test.js`.
- **Tags:** `#docker`, `#redis`, `#k6_loadtest`, `#infrastructure`, `#spec_update`

## 2026-08-21 18:29:10 KST
- **Action:** Complete Session Handover Summary & Next Milestone Actionable TODOs
- **Details:**
  - Compiled comprehensive project status, confirmed immutable tech stack (Spring Boot 4.0.6, Java 21 LTS, MySQL 8.0, Redis 7.x, Docker), and actionable Phase 3 STEP 1~3 roadmap in `brain/current_state.md`.
  - Added dedicated '0순위' Architecture & Constraint Review checklist (Entity/DB constraints, DAO/DTO separation, business lifecycle invariants) prior to STEP 1 execution.
- **Tags:** `#session_handover`, `#milestone_summary`, `#architecture_review`, `#todo`, `#phase3_ready`

## 2026-08-21 18:32:30 KST
- **Action:** Create `session-bootstrap` Skill for Automated Session Initialization & Handover
- **Details:**
  - Created `.agents/skills/session-bootstrap/SKILL.md` and `.agent/skills/session-bootstrap/SKILL.md`.
  - Automated 4-step sequence: 1) Load `brain/current_state.md`, 2) Load history logs, 3) Verify docs alignment (`project_principles.md`, `requirements_v0.1.md`, `api_specification.md`), 4) Automatically resume highest-priority active TODO (0순위 검토 ➡️ STEP 1 로직).
- **Tags:** `#skill`, `#session_bootstrap`, `#automation`, `#context_sync`












