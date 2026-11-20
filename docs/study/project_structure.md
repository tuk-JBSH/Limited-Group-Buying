# 폴더 구조와 계층 규칙 (이 프로젝트가 왜 이렇게 나뉘었나)

## 1. 패키지 구조: 기능별(package by feature)
```
com.groupbuying
├─ domain/                  ← 기능(업무) 단위로 묶는다
│  ├─ groupbuying/          Controller · Service · Repository · Entity · 상태(enum) · dto/
│  ├─ order/                + 만료 배치(OrderExpirationScheduler), 건별 취소기(ExpiredOrderCanceller)
│  ├─ payment/              + gateway/(PaymentGateway 인터페이스, FakePaymentGateway), PaymentTransactionService
│  ├─ product/ seller/ user/ address/
├─ common/                  ← 모든 기능이 쓰는 공통 부품
│  ├─ exception/            BusinessException, ErrorCode, GlobalExceptionHandler
│  └─ response/             ApiResponse, PageResponse, CursorResponse
└─ global/                  ← 앱 전체 설정·인프라
   ├─ config/               SecurityConfig, ScheduleConfig
   ├─ security/             JWT 필터·토큰·예외 처리기
   └─ web/                  HomeController
```
- **계층별(`controller/`, `service/`, `repository/`)이 아니라 기능별**로 묶었다. 한 기능을 고칠 때 한 폴더만 열면 되고, 기능끼리의 의존이 폴더 이름에서 보인다. 대신 기능 폴더 안에서는 컨트롤러 → 서비스 → 저장소 방향을 지킨다.
- `common`은 "기능을 모르는" 부품(응답 포맷, 예외), `global`은 "앱 전체에 걸린" 설정이다. 기능 폴더에서 `global`을 참조할 수는 있어도, `global`이 특정 기능을 참조하면 의존이 거꾸로 간 것이다.
- `dto/`를 기능 폴더 아래 둔 이유: 요청·응답 모양은 그 기능의 API 계약이다.

## 2. 계층 규칙 (이 프로젝트가 지킨 것)
| 규칙 | 이유 | 어디서 확인 |
|---|---|---|
| 서비스는 **DTO를 반환**, 컨트롤러는 `ResponseEntity<ApiResponse<DTO>>`를 반환 | 엔티티가 트랜잭션 밖으로 나가면 지연 로딩 오류·불필요한 쿼리가 생긴다. 덕분에 OSIV를 끌 수 있었다 | `docs/study/osiv.md` |
| **엔티티를 응답으로 직접 내보내지 않는다** | 직렬화 때 연관 객체를 건드려 N+1이 숨는다 | 위와 같음 |
| 트랜잭션이 필요한 단위는 **별도 빈**으로 나눈다 | 같은 클래스 안의 호출(자기 호출)은 프록시를 거치지 않아 `@Transactional`이 적용되지 않는다. 외부 호출(PG)을 기다리는 동안 DB 커넥션을 쥐지 않으려고도 나눴다 | `PaymentTransactionService`, `ExpiredOrderCanceller` (Case 8, 2) |
| **외부 시스템은 인터페이스 뒤에** 둔다 | 테스트에서 가짜(`FakePaymentGateway`)로 바꿔 지연·실패를 흉내낸다 | `payment/gateway/` |
| 내부 구현은 **접근 제한자로 숨긴다** | 커서 `encode/decode`를 package-private으로 두면 같은 패키지의 서비스만 쓴다 | `GroupBuyingCursor` |
| 업무 규칙 위반은 `BusinessException(ErrorCode)` 하나로 던지고, 변환은 `GlobalExceptionHandler`가 한다 | 응답 형식과 상태 코드를 한 곳에서 관리한다 | `common/exception/` |

## 3. 폴더 밖의 구조
- `src/main/resources/db/migration/V1…V7__*.sql`: Flyway 마이그레이션. **적용된 파일은 수정하지 않는다**(체크섬). 변경은 새 번호로 추가.
- `src/main/resources/static/`: 무한 스크롤 시연 페이지(정적 파일).
- `frontend/`: 시연 페이지 CSS 빌드(Tailwind). 결과 CSS는 `static/`에 커밋해서 Java 쪽은 Node가 필요 없다.
- `load-tests/`: k6 시나리오·시드, `load-tests/aws/`: AWS 환경 생성·삭제 스크립트.
- `docs/`: 명세, 측정 원장(`metrics.md`), 문제 해결 기록(`troubleshooting/`), 학습 노트(`study/`).

## 4. 새 기능을 추가할 때의 순서(이 프로젝트의 방식)
1. 명세(`docs/api_specification.md`)와 `openapi.yaml`부터 쓴다.
2. 요청/응답 DTO → 엔티티 → 저장소 → 서비스 → 컨트롤러 순.
3. 쿼리 수가 건수에 비례하지 않는지 **쿼리 수 테스트**로 고정한다(N+1 방지).
4. 마이그레이션이 필요하면 새 번호의 `V*__*.sql`을 추가한다.
5. 부하가 걸릴 경로는 측정해서 `docs/metrics.md`에 조건과 함께 기록한다.
