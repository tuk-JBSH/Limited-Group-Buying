# 📜 프로젝트 개발 원칙 및 실무 절차 헌장 (Project Principles & Constitution)

> **Document Status:** Official Specification v3.0  
> **Last Updated:** 2026-08-10  
> **Core Identity:** 사전 스포일러(답안지)를 지양하고, **"요구사항 단계적 확장 → 병목/문제 현상 직접 관측 → [기술 선택지 가이드북] 기반 최적 대안 선택 & 트러블슈팅"** 과정을 축적하는 백엔드 포트폴리오  

---

## 1. 포트폴리오 헌장 및 4대 철학 (Portfolio Constitution)

> [!IMPORTANT]
> **⚖️ 엔지니어링 어조 및 판단 원칙 (Tone & Judgment Principles):**  
> 1. **확률적·조건부 표현 사용:** 엔지니어링 특성상 100% 절대적인 해결책이나 한계가 없는 기술은 존재하지 않으므로, 단정적 표현 대신 **확률적·조건부 어휘**(`~할 가능성이 높다`, `~한 상황에서 유효하다`, `~할 위험이 존재한다`)를 사용한다.  
> 2. **기회비용(Trade-off) 명시:** 어떤 기술이나 해결책을 제안할 때는 그것이 가진 기본적인 기회비용(Trade-off)과 전제 조건을 함께 서술하여 기술적 신뢰도를 유지한다.
> 3. **문서 및 합의 기반 사전 검증 (Consensus & Verification First):** 프로젝트 공식 문서(`docs/`)나 사용자와 사전에 명시적으로 합의되지 않은 스택(프레임워크 버전, 라이브러리, 구현체 등)을 에이전트가 임의로 가정하거나 단정하지 않는다. 미합의 사안은 답변을 내보내기 전 **"몇 버전으로 설정할까요?", "어떤 도구를 사용할까요?"와 같이 사용자에게 먼저 열린 질문을 통해 확인 후** 진행한다.


본 프로젝트는 미리 답을 예측해두거나 스포일러성 스택을 다 달아놓고 시작하는 CRUD 개발이 아닙니다.  
요구사항과 부하를 점차 높여가며 실제 장애/병목을 목격했을 때, **[기술 선택지 및 트레이드오프 가이드북](file:///c:/Users/JSH/Limited-Group-Buying/docs/technical_options_and_tradeoffs.md)**을 참조하여 **가장 적절한 기술 대안(Option)을 선택하고 장단점을 비교 검증하는 포트폴리오**입니다.

```text
❌ 미리 답을 적어두는 스포일러 방식 (지양):
   "Cycle 1에서 초과 판매가 터질 것이므로 DB Pessimistic Lock을 걸어 해결한다."

✅ 기술 선택지 가이드북 기반 포트폴리오 방식 (지향):
   "1인당 1개 구매 조건에서 동시 1,000건 부하를 가하여 Race Condition을 눈으로 목격했다.
    이때 [기술 선택지 가이드북]의 [영역 1: 동시성 제어]에서 
    Option A(Pessimistic)와 Option B(Optimistic)를 대안으로 발굴하고, 
    두 기술의 장단점/지표를 비교실험하여 최선의 기술을 선택한다."
```

### 4대 핵심 원칙
1. **사전 결과 예측(스포일러) 금지 (No Outcome Pre-Definition):**
   * 무슨 문제가 터질 것이라고 미리 정의해 두는 답안지식 접근을 금지합니다. 문제가 실제 수치와 로그로 터지는 순간에 비로소 기술 선택의 필요성을 정의합니다.
2. **기술 선택지 & 트레이드오프 뱅크 활용 (Options Matrix Utilization):**
   * 선택의 시점이 도달했을 때 **[docs/technical_options_and_tradeoffs.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/technical_options_and_tradeoffs.md)**에 미리 정리된 기술 선택지(Option A, B, C...)의 장단점과 딜레마를 비교 분석한 후 기술을 도입합니다.
3. **요구사항 단계적 확장 루프 (Iterative Requirements Escalation):**
   * 낮은 요구사항(예: 1인당 1개 구매)에서 문제를 해결하면, 요구사항 난이도(예: 1인당 N개 구매, Multi-WAS 환경, 타임딜 캐시 만료 등)를 한 단계 높여 새로운 기술적 선택 지점에 도달합니다.
4. **절차 중심의 순차적 조립 (Procedure-First Development):**
   * 실무 순서(`도메인 분석 → ERD & DB 테이블 설계 → API 스펙 정의 → 단계별 요구사항 조립 & 검증`)를 엄격하게 준수합니다.

---

## 2. 실무 개발 5단계 진행 프로세스 (5-Step Lifecycle)

```mermaid
graph TD
    A[Phase 0: 요구사항 정의 & 원칙 헌장 수립] --> B[Phase 1: 도메인 분석 & ERD / DB 테이블 상세 설계]
    B --> C[Phase 2: REST API 스펙 & DTO 명세 설계]
    C --> D[Phase 3: 단계적 요구사항 확장 & 기술 선택지 비교 검증]
    D --> E[Phase 4: 트러블슈팅 종합 리포트 및 포트폴리오 완성]
```

### 상세 단계 설명

* **Phase 0 (요구사항 정의 & 원칙 헌장 수립) [완료]:**
  - 비즈니스 요구사항([requirements_v0.1.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/requirements_v0.1.md)), 개발 원칙 헌장([project_principles.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/project_principles.md)), 기술 선택지 가이드북([technical_options_and_tradeoffs.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/technical_options_and_tradeoffs.md)) 확립.
* **Phase 1 (도메인 분석 & ERD / DB 테이블 상세 설계) [다음 진행]:**
  - 엔티티 모델링, PK/FK 전략, DB Level Unique Constraints, Mermaid ERD 작성 (`docs/erd_and_table_design.md`).
* **Phase 2 (REST API 스펙 & DTO 명세 설계):**
  - API 엔드포인트, Request/Response DTO, HTTP Status Code, Custom Error Code 정의 (`docs/api_specification.md`).
* **Phase 3 (단계적 요구사항 확장 & 기술 선택지 비교 검증):**
  - **Level 1 (1인당 1개 구매):** 부하 관측 → [기술 선택지 1: DB Lock 대안군] 비교 검증 및 선택
  - **Level 2 (1인당 N개 구매 확장):** 수량 경합 관측 → [기술 선택지 2: Atomic Update / Redis] 비교 검증 및 선택
  - **Level 3 (목록 조회 트래픽):** 쿼리 폭주 관측 → [기술 선택지 3: Fetch Join / Batch / Index] 비교 검증 및 선택
  - **Level 4 (Multi-WAS & 외부 PG 지연):** Connection 고갈 관측 → [기술 선택지 4: Redisson / Circuit Breaker] 비교 검증 및 선택
* **Phase 4 (트러블슈팅 종합 리포트 및 포트폴리오 완성):**
  - 포트폴리오 자산 문서(`docs/troubleshooting/level_X.md`) 종합 완성.

---

## 3. 선택 지점에서의 의사결정 프로세스 (Decision-Making Loop)

문제가 관측되거나 기술 선택의 시점이 도달하면 다음 4단계를 거쳐 기술을 채택합니다:

1. **현상 계측:** 부하 테스트(k6/CountDownLatch)로 발생한 병목 현상을 수치화(TPS, Latency, Error Rate).
2. **선택지 발굴:** `technical_options_and_tradeoffs.md` 가이드북에서 적용 가능한 Option A, B, C 발굴.
3. **트레이드오프 비교:** 각 Option의 장점과 단점, 딜레마(예: DB 부하 vs Redis 메모리 의존성) 비교 분석.
4. **최종 선택 및 검증:** 선택한 기술을 적용하고 전후 지표를 기록하여 포트폴리오 트러블슈팅 문서 작성.

---

## 4. 공식 기준 기술 스택 및 불변 버전 명세 (Immutable Tech Stack & Versions)

본 프로젝트의 모든 구현, 빌드, 트러블슈팅 및 포트폴리오 자산화는 **아래에 명시된 공식 기준 버전(Base Version)을 절대적인 기준으로 고정하여 진행**합니다.

| 구분 (Category) | 기술 명칭 (Technology) | 공식 기준 버전 (Immutable Version) | 비고 및 용도 |
| :--- | :--- | :--- | :--- |
| **Language & Runtime** | Java | **Java 21 LTS** (`21.0.10+`) | Virtual Thread, 최신 언어 스펙 지원 |
| **Framework** | Spring Boot | **Spring Boot 4.0.6** (4.x) | Jakarta EE 10+, Spring Framework 7 기반 |
| **ORM / Data Access** | Spring Data JPA | **Spring Data JPA 4.x** (Hibernate 6/7) | RDB 엔티티 매핑, 비관적/낙관적 락 |
| **Build Tool** | Gradle | **Gradle 8.14** (Wrapper) | Java 21 Toolchain 호환 빌드 도구 |
| **Containerization** | Docker & Compose | **Docker Engine 29.x / Compose v5.x** | 인프라 격리 컨테이너 환경 |
| **Main Database** | MySQL | **MySQL 8.0** (`mysql:8.0`) | 메인 트랜잭션 RDB 저장소 (Docker) |
| **Local/Test DB** | H2 Database | **H2 2.x** (In-Memory) | 단위/통합 테스트 및 빠른 프로토타이핑 |
| **In-Memory / Cache** | Redis | **Redis 7.x** (`redis:7.2-alpine`) | 분산 락(Redisson), 인메모리 고속 재고 차감 (Docker) |
| **Distributed Lock Client**| Redisson | **Redisson 3.x** (`redisson-spring-boot-starter`) | Redis Pub/Sub 기반 분산 락 |
| **Load Testing (HTTP)** | k6 / JMeter | **k6 v0.50+** (`grafana/k6:latest`) | 1,000~2,000 동시 요청 부하 테스트 (Docker) |
| **Concurrency Testing**| Java Concurrent | **CountDownLatch & ExecutorService** | 멀티스레드 정합성 100% 보장 단위/통합 테스트 |
| **Observability & Metrics** | Spring Actuator & Prometheus | **Actuator + Micrometer + Prometheus** | HikariCP 커넥션 풀 대기열, TPS, Latency p95 계측 |
| **API Specification** | OpenAPI / Swagger | **OpenAPI 3.0.3** (`springdoc-openapi 2.6.0`) | REST API 문서화 및 테스트 UI |
| **Testing Framework** | JUnit 5 / AssertJ | **JUnit Jupiter 5.x** | 비즈니스 로직 및 통합 검증 |


