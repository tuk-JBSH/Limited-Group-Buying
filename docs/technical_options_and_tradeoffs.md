# 📚 백엔드 기술 선택지 및 트레이드오프 가이드북 (Technical Options & Trade-offs)

> **Document Status:** Official Reference Handbook v3.0  
> **Last Updated:** 2026-08-10  
> **Document Purpose:** 스포일러(문제 사전 예측)가 아닌, **요구사항 확장 및 병목 발생 시점에 최적의 기술을 선택하기 위한 백엔드 아키텍처 선택지 후보군과 장/단점 비교 가이드북**  

---

## 1. 본 문서의 활용 목적 (Purpose)

본 문서는 프로젝트 진행 중 실제 부하나 동시성 제약 조건이 강화되는 **선택의 시점(Decision Point)**이 도달했을 때, **어떤 기술적 대안(Option)들이 존재하고 각각의 장단점(Trade-off)과 고려할 딜레마가 무엇인지**를 참조하기 위한 기술 도감입니다.

> [!NOTE]
> **불변의 기준 기술 스택 (Platform Baseline):**  
> 본 가이드북의 모든 기술 대안은 **[프로젝트 헌장 4장 (docs/project_principles.md)](file:///c:/Users/JSH/Limited-Group-Buying/docs/project_principles.md#L80-L98)**에 정의된 불변의 기준 스택(**Java 21 LTS, Spring Boot 4.0.0, Spring Data JPA, Gradle 8.14, MySQL 8.0, Redis 7.x**) 위에서 작동 및 비교 검증됩니다.

```text
❌ 스포일러 방식 (지양):
   "Cycle 1에서는 초과 판매가 터질 것이므로 Pessimistic Lock을 적용해서 해결한다."

✅ 트레이드오프 가이드북 방식 (지향):
   "1인당 1개 구매 동시성 부하를 주어 Race Condition을 눈으로 확인했다. 
    이 문제를 해결하기 위해 가이드북의 [도메인 이슈 1: 동시성 제어 선택지] 중 
    Option A(Pessimistic)와 Option B(Optimistic)를 비교 실험하여 어떤 것이 적합한지 결정하자."
```


---

## 2. 영역별 기술 선택지 및 트레이드오프 (Options Matrix)

---

### 🛍️ [영역 1] 재고 차감 및 동시성 제어 선택지 (Concurrency Control Options)

| 선택지 (Option) | 작동 메커니즘 | 장점 (Pros) | 단점 및 딜레마 (Cons & Dilemma) | 적합한 상황 (Best Fit) |
| :--- | :--- | :--- | :--- | :--- |
| **Option A: DB Pessimistic Lock** (`FOR UPDATE`) | RDB Row 레벨에 배타적 락(X-Lock)을 걸어 타 트랜잭션 접근 차단 | • 강력한 데이터 정합성 보장<br>• 구현이 단순함 | • 락 획득 대기로 인한 Latency 증가<br>• DB Connection Pool 조기 고갈 위험<br>• Deadlock 발생 가능성 | 경합이 극심하고 데이터 정합성이 최우선이며, DB 성능 여유가 있는 경우 |
| **Option B: DB Optimistic Lock** (`@Version`) | 충돌이 없을 것이라 가정하고 `@Version` 변경으로 갱신 유효성 검증 | • DB 락을 걸지 않아 조회 성능 우수<br>• Connection Hang 방지 | • 충돌 빈번 시 Retry Loop로 인한 CPU/애플리케이션 부하 폭증<br>• 재시도 성공률 보장 어려움 | 동시 요청 충돌 빈도가 낮거나(Low Contention) 읽기 비중이 훨씬 높은 경우 |
| **Option C: Redis Redisson Distributed Lock** | Redis Pub/Sub 메커니즘으로 Multi-WAS 간 분산 락 획득 | • WAS 스케일아웃(Multi-Instance) 지원<br>• DB Lock 경합 부담을 Redis로 분산<br>• Spin Lock 대비 Redis CPU 부하 적음 | • Redis 인프라 의존성 및 장애 포인트 추가<br>• 네트워크 RTT로 인한 기본 Overhead | 다중 WAS 서버 환경 및 DB 보호가 필요한 경우 |
| **Option D: Redis Atomic Operation & Lua Script** | In-Memory Redis에서 `DECR` 또는 Lua Script로 원자적 재고 검증/차감 | • 초당 수만 건 이상의 극단적 Throughput<br>• RDB 접근 자체를 원천 차단 | • Redis-RDB 간 데이터 최종 정합성(Eventual Consistency) 동기화 복잡성<br>• Redis 메모리 유실 시 데이터 복구 대책 필요 | 10만 RPS 이상의 타임딜 및 초고주파 트래픽 환경 |

---

### 🔍 [영역 2] JPA 연관관계 조회 및 N+1 대응 선택지 (Query Optimization Options)

| 선택지 (Option) | 작동 메커니즘 | 장점 (Pros) | 단점 및 딜레마 (Cons & Dilemma) | 적합한 상황 (Best Fit) |
| :--- | :--- | :--- | :--- | :--- |
| **Option A: Fetch Join** (`JOIN FETCH`) | JPQL에서 연관된 엔티티를 한 번의 SQL `JOIN`으로 함께 조회 | • 단 1회의 쿼리로 N+1 완벽 해결<br>• 객체 그래프 탐색 용이 | • 둘 이상의 Collection Join 시 `MultipleBagFetchException` 발생<br>• Collection Join 시 Paging 처리 불가능 (Memory Paging 위험) | 1:1 또는 1:N 단일 연관관계 조회 및 페이징이 필요 없는 경우 |
| **Option B: `@EntityGraph`** | Spring Data JPA 전용 애노테이션으로 Fetch Graph 지정 | • JPQL 직접 작성 없이 간편 적용<br>• 쿼리 재사용성 높음 | • Fetch Join과 동일한 Paging / Multiple Bag 제한 존재 | 기본 Repository 메서드 활용 및 단순 조인 조회 |
| **Option C: Batch Size 설정** (`default_batch_fetch_size`) | 연관 엔티티를 조회할 때 `IN` 쿼리를 사용하여 지정한 개수만큼 묶어서 조회 | • 페이징(Paging)과 N+1 최적화 동시 달성 가능<br>• Multiple Collection Join 안전 | • 1회의 SQL이 아닌 `1 + N/BatchSize` 회의 쿼리 발생<br>• Memory 최적화를 위한 적절한 크기 설정 필요 | 1:N 컬렉션 페이징 조회 및 다중 컬렉션 조회가 필요한 경우 |

---

### ⚡ [영역 3] 캐시 및 DB 조회 부하 분산 선택지 (Caching Strategy Options)

| 선택지 (Option) | 작동 메커니즘 | 장점 (Pros) | 단점 및 딜레마 (Cons & Dilemma) | 적합한 상황 (Best Fit) |
| :--- | :--- | :--- | :--- | :--- |
| **Option A: Simple Cache-Aside** (Look-Aside) | Cache Hit 시 캐시 반환, Cache Miss 시 DB 조회 후 캐시 저장 | • 구조가 직관적이고 구현이 간단함<br>• 캐시 장애 시 DB 직접 조회 Fallback 가능 | • 순간적인 Cache Miss 시 대량의 요청이 DB로 쏟아지는 **Cache Stampede** 위험 | 읽기 트래픽이 완만하고 동시 캐시 만료 위험이 적은 경우 |
| **Option B: Mutex Lock 기반 캐시 갱신** | Cache Miss 발생 시 첫 번째 스레드만 Lock을 획득해 DB 조회 및 캐시 갱신 | • Cache Stampede 완벽 방지 (DB 조회를 단 1회로 제한) | • Lock 획득 대기 스레드들의 Latency 증가<br>• Lock 구현 오버헤드 | 타임딜 오픈 직후 특정 상품으로 조회가 극심하게 쏠리는 경우 |
| **Option C: Probabilistic Early Expiration** (PER) | 캐시 만료 시점이 가까워지면 확률적으로 미리 캐시를 갱신 | • 락 대기 없이 캐시를 끊김 없이 유지<br>• Latency Spikes 부재 | • 만료 예측 알고리즘 계산 오버헤드<br>• 적절한 확률 상수 설정 필요 | 실시간으로 조회가 계속 들어오는 핫아이템 데이터 |

---

### 🛡️ [영역 4] 중복 요청 및 멱등성 보장 선택지 (Idempotency Options)

| 선택지 (Option) | 작동 메커니즘 | 장점 (Pros) | 단점 및 딜레마 (Cons & Dilemma) | 적합한 상황 (Best Fit) |
| :--- | :--- | :--- | :--- | :--- |
| **Option A: DB Unique Constraint** | Database Table에 `(user_id, product_id, order_date)` Unique Index 적용 | • RDB 차원에서 완벽한 중복 방지<br>• 별도 캐시 인프라 불필요 | • DB 예외(`DataIntegrityViolationException`) 처리 비용<br>• 유연한 멱등 응답(이전 주문 결과 반환) 구현 어려움 | 간단한 1인 1회 구매 제약 및 데이터베이스 레벨 방어 |
| **Option B: HTTP Header `Idempotency-Key` + Redis Interceptor** | 클라이언트가 생성한 Unique Key를 Redis에서 검증 및 락/캐싱 | • 중복 요청 시 이전 성공 결과 즉시 반환 (멱등성 완벽 구현)<br>• DB 접근 전 애플리케이션 입구에서 컷 | • Key TTL 관리 필요<br>• Redis 인프라 의존성 추가 | 결제 및 주문 생성 등 중복 실행 시 과금/재고 누수가 발생하는 경우 |

---

### 🔌 [영역 5] 외부 장애 격리 및 비동기 분리 선택지 (Resilience & Async Options)

| 선택지 (Option) | 작동 메커니즘 | 장점 (Pros) | 단점 및 딜레마 (Cons & Dilemma) | 적합한 상황 (Best Fit) |
| :--- | :--- | :--- | :--- | :--- |
| **Option A: Synchronous Rest Client + Strict Timeout** | RestTemplate/FeignClient에 짧은 Read Timeout(예: 1초) 지정 | • 추가 라이브러리 없이 간단 구현 | • 외부 지연 시 지정한 Timeout 동안 스레드 대기 발생<br>• 연속 실패 시 계속 외부 호출 시도 | 단순 연동 및 외부 시스템 신뢰도가 높은 경우 |
| **Option B: Resilience4j Circuit Breaker** | 외부 호출 실패율/타임아웃 감지 시 Circuit을 `OPEN`하여 즉시 Fast-Fail | • 장애 전이(Cascading Failure) 완벽 차단<br>• Fallback 응답으로 즉시 사용자 응답 | • 서킷 상태 변화 조건(Sliding Window) 튜닝 필요<br>• 복구 판단(`HALF_OPEN`) 메커니즘 고려 | 결제 PG 등 외부 장애가 자주 발생하거나 지연이 잦은 경우 |
| **Option C: Event-Driven Async Decoupling** (Spring Event / Kafka) | 메인 트랜잭션(주문)과 부가 작업(알림톡/통계)을 비동기 이벤트로 분리 | • 메인 응답 속도 극대화<br>• 부가 작업 장애가 주문에 영향을 주지 않음 | • 트랜잭션 분리로 인한 최종 정합성 관리 및 보상 트랜잭션 필요 | 결제 후 알림, 통계, 포인트 적립 등 독립된 부가 작업 |

---

## 3. 기술 선택 판단 프레임워크 (Decision Tree Framework)

선택의 시점이 도달했을 때, 다음 질문 순서에 따라 적절한 Option을 결정합니다:

```mermaid
graph TD
    A[문제/병목 현상 관측] --> B{DB 레벨로 해결 가능한가?}
    B -- Yes --> C{DB Connection Pool 여유가 있는가?}
    C -- Yes --> D[Option A: DB Lock / DB Native Index / Fetch Join]
    C -- No --> E[Option B: In-Memory Cache / Redis Lock / Batch Fetch]
    B -- No --> F{WAS 멀티 인스턴스 환경인가?}
    F -- Yes --> G[Option C: Redisson Distributed Lock / Kafka Async]
    F -- No --> H[Option D: Application Lock / Resilience4j]
```
