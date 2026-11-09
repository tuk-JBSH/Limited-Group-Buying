# S8 동시성 트러블슈팅 기록 (Level 1)

> 이 문서는 **측정한 값만** 기록한다. 결과를 미리 예측해 적지 않는다(`docs/technical_verification_goals.md`의 원칙).
> 아직 하지 않은 단계는 "측정 전"으로 비워 둔다. 수치 모음은 [docs/metrics.md](../metrics.md)에 있다.

## Case 1. 락 없는 동시 주문의 오버셀 재현

### 질문
재고가 한정된 공동구매에 여러 사용자가 동시에 주문하면, 지금의 `OrderService.createOrder`는 재고를 지키는가?

### 대상 코드 (락 도입 전, 커밋 `93b4e05` 기준)
`OrderService.createOrder`는 `@Transactional` 한 트랜잭션 안에서 다음 순서로 동작한다.

1. `groupBuyingRepository.findById(gid)`로 공동구매를 일반 조회(잠금 없음)
2. `orderRepository.findActiveOrder(...)`로 진행 중 주문 확인
3. `groupBuying.reserveStock(qty)`: 메모리에서 `qty > qtyLimited - qtySold`를 검사한 뒤 `qtySold += qty`
4. `orderRepository.save(order)`

`qtySold` 갱신은 JPA 변경 감지로 커밋 시점에 `UPDATE`가 나간다. 즉 "읽고, 검사하고, 쓰는" 세 단계가 락 없이 떨어져 있다.

### 실험 조건
| 항목 | 값 |
|---|---|
| 재고(`qtyLimited`) | 10 |
| 동시 요청 | 100개 스레드, **서로 다른 사용자** 100명이 각각 `qty=1` 주문 |
| 출발 방식 | `CountDownLatch`로 전 스레드를 대기시킨 뒤 한꺼번에 출발 |
| 호출 지점 | `OrderService.createOrder`를 스레드에서 직접 호출(HTTP 계층 제외) |
| DB | MySQL 8.0 (Testcontainers) |
| 커넥션 풀 | HikariCP, 별도 설정 없음(기본값) |
| 트랜잭션 | 테스트에 `@Transactional`을 붙이지 않음(스레드마다 자기 트랜잭션) |

### 기대하는 올바른 결과 (통과 조건)
- 저장된 주문 ≤ 재고(10)
- `qtySold` == 저장된 주문 수
- 성공 응답 수 == 저장된 주문 수

### 관측 결과 (락 없음)
| 실행 | 성공 | 저장된 주문 | `qtySold` | 실패 |
|---|---|---|---|---|
| 1 | 20 | 20 | 8 | 80 (`CannotAcquireLockException`) |
| 2 | 20 | 20 | 9 | 80 (`CannotAcquireLockException`) |
| 3 | 20 | 20 | 9 | 80 (`CannotAcquireLockException`) |
| 4 | 21 | 21 | 10 | 79 (`CannotAcquireLockException`) |

- 4회 모두 통과 조건을 어겼다. 재고 10에 주문이 20~21건 저장됐다(**오버셀**).
- `qtySold`는 8~10으로 실제 주문 수(20~21)보다 작다(**갱신 손실**: 여러 트랜잭션이 같은 값을 읽고 덮어씀).
- 재고 부족(`OUT_OF_STOCK`)으로 거절된 요청은 0건이다. 재고 검사가 사실상 작동하지 못했다.
- 실패한 요청의 원인 예외는 4회차에 직접 확인했다: `MySQLTransactionRollbackException: Deadlock found when trying to get lock; try restarting transaction`. 즉 **교착 상태(deadlock)** 로 롤백됐다.
- 오류 없이 성공한 요청이 20건 안팎인 점과 실행마다 값이 조금씩 다른 점은 비결정적 경합의 특징과 맞는다.

### 아직 확인하지 않은 것 (가설)
- 교착이 생기는 정확한 잠금 순서. 가설: 주문 `INSERT`의 외래 키 검사가 공동구매 행에 공유 잠금을 잡은 상태에서, 이어지는 `qtySold` `UPDATE`가 같은 행에 배타 잠금을 요청해 서로 기다린다. `SHOW ENGINE INNODB STATUS`의 `LATEST DETECTED DEADLOCK`으로 확인해야 한다.
- 스레드 수·재고 수를 바꿨을 때의 경향(100/10 한 가지 조건만 측정함).
- 같은 사용자가 동시에 중복 요청하는 경우(별도 사례로 다룬다).

### 재현 방법
```bash
./gradlew cleanTest test --tests '*OrderConcurrencyTest' -i
```
- 테스트: `src/test/java/com/groupbuying/domain/order/OrderConcurrencyTest.java`
- 락 도입 전(커밋 `93b4e05`)에는 환경변수 `RUN_CONCURRENCY=true`일 때만 실행되게 해 두고 위 관측을 했다. 락 도입 후에는 조건을 풀어 **항상 실행되는 회귀 테스트**로 바꿨다.
- 출력 줄 `[동시성 관측] ...`에 성공 수, 저장된 주문 수, `qtySold`, 실패 종류별 건수가 나온다. `-i`를 붙여야 보이고, 반복 측정은 `cleanTest`를 붙여야 캐시된 결과를 재사용하지 않는다.

### 개선 후 측정
| 방식 | 저장된 주문 | `qtySold` | 성공/거절 | 교착 | 테스트 케이스 시간(준비 포함) | 비고 |
|---|---|---|---|---|---|---|
| `@Lock(PESSIMISTIC_WRITE)` | 10 (6회 모두) | 10 (6회 모두) | 성공 10 / `OUT_OF_STOCK` 90 (6회 모두) | 0건 | 2.3~5.0초 (6회: 4.98, 3.95, 2.32, 2.35, 4.02, 3.79) | 아래 설명 참고 |
| 원자적 UPDATE 쿼리 | 측정 전 | 측정 전 | 측정 전 | 측정 전 | |
| Redis 분산 락 | 측정 전 | 측정 전 | 측정 전 | 측정 전 | |

### `PESSIMISTIC_WRITE` 적용 내용과 결과
- 변경: `GroupBuyingRepository.findByIdOnPessimisticLock`(`@Lock(PESSIMISTIC_WRITE)` + JPQL)을 만들고, `OrderService.createOrder`의 공동구매 조회(`findById`)를 이것으로 교체했다. 재고 행을 읽는 시점에 `SELECT ... FOR UPDATE`로 잠겨서 다른 트랜잭션은 앞선 트랜잭션이 끝날 때까지 기다린다.
- 같은 조건(재고 10, 서로 다른 100명 동시 주문)에서 6회 모두 주문 10건·`qtySold` 10·`OUT_OF_STOCK` 90건이었고 교착·락 대기 실패는 0건이었다. 오버셀, 갱신 손실, 교착이 모두 사라졌다.
- 통과 조건을 강화했다: 저장된 주문 == 재고(과소 판매 방지), 실패는 `OUT_OF_STOCK`만 허용(교착 등 다른 실패 불허), `OUT_OF_STOCK` == 90.
- 락을 지우면 실패한다: 락 없이 돌린 변이에서 성공 19건·`qtySold` 8·교착 81건으로 테스트가 실패했다. `@Lock`만 지운 변이는 동시성 테스트와 저장소 테스트(엔티티 락 모드 확인)가 모두 잡았다.
- 한계: ① 재고를 바꾸는 다른 경로(취소, 만료 배치, PG 실패 보상의 `releaseStock`)는 아직 잠그지 않았다. 이 경로가 주문 생성과 겹치는 경우는 측정 전이다. ② 100/10 한 가지 조건만 측정했다. ③ 시간은 준비(사용자 100명 저장 등)를 포함한 테스트 케이스 시간이라 순수 처리량이 아니다. 처리량·p95는 k6로 따로 측정해야 한다. ④ 락 대기 시간이 길어질 때의 동작(락 타임아웃, 커넥션 풀 대기)은 측정 전이다.

### 다음 단계
1. 재고를 바꾸는 다른 경로(취소·만료·PG 보상)와 주문 생성이 겹칠 때의 정합성 재현.
2. 부하 도구(k6)로 1,000~2,000건 측정, HikariCP 대기 관측.
3. 원자적 UPDATE 쿼리, Redis 분산 락과 비교.

## Case 2. 재고를 되돌리는 경로(취소·만료 배치)의 경합

### 질문
Case 1에서 주문 생성에는 재고 행 락을 걸었다. 재고를 **되돌리는** 경로(주문 취소, 만료 배치)는 같은 재고(`qtySold`)를 바꾸는데, 잠금 없이도 안전한가?

### 대상 코드 (커밋 `9b6478e` 기준)
- `cancelOrder`: `orderRepository.findByOid`(`join fetch`로 공동구매까지 일반 조회) → `order.cancelOrder(now)` → `order.getGroupBuying().releaseStock(qty)`
- `cancelExpiredOrders`: `findExpiredOrders`(`join fetch`) 결과 전체를 한 트랜잭션에서 같은 방식으로 처리
- 두 경로 모두 재고 행에 락을 걸지 않고, 읽은 시점의 `qtySold`에서 계산한 값을 그대로 `UPDATE`한다. 주문 생성만 `findByIdOnPessimisticLock`을 쓴다.

### 시나리오와 통과 조건
재고 10, 시나리오마다 `cleanTest`로 5회씩 실행했다(`StockReleaseConcurrencyTest`).

| 시나리오 | 동작 | 통과 조건 |
|---|---|---|
| B. 취소끼리 | 서로 다른 주문 10건(`qtySold`=10)을 동시에 취소 | 취소 10건 성공, `qtySold` 0 |
| A. 취소 + 생성 | 주문 10건 취소와 새 주문 생성 10건을 동시에 | 오버셀 없음, `qtySold` == 살아있는 주문 수, 교착·예상 밖 실패 없음 |
| C. 같은 주문 이중 처리 | 만료된 주문 1건을 사용자 취소 10번과 만료 배치 10번이 동시에 | 합쳐서 정확히 1번만 처리, `qtySold` 1 |

### 관측 결과 (락 없는 해제 경로, 5회)
**B. 취소끼리**: 5회 모두 취소 10건이 전부 성공했는데 `qtySold`는 **9**였다(기대 0). 10건의 취소 중 재고 반영은 사실상 1건뿐이다.

**A. 취소 + 생성**
| 실행 | 취소 성공 | 생성 성공 | 살아있는 주문 | `qtySold` |
|---|---|---|---|---|
| 1 | 10 | 1 | 1 | 10 |
| 2 | 10 | 3 | 3 | 10 |
| 3 | 10 | 3 | 3 | 10 |
| 4 | 10 | 1 | 1 | 10 |
| 5 | 10 | 4 | 4 | 10 |

살아있는 주문은 1~4건인데 `qtySold`는 5회 모두 10이었다. 판매 가능한 재고가 실제보다 6~9개 적게 보인다(**재고 누수**, 오버셀과 반대 방향). 교착과 예상 밖 예외는 없었다.

**C. 같은 주문 이중 처리**
| 실행 | 사용자 취소 성공 | 배치가 처리한 건수 | 합계 (기대 1) | `qtySold` (기대 1) |
|---|---|---|---|---|
| 1 | 4 | 6 | 10 | 1 |
| 2 | 6 | 4 | 10 | 1 |
| 3 | 7 | 3 | 10 | 1 |
| 4 | 5 | 5 | 10 | 1 |
| 5 | 4 | 6 | 10 | 1 |

같은 주문이 5회 모두 **10번** 처리됐다. 사용자 취소 쪽은 성공 응답(200)이 4~7번 나갔다. `qtySold`는 우연히 1로 맞았는데, 각 트랜잭션이 읽은 값에서 계산한 절댓값을 쓰기 때문이다(이 시나리오에서는 이중 처리가 `qtySold` 값에는 드러나지 않고 처리 횟수에서만 드러난다).

### 해석
측정한 사실:
- 락 없는 해제 경로에서 갱신 손실이 5회 모두 발생했다(B: 10건 취소가 재고 1만 반영).
- 같은 주문이 사용자 취소와 배치에 의해 여러 번 "취소 성공"으로 처리됐다(C).
- 주문 생성 락은 있었지만, 해제 경로와 겹칠 때(A) 재고 정합성을 지키지 못했다. 한쪽에만 락을 걸어서는 부족하다.

가설(아직 확인하지 않음):
- 원인은 각 트랜잭션이 일반 조회로 `qtySold`와 주문 상태를 읽고, 같은 값을 기준으로 계산해 `UPDATE`하기 때문이다. MySQL의 기본 격리 수준(REPEATABLE READ)에서 일반 조회는 트랜잭션 첫 읽기 시점의 스냅샷을 보므로, 락을 건 뒤에 다시 읽어도 낡은 값을 볼 수 있다. 잠금 읽기(`SELECT ... FOR UPDATE`)만 최신 값을 읽는다.

### 한계
- PG 실패 보상(`PaymentService`의 `releaseStock`)은 직접 측정하지 않았다. 같은 코드 모양(`join fetch`로 읽은 주문의 공동구매에 `releaseStock`)이라 같은 문제가 있을 것으로 보이나, 측정 전이다.
- 재고 10, 동시 요청 10~20건 한 가지 규모만 측정했다.

### 재현 방법
```bash
RUN_CONCURRENCY=true ./gradlew cleanTest test --tests '*StockReleaseConcurrencyTest' -i
```
수정 전에는 3개 시나리오가 모두 실패하는 것이 정상이다. 수정 후 통과하면 환경변수 조건을 풀어 회귀 테스트로 바꾼다.

### 다음 단계
해제 경로(취소 → 만료 배치 → PG 보상)에 잠금을 넣고 같은 테스트가 통과하는지 확인한다. 아직 설계 중이라 결과는 측정 전이다.
