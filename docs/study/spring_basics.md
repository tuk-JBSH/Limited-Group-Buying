# Spring 기초 몇 가지: 생성자 주입과 상수화 기법

## 1. `@RequiredArgsConstructor`가 만드는 것
- 롬복이 **`final` 인스턴스 필드 전부**를 받는 생성자를 만든다. Spring은 생성자가 하나면 그 매개변수를 전부 빈으로 찾아 주입한다.
- 그래서 `private final` 필드는 **전부 빈이어야 한다.** `GroupBuyingCursor`(`record`, 빈이 아님)를 서비스의 `private final` 필드로 넣었더니 "빈을 찾을 수 없다"로 컨텍스트가 뜨지 않았다. 값 객체는 필드가 아니라 메서드의 지역 변수·매개변수로 쓴다.
- **`static final`은 인스턴스 필드가 아니므로 주입 대상이 아니다.** 상수는 안심하고 둔다.

## 2. 상수화 기법: `private static final String[]`
`SecurityConfig`가 쓰는 방식이다.
```java
private static final String[] SWAGGER_PATHS   = {"/swagger-ui.html", "/swagger-ui/**", "/api-docs/**"};
private static final String[] API_PUBLIC_PATHS = {"/api/v1/auth/**"};
private static final String[] ACTUATOR_PATHS  = {"/actuator/health", "/actuator/health/**"};
private static final String[] FEED_FRONT_PATHS = {"/feed-demo.html", "/feed-demo/**"};
...
.requestMatchers(SWAGGER_PATHS).permitAll()
```
- **왜:**
  1. **이름이 의도를 말한다.** `permitAll` 줄만 읽어도 "스웨거 경로", "헬스체크 경로"인지 보인다. 문자열을 줄마다 흩어 쓰면 의미가 코드에 묻힌다.
  2. **한 곳만 고친다.** 같은 경로가 여러 곳(보안 설정, 테스트, 문서)에 쓰이면 오타·누락이 생긴다. 상수 하나를 참조하면 변경이 한 곳이다.
  3. **`requestMatchers(String...)`가 가변 인자라서** 배열을 그대로 넘길 수 있다. 경로가 여러 개인 묶음에 알맞다.
  4. **오타를 컴파일 단계에서 줄인다.** 이름을 잘못 쓰면 컴파일 오류가 난다. 문자열 오타는 실행해 봐야 안다.
- **주의:**
  - 배열은 요소를 바꿀 수 있다(`final`은 참조만 고정). `private`으로 두어 밖에서 못 바꾸게 한다. 외부에 공개해야 하면 `List.of(...)`(불변)를 쓴다.
  - 상수가 다른 설정과 **맞아야 하는 값**이면 그 사실을 주석으로 남긴다(예: 스웨거 경로는 `application.yml`의 `springdoc` 설정과 일치해야 한다).
  - 규칙 순서는 그대로 중요하다: `permitAll`은 `anyRequest().authenticated()`보다 **앞**에 쓴다(위에서부터 첫 일치).
- **같은 기법의 다른 사례(이 프로젝트):**
  - `GroupBuyingService`의 `ENDED_SORT`, `NOT_ENDED_SORT`(`Sort` 상수): 쿼리마다 정렬을 새로 만들지 않고 이름 있는 상수로 재사용.
  - `GroupBuyingCountCache`의 `CacheKey`(`private enum`): `null`을 키로 쓸 수 없어서 의미를 가진 전용 키를 둠. 선택지 비교, `valueOf(status.name())`의 약한 고리와 보완 테스트는 `docs/study/count_cache.md` §8.
  - 에러 코드는 `ErrorCode` `enum`에 모아 상태 코드·메시지를 한 곳에서 관리.
- **언제 상수로 올리고 언제 두는가:** 같은 값이 두 번 이상 쓰이거나, 값에 이름을 붙이면 읽기 쉬워질 때 올린다. 한 번만 쓰이고 뜻이 자명하면(`"/"`처럼) 그대로 둬도 된다.
