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
RUN_CONCURRENCY=true ./gradlew test --tests '*OrderConcurrencyTest'
```
- 테스트: `src/test/java/com/groupbuying/domain/order/OrderConcurrencyTest.java`
- 환경변수가 없으면 건너뛴다(평소 빌드·CI에 영향 없음). 락을 도입해 통과시키면 이 조건을 풀어 영구 테스트로 바꾼다.
- 출력 줄 `[동시성 관측] ...`에 성공 수, 저장된 주문 수, `qtySold`, 실패 종류별 건수가 나온다.

### 개선 후 측정 (측정 전)
| 방식 | 저장된 주문 | `qtySold` | 성공/거절 | 소요 시간 | 비고 |
|---|---|---|---|---|---|
| `@Lock(PESSIMISTIC_WRITE)` | 측정 전 | 측정 전 | 측정 전 | 측정 전 | |
| 원자적 UPDATE 쿼리 | 측정 전 | 측정 전 | 측정 전 | 측정 전 | |
| Redis 분산 락 | 측정 전 | 측정 전 | 측정 전 | 측정 전 | |

### 다음 단계
1. 교착 정보 확인(`LATEST DETECTED DEADLOCK`).
2. `PESSIMISTIC_WRITE` 도입 후 같은 조건으로 재측정, HikariCP 대기 관측.
3. 부하 도구(k6)로 1,000~2,000건 측정.
