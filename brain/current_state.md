# Current State

## 📌 Project Overview
- **Project Name:** 한정수량 공동구매 (Limited Group Buying) - 백엔드 포트폴리오
- **Goal:** 사전 엔지니어링 답안지(스포일러)를 배제하고, **요구사항 단계적 확장 → 문제 직접 관측 → 기술 선택지 가이드북 기반 최적 대안 결정 & 트러블슈팅** 축적형 기술 포트폴리오 구축.
- **Current Phase:** Phase 0 - 순수 제품 요구사항 정의서(Pure PRD v1.0), 원칙 헌장(v3.0), 기술 선택지 가이드북 완료 (Next: Phase 1 ERD & Table Schema Design)

## ⚖️ Core Tone & Judgment Principles (에이전트 판단 원칙)
1. **확률적·조건부 어휘 사용:** 엔지니어링 한계 및 예외 가능성을 인정하며, 단정적 표현 대신 `~할 가능성이 높다`, `~한 상황에서 유효하다`, `~할 위험이 존재한다` 등 엔지니어링 신뢰성을 확보한다.
2. **기회비용(Trade-off) 명시:** 기술/대안 제시 시 기본적인 장단점과 전제 조건을 함께 서술한다.
3. **문서 및 합의 기반 사전 검증 (Consensus & Verification First):** 공식 문서 및 이전 대화에서 명시적으로 합의되지 않은 스택이나 버전(예: Spring Boot 특정 버전 등)을 임의로 단정/가정하지 않으며, 출력 토큰 생성 전 반드시 사전 열린 질문(`몇 버전으로 설정할까요?`)을 통해 사용자 합의를 도출한 후 진행한다.

## 🏗 System Architecture & Tech Stack (Iterative Strategy)
- **Language & Runtime:** Java 21 LTS (확인됨)
- **Framework & Libraries:** Spring Boot 4.0.6, Spring Data JPA, Redisson 3.x
- **Infrastructure (Docker):** Docker Engine 29.x / Compose v5.x (`docker-compose.yml`)
- **Database:** MySQL 8.0 (`mysql:8.0`), H2 2.x (In-Memory for Test)
- **In-Memory & Lock:** Redis 7.x (`redis:7.2-alpine`)
- **Load Testing & Observability:** k6 (`grafana/k6:latest`), CountDownLatch, Spring Boot Actuator, Micrometer/Prometheus
- **API Documentation:** OpenAPI 3.0.3 / Swagger ([docs/openapi.yaml](file:///c:/Users/JSH/Limited-Group-Buying/docs/openapi.yaml))
- **Approach:** Pure PRD의 비즈니스 조건에서 출발하여 동시성, Lock, Redis, Resilience4j 등 기술 선택지 가이드북([docs/technical_options_and_tradeoffs.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/technical_options_and_tradeoffs.md))을 참조하여 순차 결정




## 🎯 Active Tasks & Milestones
- [x] Bootstrapping `brain/` directory and memory tracking files
- [x] Formulate `Portfolio Iterative Principles v3.0` ([docs/project_principles.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/project_principles.md))
- [x] Formulate `Technical Options & Trade-offs Handbook` ([docs/technical_options_and_tradeoffs.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/technical_options_and_tradeoffs.md))
- [x] Formulate `Pure Product Requirement Document (Pure PRD v1.0)` ([docs/requirements_v0.1.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/requirements_v0.1.md))
- [x] **Phase 1:** Domain Modeling & ERD Integration in PRD Section 7 & Terminology Synchronization ([docs/requirements_v0.1.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/requirements_v0.1.md))
- [x] **Phase 2:** REST API Specification & DTO Design ([docs/api_specification.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/api_specification.md), [docs/openapi.yaml](file:///c:/Users/JSH/Limited-Group-Buying/docs/openapi.yaml))
- [ ] **Phase 3 (In Progress):** Spring Boot 3.3.2 Project Setup & ERD-based Entity/DAO Implementation
- [ ] **Phase 3 STEP 1:** Baseline Implementation (1인당 1개 구매 & 비관적 락) & 멀티스레드 정합성 테스트
- [ ] **Phase 3 STEP 2:** 1,000~2,000 동시 요청 부하 테스트 (HikariCP/Latency 병목 관측)
- [ ] **Phase 3 STEP 3:** 원자적 쿼리 및 트러블슈팅 최적화 비교 검증 (`docs/troubleshooting/level_1.md`)


## ⚠️ Known Issues / Risk Items
- None (Phase 0, 1, 2 specifications completed)


