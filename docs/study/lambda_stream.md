# 람다와 스트림 (이 프로젝트의 코드로 읽기)

## 1. 람다식 읽는 법
```java
.map(gb -> GroupBuyingListItemResponse.from(gb, now))
```
- 모양은 **`파라미터 -> 결과`**. 화살표 왼쪽은 "들어오는 값의 이름", 오른쪽은 "그 값으로 계산해서 돌려줄 것".
- `gb`는 **내가 정하는 이름**이다. 타입은 쓰지 않아도 컴파일러가 알아낸다 (여기서는 `Stream<GroupBuying>`의 한 건이라서 `GroupBuying`).
  - `x`, `g`, `groupBuying` 무엇이든 되고, 오른쪽에서 같은 이름으로 쓰면 된다.
  - **클래스 이름과 같은 이름을 쓰지 않는다.** `GroupBuying GroupBuying`처럼 타입과 변수가 같으면 둘이 헷갈리고, 대문자로 시작하는 변수는 자바 관례에도 어긋난다. 소문자로 시작하는 짧은 이름이 관례이다.
- 한 줄이면 `{}`와 `return`을 생략한다. 여러 줄이면 `x -> { ...; return 결과; }`.

## 2. 스트림 기본 3단계
```java
List<GroupBuyingListItemResponse> list = pages.getContent()   // 재료: List<GroupBuying>
        .stream()                                              // ① 시작: 스트림으로 만든다
        .map(gb -> GroupBuyingListItemResponse.from(gb, now))  // ② 중간 연산: 한 건씩 바꾼다
        .toList();                                             // ③ 끝: 결과를 List로 모은다
```
| 단계 | 하는 일 | 예 |
|---|---|---|
| ① 시작 | 컬렉션을 스트림으로 | `list.stream()` |
| ② 중간 연산 | 값을 바꾸거나 거름 (여러 개 이어 붙일 수 있음) | `map`, `filter` |
| ③ 끝 | 결과를 꺼냄 | `toList()`, `collect(...)`, `count()` |

- **중간 연산만으로는 아무 일도 일어나지 않는다.** 끝 연산이 호출될 때 비로소 처음부터 흘려보낸다(지연 실행). `map`만 쓰고 끝 연산이 없으면 `map` 안의 코드는 실행되지 않는다.
- 스트림은 **한 번만** 쓸 수 있다. 끝 연산을 한 뒤 같은 스트림을 다시 쓰면 오류가 난다.

## 3. `map`의 입력과 출력 타입
`map`은 `Stream<A>`의 각 원소를 함수로 바꿔서 `Stream<B>`로 만든다.
```
Stream<GroupBuying>  --map(gb -> 응답 DTO)-->  Stream<GroupBuyingListItemResponse>
```
- 입력 타입 `A` = `GroupBuying`(엔티티), 출력 타입 `B` = `GroupBuyingListItemResponse`(응답 DTO).
- 원소 개수는 그대로이고(건수가 줄지 않음) 각 원소의 **타입과 값**만 바뀐다. 건수를 줄이는 것은 `filter`이다.
- 서비스가 엔티티를 DTO로 바꾸는 가장 흔한 형태이다(엔티티를 컨트롤러로 올리지 않는다는 규칙과 이어짐).

## 4. 메서드 참조(`::`)로 줄여 쓸 수 있는 조건
```java
.map(AddressResponse::from)            // 가능: gb -> AddressResponse.from(gb) 와 같은 뜻
.map(gb -> GroupBuyingListItemResponse.from(gb, now))   // 불가: 인자가 둘이라서 ::로 못 줄임
```
- 줄일 수 있는 경우: **람다가 받은 인자를 그대로, 한 개만, 메서드에 넘길 때.** `x -> Foo.bar(x)`는 `Foo::bar`로 쓴다.
- 줄일 수 없는 경우: 인자를 하나 더 넘기거나(`from(gb, now)`), 인자를 가공해서 넘기거나, 여러 동작을 할 때.
- `AddressService`는 `AddressResponse.from(Address)` 하나라서 `::`로 줄였고, `GroupBuyingService`는 `from(gb, now)`라서 람다로 둔 것이다. IntelliJ가 "메서드 참조로 바꿀 수 있음"이라고 제안하면 이 조건을 확인한다(앞에서 `csrf -> csrf.disable()` 때와 같은 이야기).

## 5. 람다 안에서 바깥 변수를 쓰는 규칙
```java
LocalDateTime now = LocalDateTime.now();                                  // 바깥 변수
... .map(gb -> GroupBuyingListItemResponse.from(gb, now)) ...             // 람다 안에서 사용
```
- 람다 안에서 쓰는 바깥 지역 변수는 **값이 한 번 정해진 뒤 바뀌지 않아야 한다**(`final`이거나 실질적으로 `final`, *effectively final*). `now`를 나중에 다시 대입하면 컴파일 오류가 난다.
- 이 규칙이 좋은 점은 **쿼리와 응답 변환이 같은 `now`를 쓰게 만든다**는 것이다. 람다마다 `LocalDateTime.now()`를 따로 부르면 경계 순간에 필터는 `ONGOING`인데 응답 상태는 `ENDED`인 항목이 생길 수 있다.

## 6. 자주 하는 실수
| 실수 | 증상 |
|---|---|
| `map`만 쓰고 끝 연산이 없음 | 아무것도 실행되지 않음 |
| 람다 파라미터에 클래스와 같은 이름 | 읽기 어렵고 관례 위반 |
| 람다 안에서 바깥 변수를 바꾸려 함 | "effectively final이어야 함" 컴파일 오류 |
| 건수를 줄이려고 `map`을 씀 | `filter`를 써야 함 |
| 지연 로딩 객체를 트랜잭션 밖의 `map`에서 읽음 | `LazyInitializationException` (변환은 서비스 안에서) |
