# 🧰 상황 → 도구 사전 (Tool Map)

> 코드를 쓰다 "이럴 땐 뭘 쓰지?"가 막힐 때 보는 개인 참고표. 슬라이스를 진행하며 계속 추가한다.
> 형식: **내가 하려는 일 → 쓰는 것 → 어디서 오나(import/의존성) → 왜**

## 찾는 순서
1. 하려는 일을 한 문장으로 쓴다. (예: "HTTP 상태코드를 코드에 담고 싶다")
2. 이미 프레임워크가 제공하는지 먼저 본다. (직접 만들기 전에 `Ctrl+Space` 자동완성, 검색어 `spring <하려는 일>`)
3. 빨간 글자에 커서 → `Alt+Enter`로 import. 어느 패키지에서 왔는지 눈여겨본다. (`jakarta`, `org.springframework`, `lombok`, `java.time` 등)
4. 의존성이 없어서 import가 안 되면 `build.gradle`의 `starter-*`를 확인한다.

## 사전

| 하려는 일 | 쓰는 것 | 출처 (import / 의존성) | 왜 |
|---|---|---|---|
| getter 반복 코드 없애기 | `@Getter` | `lombok.Getter` / `lombok` | 필드마다 `getXxx()`를 직접 쓰지 않으려고. Jackson이 getter로 JSON을 만듦 |
| 값이 바뀌지 않게 막기 | `final` 필드 | Java 문법 | 한 번 정한 값은 못 바꾸게 해서 안전하게 |
| 객체 생성 방법을 제한하기 | `private` 생성자 + `static` 팩토리 | Java 문법 | 잘못된 조합의 객체를 못 만들게 (`ApiResponse.ok/fail`) |
| 타입을 나중에 정하기 | 제네릭 `<T>` | Java 문법 | 하나의 클래스로 여러 타입을 담으려고 (`ApiResponse<T>`) |
| 현재 시각 얻기 | `LocalDateTime.now()` | `java.time.LocalDateTime` | 날짜/시간의 표준 클래스 |
| 정해진 값 목록 표현 | `enum` | Java 문법 | 오타·임의 값을 막고 목록을 한곳에 모음 (`ErrorCode`) |
| HTTP 상태코드(404, 409…)를 코드에서 표현 | `HttpStatus` | `org.springframework.http.HttpStatus` / `starter-web`에 포함 | 숫자 대신 이름으로 쓰려고. Spring이 이미 제공 |
| 규칙 위반을 예외로 던지기 | `RuntimeException` 상속 | `java.lang` | `throws` 강제가 없고 Spring이 트랜잭션을 자동 롤백 |
| 요청 값 검증 (`null` 불가 등) | `@NotNull`, `@NotBlank`, `@Min` | `jakarta.validation.constraints` / `starter-validation` | 컨트롤러 진입 시 자동 검증 |
| 클래스를 DB 테이블에 매핑 | `@Entity`, `@Column`, `@Id` | `jakarta.persistence` / `starter-data-jpa` | JPA가 테이블·쿼리를 자동 생성 |
| 객체 ↔ JSON 변환 | Jackson (설정 불필요) | `starter-web`에 포함 | getter를 읽어 응답 JSON을 자동 생성 |
| 문자열 내용이 특정 형식인지 검사 | `@Pattern(regexp = "…")` | `jakarta.validation.constraints` / `starter-validation` | 정규식으로 형식 검사. 내부적으로 `matches()`(전체 일치)를 쓰므로 패턴이 문자열 전체를 읽어야 함 |
| 값이 비어 있지 않은지 (null/""/공백) | `@NotBlank` | 위와 동일 | `@Size(min=1)`은 `null`과 공백을 못 거름 |
| 문자열 길이 제한 | `@Size(min, max)` | 위와 동일 | `@Min`은 숫자 값 비교이므로 길이에는 `@Size` |
| 이메일 형식 검사 | `@Email` | 위와 동일 | `null`/`""`은 통과하므로 필수는 `@NotBlank`와 함께 |
| 정규식: 문자열 어딘가에 조건이 있는지 | `(?=.*[A-Za-z])` 처럼 `(?=…)` 겹치기 + 끝에 `.*` | 정규식 문법 | `(?=…)`는 글자를 읽지 않고 조건만 확인. `matches()`는 전체를 읽어야 하므로 끝에 `.*` 필요 |
| 외부 호출(PG)을 기다리는 동안 DB 커넥션을 쥐지 않기 | 트랜잭션 분리(별도 빈의 `@Transactional` 메서드 + 조율자) **그리고** `spring.jpa.open-in-view: false` | `org.springframework.transaction.annotation.Transactional` / `starter-data-jpa` 설정 | 트랜잭션을 PG 앞에서 끊어도 OSIV가 켜져 있으면 커넥션이 요청 끝까지 잡힌다. 둘 다 해야 효과(`docs/study/osiv.md`) |
| 같은 클래스 안에서 메서드마다 트랜잭션 나누기 | 별도 빈으로 분리 | Spring AOP 프록시 | 같은 클래스 안의 호출(자기 호출)은 프록시를 거치지 않아 `@Transactional`이 적용되지 않음 |
| 동시에 하나만 처리되게 행을 잠그기 | `@Lock(PESSIMISTIC_WRITE)` + `@Query` | `org.springframework.data.jpa.repository.Lock`, `jakarta.persistence.LockModeType` | `SELECT ... FOR UPDATE`. 잠금 읽기가 트랜잭션의 첫 조회여야 이후 일반 조회가 최신 상태를 본다 |
| 재고처럼 값을 안전하게 늘리고 줄이기 | 조건부 증감 `UPDATE` + `@Modifying` | `org.springframework.data.jpa.repository.Modifying` | 한 문장으로 확인과 갱신을 함께 해서 락 구간이 짧고, 영향받은 행 수(0/1)로 성공을 판정 |
| 부하를 걸어 응답 시간·오류를 재기 | k6 (`per-vu-iterations`, `constant-vus`, `thresholds`) | k6 실행 파일 / `load-tests/*.js` | 동시 요청 수를 정확히 통제하고 백분위를 얻음(`docs/study/k6_guide.md`) |
| DB에서 락 대기 중인 트랜잭션 수 보기 | `information_schema.INNODB_TRX` | MySQL 기본 제공 | `trx_state = 'LOCK WAIT'`로 줄 선 요청 수를 셈 |
| 자주 읽고 가끔 바뀌는 계산 값을 짧게 재사용하기 | `ConcurrentHashMap` + 만료 시각 (`record`로 값 묶기) | `java.util.concurrent` / JDK | 요청마다 무거운 쿼리를 반복하지 않으려고. 직접 만들기보다 운영에서는 Caffeine도 흔함 (`docs/study/count_cache.md`) |
| 같은 키의 갱신을 한 번만 하고 나머지는 기다리게 하기 | `ConcurrentHashMap.compute(키, 함수)` + 함수 안 재확인 | 위와 같음 | 만료 순간 동시 요청이 몰려도 DB 쿼리 1번(스탬피드 방지). 읽기 빠른 경로는 잠금 없는 `get`으로 |
| 나중에, 필요할 때만 실행할 코드를 넘기기 | `LongSupplier`(함수형 인터페이스) + 람다 `() -> …` | `java.util.function` / JDK | 값을 미리 계산해 넘기면 캐시가 유효해도 DB를 가므로, 실행을 호출받는 쪽(`getAsLong()`)에 맡김 |
| `null`을 맵 키로 쓰고 싶을 때 | 전용 키 `enum`(`ALL` 등) | Java 문법 | `ConcurrentHashMap`은 `null` 키 불가. 도메인 enum을 오염시키지 않으려고 캐시 안에 `private enum` |
| 앱 내부 상태(풀·스레드·CPU·요청)를 숫자로 보기 | Spring Boot Actuator + Micrometer, `/actuator/metrics` | `org.springframework.boot:spring-boot-starter-actuator` | 부하 중 병목이 풀·스레드·DB 중 어디인지 가르려고. 노출 엔드포인트와 인증 범위를 최소로 (`docs/study/monitoring.md`) |
| 로드밸런서·오케스트레이터가 앱 상태 확인하기 | `/actuator/health`만 로그인 없이 허용 | `SecurityConfig`의 `permitAll()`을 `anyRequest()` 앞에 | DB 연결까지 검사해 "앱은 떠 있는데 DB가 끊긴" 상태도 잡음. 상세(`show-details`)는 숨겨 내부 정보 노출을 막음 |
| 스크립트에서 경과 시간 재기 | `time.monotonic()` (파이썬), 벽시계 `time.time()`은 시각 표시용 | 파이썬 표준 | 벽시계는 시간 동기화로 점프해 간격 계산이 틀어짐 |
