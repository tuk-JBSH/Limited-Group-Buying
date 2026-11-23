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

## 추가: 목록 성능·AWS 배포·프런트 (2026-11-20)

| 하려는 일 | 쓰는 것 | 출처 (import / 의존성) | 왜 |
|---|---|---|---|
| 쿼리가 DB에서 한 일의 양 재기 | 세션 상태 `Innodb_rows_read`의 전후 차이 | MySQL `SHOW SESSION STATUS LIKE 'Innodb_rows_read'` | 응답 시간은 잡음이 크지만 "읽은 행 수"는 같은 쿼리에서 거의 재현된다. 단, 읽은 행 수는 작업량이지 응답 시간이 아니다(Case 17) |
| 쿼리가 인덱스를 쓰는지, 얼마나 훑는지 보기 | `EXPLAIN`, `EXPLAIN ANALYZE` | MySQL 8 | `Backward index scan`, `Using filesort` 같은 문구로 인덱스 순서가 정렬에 쓰였는지 확인 |
| 정렬 순서와 어긋난 필터 때문에 행을 많이 건너뛸 때 | 생성열(`GENERATED ALWAYS AS (...) STORED`) + 복합 인덱스 `(생성열, 정렬열)` | MySQL 8 / Flyway 마이그레이션 | 두 열을 비교하는 식(`qty_sold >= qty_limited`)은 인덱스 범위 조건이 못 된다. "한 열 = 상수"로 바꾸면 앞 열을 등호로 고정해 정렬 열 순서가 그대로 살아 앞에서 `LIMIT`만큼만 읽는다 |
| 끝없이 내려가는 목록(무한 스크롤) | 커서(keyset) 방식: `WHERE (k < :c OR (k = :c AND gid < :g)) ORDER BY k DESC, gid DESC LIMIT size+1` | JPQL / `docs/study/keyset_cursor.md` | `OFFSET`은 앞의 행을 읽고 버려서 깊을수록 느리다. 커서는 "마지막으로 본 위치 다음"부터 읽어 깊이와 무관하다 |
| 다음 페이지가 있는지 알기 | `size + 1`개를 읽어 남으면 `hasNext = true`, 하나는 버림 | 서비스 코드 | 건수 쿼리 없이 판단 |
| 커서를 클라이언트에 줄 때 내용을 감추기 | URL-safe Base64(패딩 없음) | `java.util.Base64.getUrlEncoder().withoutPadding()` | 형식을 바꿔도 클라이언트가 의존하지 않게 "그대로 돌려주는 문자열"로 다룸. 암호화는 아니다 |
| DB 스키마 변경을 코드처럼 관리 | Flyway `V번호__설명.sql` | `spring-boot-starter-flyway` 계열 / `src/main/resources/db/migration` | 적용된 파일은 체크섬이 기록되므로 **수정하지 않고** 새 번호로 추가. 기존 DB에 늦게 도입하면 `baselineOnMigrate`로 우회하지 말고 초기화 |
| 실제 MySQL로 통합 테스트 | Testcontainers | `org.testcontainers` / Docker 필요 | H2와 달리 인덱스·생성열·락 동작이 운영과 같다. Docker가 꺼져 있으면 컨텍스트 로드 오류가 난다 |
| 앱 상태·헬스 확인용 엔드포인트만 열기 | `/actuator/health`만 `permitAll`, 노출은 `health,metrics`로 제한 | `SecurityConfig` / `starter-actuator` | `permitAll` 규칙은 `anyRequest().authenticated()`보다 **앞**에 써야 한다(규칙은 위에서부터 첫 일치) |
| 생성자 주입이 되는 필드 구분 | `@RequiredArgsConstructor`는 `private final` 필드를 **전부** 주입 대상으로 만든다 | `lombok` | 빈이 아닌 `record`를 `final`로 두면 컨텍스트 로드가 실패한다(`GroupBuyingCursor` 사례) |
| EC2에 SSH 없이 명령 실행 | SSM `send-command` + `AWS-RunShellScript` | AWS Systems Manager / EC2 역할에 `AmazonSSMManagedInstanceCore` | 인바운드 포트를 열지 않고 IAM 권한으로 제어. 명령은 비동기라 `get-command-invocation`으로 상태를 읽어야 한다 |
| 서버에서 앱을 상시 실행·재시작 | systemd 유닛(`EnvironmentFile`, `Restart=on-failure`) | `/etc/systemd/system/*.service` | 부팅 시 자동 시작, 비밀값은 권한 600의 환경 파일로 분리 |
| 배포가 잘못됐을 때 되돌리기 | 교체 전 `app.jar.prev` 백업 + 헬스체크 실패 시 복구 | `deploy.yml`의 서버 스크립트 | 헬스체크는 재시작 직후부터 최대 90초. 롤백 뒤에도 헬스체크를 돌려야 복구 성공을 안다 |
| GitHub Actions에서 AWS 인증 | 권장은 OIDC(키 없음). 불가하면 최소 권한 IAM 사용자 키를 Secrets에 | `aws-actions/configure-aws-credentials` | OIDC는 이 무료 플랜 계정에서 SCP로 막혀 있었다. 키 방식은 권한을 좁히고(S3 `app/*` 쓰기, 태그 조건 `ssm:resourceTag/Name`) 끝나면 삭제 |
| "권한이 있는데 거부"의 원인 찾기 | 오류 문구의 `explicit deny in a service control policy` | AWS Organizations SCP | 명시적 거부는 어떤 역할 권한으로도 뒤집을 수 없다. 계정 정책의 한계로 받아들이고 대안을 고른다 |
| 리소스를 만들고 지우는 일을 반복 가능하게 | 파이썬 스크립트(`bench.py`, `cd_env.py`)로 `up`/`down`/`status` | `load-tests/aws/` | 만들 때 상태 파일을 남기고, 지운 뒤 계정 조회로 남은 것이 0인지 확인 |
| JS 없이 CSS만 빌드해 쓰기 | Tailwind CSS v4 CLI로 빌드한 CSS를 커밋 | `frontend/` / `npm run build` | Java 쪽은 Node 없이 정적 파일만 제공. Preline의 의미 토큰(`bg-layer`, `border-line-3`)으로 다크 모드 색을 한곳에서 관리 |
| 스크롤 끝에 닿으면 다음 목록 불러오기 | `IntersectionObserver` + `rootMargin` | 브라우저 표준 API | 스크롤 이벤트를 계속 듣지 않고 "끝 표식이 보이면" 한 번 호출. `rootMargin`으로 미리 불러옴 |
| 서버가 준 문자열을 화면에 안전하게 넣기 | `textContent` | 브라우저 표준 API | `innerHTML`은 문자열 안의 태그를 실행해 XSS가 된다 |
| 클라이언트의 한글이 DB에서 깨질 때 | `mysql --default-character-set=utf8mb4` | MySQL 클라이언트 | 컨테이너의 `LANG`이 비어 있으면 클라이언트 기본이 `latin1`이라 한글이 이중 인코딩된다(Case 18) |
| 마크다운에서 범위(`30~40`)가 취소선으로 보일 때 | 숫자 범위에 en dash(`–`)를 쓴다 | GFM | 한 줄에 `~`가 두 개 이상이면 그 사이가 취소선이 된다 |
| URL·경로 같은 문자열 묶음을 이름 붙여 재사용 | `private static final String[] XXX_PATHS` + `requestMatchers(XXX_PATHS)` | Java 문법 / Spring Security | 의도를 이름으로 말하고, 여러 곳에서 쓰는 값을 한 곳에서 고친다. `static final`은 주입 대상이 아니다(`docs/study/spring_basics.md`) |
| N+1이 없는지 확인 | 건수를 달리해도 SELECT 수가 같음을 단언하는 테스트(Hibernate 통계) | `org.hibernate.stat.Statistics` | 결과는 맞게 나오고 느려지기만 해서 눈으로 못 잡는다(`docs/study/backend_problems_map.md`) |
| 서버 파일의 권한 읽기·고치기 | `ls -l`, `chmod 600`, `chown` | 리눅스 | 비밀번호가 든 환경 파일을 소유자만 읽게(`docs/study/linux_aws_basics.md`) |
| 내 데이터만 다루고 남의 데이터는 존재 여부도 숨기기 | 조회 조건에 소유자를 함께 넣는 한 번의 쿼리(`findByAddressNumAndUserUid`)로 찾고 없으면 404 | Spring Data 이름 규칙 쿼리 | 403과 404를 나누면 남의 리소스가 있음을 알려 준다(`docs/study/soft_delete_withdraw.md` §7) |
| 행을 지우지 않고 "삭제된 것처럼" 다루기 | 수동 `deletedAt`(soft delete) + 개인정보 익명화 | `users.deleted_at`(Flyway V8) / `User.withdraw` | 주문·결제가 외래키로 참조하고 기록을 보존해야 해서(§1–2) |
| 한 행만 읽고 바로 지울 때 / 여러 행을 한 번에 지울 때 | `repository.delete(entity)` / `@Modifying @Query("DELETE ...")` | Spring Data JPA | 벌크는 호출 즉시 SQL이 실행되어 `flush()`가 필요 없고, 영속성 컨텍스트의 엔티티와 어긋날 수 있다 |
| 같은 대상에 대한 서로 다른 요청을 직렬화하기 | 같은 행에 대한 비관적 잠금을 공유하고, 확인은 **잠금을 잡은 뒤에** | `@Lock(PESSIMISTIC_WRITE)` | 잠금 전에 확인하면 틈이 생긴다(탈퇴·주문 경합, §4) |
| 엔티티의 예외를 올바른 HTTP 상태로 내보내기 | 서비스가 확인해서 `BusinessException(ErrorCode)`로 번역 | `GlobalExceptionHandler` | 엔티티의 `IllegalStateException`은 `Exception.class` 핸들러에서 500이 된다(§5) |
| 토큰은 유효하지만 사용자가 더 이상 유효하지 않을 때 | 필터에서 `existsByUidAndDeletedAtIsNull`로 확인하고 인증을 세팅하지 않음 | `JwtAuthenticationFilter` | 모든 API를 한 곳에서 막는다. 비용은 요청당 기본 키 조회 1건(§6) |
| 롬복 생성자의 접근 수준 정하기 | `@NoArgsConstructor(access = PROTECTED)`(엔티티·요청 DTO), `@RequiredArgsConstructor`(빈) | `lombok` | `docs/study/spring_basics.md` §3 |
