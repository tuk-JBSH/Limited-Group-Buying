# 커서(keyset) 페이지네이션: offset과 무엇이 다르고, 무엇을 얻고 무엇을 못 얻었나

이 프로젝트의 `GET /api/v1/groupbuyings/feed`를 통해 정리한 노트. 코드는 `GroupBuyingService.getGroupBuyingFeed`, `GroupBuyingRepository`의 `...After` 쿼리, `GroupBuyingCursor`. 수치는 `docs/metrics.md`(원장)와 `docs/troubleshooting/level_1.md` Case 17·18에 있는 측정값만 쓴다.

## 1. offset 방식의 구조적 문제
- `LIMIT 20 OFFSET 1000`은 DB가 앞의 1,000행을 읽고 버린 뒤 20행을 준다. 깊은 페이지일수록 읽는 행이 `offset + 20`으로 늘어난다.
- 이 프로젝트의 측정(20만 건, Case 17): 상태가 ALL인 목록의 읽은 행은 0페이지 19, 50페이지 1,019, 199페이지 3,999였다.
- 건수(`COUNT`) 쿼리는 별개의 비용이다(`count_cache.md`).

## 2. 커서 방식의 아이디어
- "몇 번째부터"가 아니라 "마지막으로 본 항목 다음부터"를 조건으로 건다.
- 정렬 키가 `(start_at DESC, gid DESC)`이면, 마지막 항목이 `(c, g)`일 때 다음 페이지 조건은 이렇다.
  - `(start_at < :c) OR (start_at = :c AND gid < :g)`
- `gid`를 같이 쓰는 이유: `start_at`이 같은 행이 여럿일 수 있어서, 동점이면 `gid`로 순서를 확정해야 중복·누락이 없다.
- 상태 필터와 함께 쓰면 **괄호로 묶어야 한다**: `status 조건 AND (A OR (B AND C))`. 괄호가 없으면 `AND`가 `OR`보다 먼저 묶여 다른 조건이 된다.
- ENDED 목록은 정렬 기준이 `end_at`이라 커서 키도 `end_at`이다(다음 커서는 마지막 항목의 `endAt`, 그 외는 `startAt`).

## 3. 이 프로젝트의 구현 요약
| 항목 | 내용 |
|---|---|
| 커서 형식 | `ISO-LocalDateTime|gid`를 URL-safe Base64(패딩 없음)로 인코딩한 불투명 문자열 |
| 다음 페이지 판단 | `size + 1`개를 읽어 남으면 `hasNext = true`, 하나는 버림(건수 쿼리 없음) |
| 첫 페이지 | 기존 offset 쿼리를 정렬된 `Pageable`로 재사용 |
| 다음 페이지 | `...After` 쿼리(JPQL에 `ORDER BY`를 직접 씀, 정렬 없는 `PageRequest.of(0, size+1)`) |
| API | 기존 offset API는 유지하고 `/feed`를 추가(응답: `content`, `nextCursor`, `hasNext`) |
| 인덱스 | `(start_at)`, `(end_at)`, SOLD_OUT용 `(is_sold_out, start_at)` — 정렬 열이 인덱스 순서와 같아야 앞에서부터 읽고 멈춘다 |

## 코드 따라 읽기: 컨트롤러 → 서비스 → 저장소
`GET /api/v1/groupbuyings/feed?status=&size=&cursor=` 한 번이 지나가는 길이다.

1. **컨트롤러(`GroupBuyingController`):** `@RequestParam(required = false) String cursor`로 **문자열 그대로** 받아 서비스에 넘긴다. 컨트롤러는 커서가 무슨 모양인지 모른다(불투명). 파싱까지 하면 커서 형식이 바뀔 때 컨트롤러도 고쳐야 하고, 해석 실패라는 업무 규칙이 웹 계층에 새어 나간다. 값이 없으면 `null`이라 "첫 페이지"를 뜻한다.
2. **서비스(`getGroupBuyingFeed`):**
   - `size`가 1–100이 아니면 `INVALID_INPUT`.
   - `cursor`가 `null`이면 첫 페이지, 아니면 `GroupBuyingCursor.decode(cursor)`로 해석한다. 해석 실패(깨진 Base64, 형식 오류)는 `decode`가 `BusinessException(INVALID_INPUT)`으로 바꿔 던진다. `decode`와 `encode`를 서비스와 같은 패키지의 package-private으로 둬서 패키지 밖에서는 못 쓴다.
   - **id만 먼저 조회**한다(`findFirstPageIds` 또는 `findIdsAfter`). 요청 크기보다 1개 더(`size + 1`) 읽는다.
   - 읽은 id가 `size`보다 많으면 `hasNext = true`이고 앞의 `size`개만 응답에 쓴다.
   - `toListItems(ids, now)`가 그 id들로 엔티티와 연관(상품·판매자)을 **한 번에** 읽고(`join fetch`, `gid IN :gids`), `Map<gid, 엔티티>`로 만들어 **원래 id 순서대로** 응답 DTO를 만든다(`IN`은 순서를 보장하지 않기 때문).
   - 다음 커서는 "응답에 담은 마지막 항목"의 정렬 키(ENDED는 `endAt`, 그 외는 `startAt`)와 `gid`로 만든다. 마지막 페이지면 `null`.
3. **저장소(`GroupBuyingRepository`):** 상태별 `...After` 쿼리가 `(키 < :c OR (키 = :c AND gid < :g))`를 갖고, JPQL 안에 `ORDER BY`가 있다. 호출은 정렬 없는 `PageRequest.of(0, size + 1)`로 `LIMIT`만 건다.

**왜 id를 먼저, 엔티티를 나중에 읽나(Case 9–10).** 정렬·페이징을 하는 쿼리가 조인과 큰 행을 끌고 다니면 깊은 페이지에서 느려졌다. 인덱스로 id만 고른 뒤(지연 조인) 그 id 목록으로 연관을 한 번에 읽도록 바꿨다. 이 구조가 N+1도 막는다(쿼리 수가 건수와 무관).
**왜 건수 쿼리를 따로 두나.** 페이지 객체(`Page`)가 건수를 계산하는 쿼리를 자동으로 붙이기 때문에, 건수 비용을 따로 떼어 캐시하려고 id 조회(`List<Long>`)와 건수 쿼리(`findAllGid...Count`)를 분리했다(Case 14–15). 커서 API는 건수가 필요 없어서 `size + 1`만 읽는다.

## 4. 측정으로 확인한 것과 못 한 것
- **확인함:** 스크롤 세션(첫 페이지부터 위에서 아래로) 시뮬레이션에서 요청당 DB가 읽은 행이 offset 약 1,010에서 커서 약 46으로 줄었다(약 22배, 로컬 20만 건). AWS `db.t3.micro`에서도 `Innodb_rows_read` 증가량이 offset 37,108,508 대 cursor 1,628,804(첫 회차)로 같은 방향이었다.
- **확인하지 못함(정직하게):** 응답 시간·CPU는 로컬과 AWS micro에서 구분되지 않았다(요청률 최대 약 500/s 이하). 그래서 "커서가 응답을 빠르게 한다"고 주장하지 않는다. 읽은 행 수는 작업량이지 응답 시간이 아니다.
- **Case 17의 핵심 발견:** 깊은 offset 비용은 요청당 읽은 행의 약 13%뿐이었고, 대부분(약 68%·23%)은 ENDED·SOLD_OUT의 "활성 행 건너뛰기"였다. 그래서 커서보다 먼저 정렬·인덱스(V5·V6)를 고쳤다. **커서는 모든 문제의 해결책이 아니라 "깊은 offset" 문제의 해결책이다.**

## 5. 커서의 한계(설계에서 받아들인 것)
- 임의의 N번째 페이지로 점프할 수 없다(무한 스크롤에는 맞고 페이지 번호 UI에는 안 맞는다).
- 정렬 키가 바뀌면 커서가 무효가 된다(정렬 기준과 커서 키를 함께 바꿔야 한다).
- 새 항목이 위에 끼어들어도 이미 지나간 구간은 흔들리지 않지만, 정렬 키의 값이 바뀌는 항목은 중복·누락될 수 있다.
- 커서 해석에 실패하면 `INVALID_INPUT`(400)으로 응답한다(손상·변조 입력).

## 6. 테스트로 막은 것
- 상태 5종(전체·예정·진행 중·품절·종료) 각각에서 커서로 끝까지 따라간 결과가 offset으로 따라간 결과와 같은지, 상태별 목록이 전체를 빠짐없이 나누는지(`GroupBuyingKeysetQueryTest`).
- 서비스: 커서 순회와 offset 순회가 같은 결과, 마지막 페이지(`nextCursor` 없음), 정확히 딱 맞는 크기(`hasNext = false`), 정렬 키 순서, 잘못된 `size`·커서(`GroupBuyingFeedServiceTest`).
- 커서 인코딩: 마이크로초 보존, 초·나노초가 0인 값, 큰 `gid`, URL-safe 문자, 깨진 문자열·내용이 틀린 커서는 `INVALID_INPUT`(HTTP 400)(`GroupBuyingCursorTest`).
- 컨트롤러 계층 검증은 `GroupBuyingFeedControllerTest`.
- 변이 시험 중 ENDED 커서 조건을 바꿨더니 순회가 무한 루프가 된 적이 있어서, 순회 반복 횟수에 상한(`++guard < 1000`)을 두었다.

## 7. 면접 대비 한 줄 요약
"offset 대비 읽은 행이 깊이와 무관하게 일정해졌지만(약 22배 감소), 이 규모의 부하에서는 응답 시간 차이를 측정하지 못했습니다. 그래서 커서의 가치를 '깊은 페이지 확장성'으로 설명하고, 지연 개선은 주장하지 않습니다."
