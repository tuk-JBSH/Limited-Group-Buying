# 📡 REST API 규격 및 DTO 명세서 (API Specification v1.0)

> **Document Version:** API Specification v1.0  
> **Last Updated:** 2026-08-21  
> **Related Document:** [Pure PRD v1.0 (docs/requirements_v0.1.md)](../docs/requirements_v0.1.md)  
> **Scope:** 클라이언트-서버 간 HTTP 엔드포인트, Request/Response DTO, 상태 코드 및 커스텀 에러 규격 명세  

---

## 1. 공통 규격 및 정책 (Common Conventions)

### 1.1 기본 정보
* **Base URL:** `/api/v1`
* **Content-Type:** `application/json; charset=UTF-8`
* **인증 방식:** `Authorization: Bearer <JWT_TOKEN>` (인증 필요 API 대상)

### 1.2 RESTful URI 리소스 설계 원칙
* **인증 기반 본인 리소스 조회:** URL 경로에 `/my` 같은 비표준 동사를 배제하고, 표준 컬렉션 URI(`GET /api/v1/orders`)로 요청합니다. 서버는 보안 컨텍스트(JWT)의 `uid`를 확인하여 요청자 본인의 데이터만 필터링합니다.
* **계층적/관리자 리소스 조회:** 특정 사용자의 서브 리소스를 조회할 때는 부모-자식 관계의 표준 REST 경로(`GET /api/v1/users/{uid}/orders`)를 제공하며, 관리자(`ADMIN`) 또는 해당 권한 소유자만 접근을 허용합니다. (현재 이 경로는 **미구현**입니다.)

### 1.3 공통 응답 포맷 (Common Response Envelope)

모든 API 응답은 일관된 처리를 위해 공통 Wrapper 포맷을 사용합니다.

#### 성공 응답 (Success Response)
```json
{
  "success": true,
  "data": { ... },
  "error": null
}
```

#### 실패 응답 (Error Response)
```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "OUT_OF_STOCK",
    "message": "준비된 재고가 모두 소진되었습니다.",
    "timestamp": "2026-08-21T10:00:05.123456"
  }
}
```

### 1.4 표준 HTTP 상태 코드 매핑

| Status Code | 용도 | 설명 |
| :--- | :--- | :--- |
| **200 OK** | 요청 성공 | 조회, 수정, 취소 성공 |
| **201 Created** | 리소스 생성 성공 | 회원가입, 주문 생성, 결제 승인 완료 |
| **400 Bad Request** | 유효성 검증 실패 / 정책 위반 | 요청 파라미터 누락, 판매 기간 아님, 구매 한도 초과 등 |
| **401 Unauthorized** | 인증 실패 | 토큰 미제출 또는 만료/유효하지 않은 토큰 |
| **403 Forbidden** | 권한 없음 | 일반 사용자의 타인 주문/관리자 전용 API 접근 등 |
| **404 Not Found** | 리소스 없음 | 대상 상품, 공동구매, 주문 번호가 존재하지 않음 |
| **409 Conflict** | 동시성 경합 / 리소스 상태 충돌 | 재고 부족(품절), 중복 요청, 이미 확정/취소된 주문 상태 변경 시도 |
| **500 Internal Server Error** | 서버 내부 오류 | 예상치 못한 시스템 예외 발생 |

---

## 2. 회원 및 판매자 도메인 (Auth & User / Seller API)

### 2.1 [POST] 회원가입 (F-AUTH-01)
* **Endpoint:** `POST /api/v1/auth/signup`
* **설명:** 신규 사용자 계정을 생성합니다.
* **Request Body:**
```json
{
  "email": "buyer1@example.com",
  "password": "Password123!",
  "name": "홍길동"
}
```
* **Response (201 Created):**
```json
{
  "success": true,
  "data": {
    "uid": 1,
    "email": "buyer1@example.com",
    "name": "홍길동",
    "createdAt": "2026-08-21T09:00:00"
  },
  "error": null
}
```

* **검증 규칙 (Request):**

| 필드 | 규칙 |
| :--- | :--- |
| `email` | 필수, `@`를 포함한 문자열, 최대 100자 |
| `password` | 필수, 8자 이상 20자 이하, 영문과 숫자를 각각 1자 이상 포함 |
| `name` | 필수, 공백만으로 구성 불가, 최대 50자 |

* **비밀번호 등급 정책:** 가입 허용 최소 조건을 통과한 비밀번호의 안전도를 다음과 같이 구분한다.

| 등급 | 조건 |
| :--- | :--- |
| 약함 (`WEAK`) | 8~20자, 영문+숫자 (가입 허용 최소 조건) |
| 권장 (`RECOMMENDED`) | 8~20자, 영문+숫자+특수문자 |

* **실패 응답:** `400 INVALID_INPUT` (검증 규칙 위반), `409 DUPLICATE_EMAIL` (이미 가입된 이메일)

### 2.2 [POST] 로그인 (F-AUTH-01)
* **Endpoint:** `POST /api/v1/auth/login`
* **설명:** 이메일/비밀번호로 로그인하고 인증 토큰을 발급받습니다.
* **Request Body:**
```json
{
  "email": "buyer1@example.com",
  "password": "Password123!"
}
```
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiIsIn...",
    "tokenType": "Bearer",
    "expiresIn": 3600
  },
  "error": null
}
```

* **실패 응답:** `400 INVALID_INPUT`, `401 INVALID_CREDENTIALS`
* **토큰 정책 (2026-10-10 결정):**
  * 액세스 토큰만 발급한다 (리프레시 토큰 없음, 필요 시 확장).
  * 만료는 `expiresIn`(초) = 3600. 서명 알고리즘은 HS256, 비밀키는 환경변수로 주입한다.
  * 토큰의 subject는 `uid`이고, 역할은 `role` 클레임(`USER`/`SELLER`)으로 담는다 (2026-10-19 확정, S4). 역할의 기준은 DB(`USER.role`)이며 **로그인 시점**에 토큰에 담긴다. 판매자 등록 후에는 **다시 로그인해야** 토큰에 `SELLER`가 반영된다 (기존 토큰은 만료 시까지 `USER`).
  * `INVALID_CREDENTIALS`는 이메일 없음과 비밀번호 불일치를 구분하지 않고 같은 응답을 준다 (계정 존재 여부 노출 방지).
  * 인증이 필요한 API에서 토큰이 없거나 만료·위조된 경우 `401`을 `ApiResponse` 형식으로 응답한다.

### 2.3 [POST] 판매자 등록
* **Endpoint:** `POST /api/v1/users/sellers`
* **설명:** 일반 사용자가 사업자 정보를 등록하여 `SELLER` 역할을 획득합니다 (`USER 1 : 0..1 SELLER`).
* **Request Body:**
```json
{
  "businessNum": "123-45-67890",
  "storeName": "테크스토어"
}
```
* **검증 규칙 (2026-10-19 결정):** `businessNum`은 필수, `123-45-67890` 형식(숫자 3-2-5, 하이픈 포함). `storeName`은 필수(공백 불가), 최대 100자 (가정값).
* **처리:** 등록 성공 시 해당 사용자의 `role`이 `SELLER`로 변경된다 (같은 트랜잭션).
* **Response (201 Created):**
```json
{
  "success": true,
  "data": {
    "sid": 1,
    "businessNum": "123-45-67890",
    "storeName": "테크스토어"
  },
  "error": null
}
```
* **참고:** 소유자(`uid`)는 응답에 포함하지 않는다 (본인 리소스, 배송지 응답과 동일한 원칙).
* **실패 응답:** `400 INVALID_INPUT`, `401 UNAUTHORIZED`, `409 ALREADY_SELLER` (이미 판매자로 등록된 사용자), `409 DUPLICATE_BUSINESS_NUM` (이미 등록된 사업자등록번호)

### 2.4 [POST] 배송지 등록
* **Endpoint:** `POST /api/v1/users/addresses`
* **Request Body:**
```json
{
  "address": "서울특별시 강남구 테헤란로 123 4층"
}
```
* **검증 규칙 (2026-10-15 결정):** `address`는 필수(공백만 있는 값 불가), 최대 255자. 등록 개수 제한과 중복 주소 제한은 두지 않는다.
* **Response (201 Created):**
```json
{
  "success": true,
  "data": {
    "addressNum": 101,
    "address": "서울특별시 강남구 테헤란로 123 4층"
  },
  "error": null
}
```
* **참고:** 소유자(`uid`)는 응답에 포함하지 않는다. 배송지는 인증 토큰의 사용자 본인 것만 다루므로 URL이나 응답에 `uid`를 노출하지 않는다.
* **실패 응답:** `400 INVALID_INPUT` (검증 규칙 위반), `401 UNAUTHORIZED` (토큰 없음 또는 만료·위조)

### 2.5 [GET] 내 배송지 목록 조회
* **Endpoint:** `GET /api/v1/users/addresses`
* **설명:** 인증 토큰의 사용자가 등록한 배송지 목록을 조회합니다.
* **Response (200 OK):**
```json
{
  "success": true,
  "data": [
    {
      "addressNum": 101,
      "address": "서울특별시 강남구 테헤란로 123 4층"
    }
  ],
  "error": null
}
```
* **참고:** 등록한 배송지가 없으면 `data`는 빈 배열(`[]`)이며 `200 OK`이다. 정렬은 등록 순서(`addressNum` 오름차순)로 한다.
* **실패 응답:** `401 UNAUTHORIZED` (토큰 없음 또는 만료·위조)

### 2.6 [DELETE] 회원 탈퇴 (soft delete, 설계 2026-11-20, 구현은 슬라이스 1–3으로 진행)
* **Endpoint:** `DELETE /api/v1/users/me`
* **설명:** 인증 토큰의 사용자가 탈퇴합니다. 주문·결제 기록을 보존해야 하고 `orders.uid` 등이 `users`를 참조하므로 **행을 삭제하지 않고** 개인정보를 익명화한 뒤 `deleted_at`을 기록합니다(soft delete). 경로에 `uid`를 받지 않아 본인만 탈퇴할 수 있습니다.
* **Request Body:** 없음
* **처리 규칙(가정값):**
  1. 진행 중인 주문(`ORDER_CREATED`, `PAYMENT_COMPLETED`)이 하나라도 있으면 거절합니다(`409 HAS_ACTIVE_ORDER`). 자동 취소로 재고를 되돌리는 경로는 경합을 새로 만들기 때문에 이 범위에서는 하지 않습니다.
  2. 판매자인 경우 `now < endAt`인 공동구매가 하나라도 있으면 거절합니다(`409 HAS_ACTIVE_GROUPBUYING`).
  3. 익명화: `email`은 `deleted-{uid}@deleted.invalid`, `name`은 `탈퇴한 회원`, `password`는 무작위 값의 해시(로그인 불가), `deleted_at`은 탈퇴 시각. `role`과 `uid`는 그대로 둡니다. 이메일을 바꾸므로 같은 이메일로 다시 가입할 수 있습니다(`uk_users_email`과 충돌하지 않음).
  4. 배송지(`address`)는 개인정보라 모두 삭제합니다(주문은 배송지를 문자열로 복사해 갖고 있어 영향 없음).
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "withdrawnAt": "2026-11-20T15:30:00"
  },
  "error": null
}
```
* **로그인과 토큰 (구현 완료):**
  * 탈퇴한 사용자는 로그인할 수 없습니다. 원래 이메일은 익명화로 사라졌고(`401 INVALID_CREDENTIALS`), 익명 이메일은 아무도 모르는 비밀번호라서 마찬가지로 실패합니다. `AuthService`에는 별도 확인을 두지 않았습니다.
  * 이미 발급된 JWT는 서명상 유효하므로, `JwtAuthenticationFilter`가 토큰이 유효할 때 **요청마다 사용자가 존재하고 탈퇴하지 않았는지 DB에서 확인**하고, 아니면 인증을 세팅하지 않아 보호된 API가 `401 UNAUTHORIZED`가 됩니다. 인증이 필요한 모든 요청에 기본 키 조회 1건이 추가됩니다(전후 성능은 측정하지 않았고, 쿼리 수 테스트의 기대값에 +1로 반영).
  * 필터를 통과한 직후 탈퇴가 끼어드는 틈을 막기 위해 `createOrder`와 탈퇴 서비스도 사용자 행 잠금 직후 탈퇴 여부를 다시 확인합니다(동시성 테스트로 검증).
* **판매자 정보:** 판매자 행(`seller`)의 처리(사업자등록번호 재사용 여부)는 미정이며 구현 때 결정합니다.
* **실패 응답:** `401 UNAUTHORIZED`, `409 HAS_ACTIVE_ORDER`, `409 HAS_ACTIVE_GROUPBUYING`

### 2.7 [DELETE] 배송지 삭제 (설계 2026-11-22)
* **Endpoint:** `DELETE /api/v1/users/addresses/{addressNum}`
* **설명:** 인증 토큰의 사용자가 등록한 배송지 하나를 삭제합니다. 주문은 배송지를 `deliveryAddress` 문자열로 복사해 갖고 있으므로 배송지를 지워도 기존 주문에는 영향이 없습니다.
* **Request Body:** 없음
* **Response (200 OK):** 삭제된 배송지를 돌려줍니다.
```json
{
  "success": true,
  "data": {
    "addressNum": 101,
    "address": "서울특별시 강남구 테헤란로 123 4층"
  },
  "error": null
}
```
* **본인 것만 다룹니다(§1.1):** 존재하지 않는 `addressNum`과 **다른 사용자의 배송지는 구분하지 않고 둘 다 `404 RESOURCE_NOT_FOUND`**로 응답합니다(다른 사용자의 배송지가 존재하는지 알려 주지 않기 위함). 삭제는 한 번만 성공하고 같은 요청을 다시 보내면 `404`입니다.
* **실패 응답:** `400 INVALID_INPUT` (`addressNum`이 숫자가 아님), `401 UNAUTHORIZED`, `404 RESOURCE_NOT_FOUND`

---

## 3. 상품 및 공동구매 도메인 (Product & Group Buying API)

### 3.1 [POST] 상품 등록 (F-PROD-01)
* **Endpoint:** `POST /api/v1/products`
* **설명:** 판매자가 신규 상품을 등록하고 본인의 취급 상품 목록(`PRODUCT_SELLER`)에 등록합니다.
* **Request Body:**
```json
{
  "name": "아티스트 한정판 LP 앨범",
  "category": "ALBUM",
  "basePrice": 150000,
  "description": "180g 블랙 비닐 한정판 LP, 시리얼 넘버링 포함"
}
```
* **Response (201 Created):**
```json
{
  "success": true,
  "data": {
    "pid": 10,
    "name": "아티스트 한정판 LP 앨범",
    "category": "ALBUM",
    "basePrice": 150000,
    "description": "180g 블랙 비닐 한정판 LP, 시리얼 넘버링 포함"
  },
  "error": null
}
```
* **권한:** `SELLER` 역할을 가진 사용자만 호출할 수 있다 (토큰의 `role` 클레임 기준).
* **검증 규칙 (2026-10-19 결정):** `name` 필수·최대 100자, `category` 필수(`ALBUM`/`GOODS`), `basePrice` 필수·1~9,999,999(정수, 금액 상한은 모든 API에서 9,999,999원), `description` 선택·최대 1000자 (가정값).
* **처리:** 상품을 저장하고 요청한 판매자와의 취급 관계(`PRODUCT_SELLER`)를 함께 저장한다 (같은 트랜잭션). 상품은 판매자 여러 명이 취급할 수 있는 구조(N:M)이나, 이 API는 **신규 상품을 만들면서 요청자 한 명과만** 매핑한다. 이미 있는 상품을 다른 판매자의 취급 목록에 추가하는 API(예: `POST /api/v1/products/{pid}/sellers`)는 **시간이 남으면 구현할 예정**이며(S4 필수 범위 아님), 그 전까지는 같은 상품을 각자 등록하면 중복 상품이 생긴다.
* **실패 응답:** `400 INVALID_INPUT`, `401 UNAUTHORIZED`, `403 FORBIDDEN_ACCESS` (`SELLER`가 아닌 사용자)

### 3.2 [POST] 공동구매 개설 (F-GB-01)
* **Endpoint:** `POST /api/v1/groupbuyings`
* **설명:** 판매자가 취급 상품에 대해 회차, 한정 수량, 할인가, 오픈/마감 일시를 지정하여 공동구매를 개설합니다.
* **Request Body:**
```json
{
  "pid": 10,
  "round": 1,
  "qtyLimited": 100,
  "priceGroupbuying": 99000,
  "startAt": "2026-08-21T10:00:00",
  "endAt": "2026-08-21T18:00:00"
}
```
* **권한:** `SELLER` 역할만 호출할 수 있다. 개설 대상 상품은 **요청한 판매자가 취급하는 상품**(`PRODUCT_SELLER`)이어야 한다.
* **검증 규칙 (2026-10-28 확정, 범위는 가정값):** `pid` 필수·1 이상. `round` 필수·1–99. `qtyLimited` 필수·1–99,999. `priceGroupbuying` 필수·1–9,999,999이며 상품 기본가(`basePrice`) 이하. `startAt`·`endAt` 필수(ISO-8601 날짜시간, 예 `2026-08-21T10:00:00`), `startAt`은 `endAt`보다 이전, `endAt`은 현재 시각 이후 (`startAt`은 과거여도 되며 이 경우 개설 즉시 진행 중). 검증 실패는 모두 `400 INVALID_INPUT`이다 (`INVALID_PERIOD`는 주문 시점의 판매 기간 오류 전용). 기본가 초과 여부와 `pid` 존재·취급 여부는 서비스에서 확인한다.
* **할인율:** `discountRate`는 요청에서 받지 않고 서버가 `(basePrice - priceGroupbuying) / basePrice × 100`을 소수 첫째 자리로 반올림해 계산·저장한다.
* **중복 규칙:** 같은 판매자가 같은 상품에 같은 회차(`round`)를 두 번 개설할 수 없다 (`(sid, pid, round)` UNIQUE).
* **Response (201 Created):**
```json
{
  "success": true,
  "data": {
    "gid": 1,
    "sid": 1,
    "pid": 10,
    "round": 1,
    "qtyLimited": 100,
    "qtySold": 0,
    "priceGroupbuying": 99000,
    "discountRate": 34.0,
    "startAt": "2026-08-21T10:00:00",
    "endAt": "2026-08-21T18:00:00",
    "status": "UPCOMING"
  },
  "error": null
}
```
* **실패 응답:** `400 INVALID_INPUT`, `401 UNAUTHORIZED`, `403 FORBIDDEN_ACCESS` (`SELLER`가 아니거나 취급하지 않는 상품), `404 RESOURCE_NOT_FOUND` (존재하지 않는 `pid`), `409 DUPLICATE_ROUND` (이미 개설된 회차)

### 3.3 [GET] 공동구매 목록 조회 (F-GB-02)
* **Endpoint:** `GET /api/v1/groupbuyings`
* **Query Parameters:**
  * `status`: `UPCOMING` | `ONGOING` | `SOLD_OUT` | `ENDED` (Optional, 기본값: 전체)
  * `page`: 페이지 번호 (0-indexed, 기본값: `0`)
  * `size`: 페이지 크기 (기본값: `20`, 최대 `100`)
* **인증:** 로그인한 사용자(`USER`, `SELLER`)가 조회할 수 있다.
* **정렬:** 시작 일시(`startAt`) 내림차순 (최근에 시작하는 공동구매가 먼저). **단 `status=ENDED`일 때는 종료 일시(`endAt`) 내림차순**(최근에 끝난 공동구매가 먼저)이며, 종료 일시가 같으면 `gid` 내림차순이다 (2026-11-17 변경: 종료된 목록은 "최근 종료 순"이 자연스럽고, 인덱스로 처음부터 읽을 수 있어 요청당 DB 읽기를 줄인다. Case 17 참고).
* **상태 판정:** `status`는 저장값이 아니라 **현재 시각과 재고로 계산한 유효 상태**로 응답·필터링한다 (아래 §3.4 참고).
* **상태별 조회 조건 (2026-10-30 확정, `now`는 요청 시각):** `UPCOMING` = `now < startAt` 이고 `qtySold < qtyLimited` (§3.4의 판정 순서에 따라 품절이면 시작 전이라도 `SOLD_OUT`) / `ONGOING` = `startAt ≤ now < endAt` 이고 `qtySold < qtyLimited` / `SOLD_OUT` = `now < endAt` 이고 `qtySold ≥ qtyLimited` / `ENDED` = `now ≥ endAt`. 한 공동구매는 정확히 하나의 상태에 속한다. `SOLD_OUT`은 결제 만료로 재고가 복구되면 `ONGOING`으로 돌아갈 수 있으므로 `ENDED`와 구분한다.
* **참고:** `remainingQty`는 저장하지 않고 응답 시 `qtyLimited - qtySold`로 계산한다.
* **건수의 신선도 (2026-11-15):** `totalElements`(와 이를 쓰는 `totalPages`)는 상태별로 최대 5초(`groupbuying.list.count-ttl-ms`, 0이면 매번 계산) 캐시한 값이라 **최대 TTL만큼 오래될 수 있다**. 목록(`content`)은 항상 최신이다. 덜 찬 마지막 페이지에서 목록이 캐시된 건수보다 많으면 건수는 `pageNumber × pageSize + content 개수`로 올려 잡힌다(삭제로 건수가 줄어든 경우는 TTL이 지나야 반영된다).
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "content": [
      {
        "gid": 1,
        "round": 1,
        "product": {
          "pid": 10,
          "name": "아티스트 한정판 LP 앨범",
          "basePrice": 150000
        },
        "storeName": "테크스토어",
        "qtyLimited": 100,
        "qtySold": 45,
        "remainingQty": 55,
        "priceGroupbuying": 99000,
        "discountRate": 34.0,
        "startAt": "2026-08-21T10:00:00",
        "endAt": "2026-08-21T18:00:00",
        "status": "ONGOING"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "error": null
}
```
* **실패 응답:** `400 INVALID_INPUT` (잘못된 `status` 값, 음수 `page`, 범위를 벗어난 `size`), `401 UNAUTHORIZED`

### 3.3-1 [GET] 공동구매 목록 조회, 커서 방식 (무한 스크롤) (F-GB-02 확장, 2026-11-17)
* **Endpoint:** `GET /api/v1/groupbuyings/feed` (기존 §3.3의 offset 방식은 그대로 유지한다.)
* **Query Parameters:** `status`(`UPCOMING` | `ONGOING` | `SOLD_OUT` | `ENDED`, 선택, 기본 전체), `size`(기본 `20`, 최대 `100`), `cursor`(선택, 없으면 첫 페이지)
* **인증:** 로그인한 사용자(`USER`, `SELLER`).
* **정렬:** `status=ENDED`는 종료 일시(`endAt`) 내림차순, 그 밖은 시작 일시(`startAt`) 내림차순이며 **동점은 `gid` 내림차순**이다.
* **커서:** 응답의 `nextCursor`를 그대로 다음 요청의 `cursor`로 보낸다. 서버가 만든 **불투명한 문자열**(내부는 마지막 항목의 정렬 기준 시각과 `gid`)이라 클라이언트가 해석하거나 만들지 않는다. `status`를 바꾸면 `cursor`는 새로 시작한다.
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "content": [ ... ],
    "nextCursor": "MjAyNi0xMS0xN1QxMjowMDowMC4xMjM0NTZ8NDI",
    "hasNext": true
  },
  "error": null
}
```
* **마지막 페이지:** `hasNext`는 `false`, `nextCursor`는 `null`(키는 그대로 있다), `content`에는 남은 항목이 담긴다.
* **offset 방식과의 차이:** `totalElements`, `totalPages`, `pageNumber`가 없고 임의 페이지로 이동할 수 없다. 대신 깊이와 상관없이 응답 비용이 일정하다(Case 17).
* **일관성:** 상태(`UPCOMING`/`ONGOING` 등)는 요청 시각 기준으로 계산하므로, 스크롤하는 동안 항목의 상태가 바뀌면(예: 진행 중 → 종료) 다음 페이지에서 그 항목이 빠지거나 다른 상태 목록에 나타날 수 있다.
* **실패 응답:** `400 INVALID_INPUT` (잘못된 `status`, `cursor`, 범위를 벗어난 `size`), `401 UNAUTHORIZED`

### 3.4 [GET] 공동구매 상세 조회 (F-GB-03)
* **Endpoint:** `GET /api/v1/groupbuyings/{gid}`
* **인증:** 로그인한 사용자(`USER`, `SELLER`)가 조회할 수 있다.
* **유효 상태 판정 (2026-10-27 결정):** 현재 시각 `now`와 재고로 계산한다. ① `now ≥ endAt`이면 `ENDED` ② 아니면 `qtySold ≥ qtyLimited`이면 `SOLD_OUT` ③ 아니면 `now < startAt`이면 `UPCOMING` ④ 그 외 `ONGOING`. (`ENDED`가 가장 우선이며, 품절 상태에서도 마감 시각이 지나면 `ENDED`.)
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "gid": 1,
    "round": 1,
    "product": {
      "pid": 10,
      "name": "아티스트 한정판 LP 앨범",
      "basePrice": 150000,
      "description": "180g 블랙 비닐 한정판 LP, 시리얼 넘버링 포함"
    },
    "seller": {
      "sid": 1,
      "storeName": "테크스토어"
    },
    "qtyLimited": 100,
    "qtySold": 45,
    "remainingQty": 55,
    "priceGroupbuying": 99000,
    "discountRate": 34.0,
    "startAt": "2026-08-21T10:00:00",
    "endAt": "2026-08-21T18:00:00",
    "status": "ONGOING"
  },
  "error": null
}
```
* **실패 응답:** `401 UNAUTHORIZED`, `404 RESOURCE_NOT_FOUND` (존재하지 않는 `gid`)

---

## 4. 주문 도메인 (Order API)

### 4.1 [POST] 주문 생성 및 재고 선차감 요청 (F-ORD-01)
* **Endpoint:** `POST /api/v1/orders`
* **설명:** 잔여 재고를 검증하고 재고를 선차감(`qty_sold` 증가)한 후 5분 결제 대기 상태(`ORDER_CREATED`)의 주문을 생성합니다.
* **Request Body:**
```json
{
  "gid": 1,
  "qty": 1,
  "deliveryAddress": "서울특별시 강남구 테헤란로 123 4층"
}
```
* **Response (201 Created):**
```json
{
  "success": true,
  "data": {
    "oid": 10001,
    "gid": 1,
    "deliveryAddress": "서울특별시 강남구 테헤란로 123 4층",
    "qty": 1,
    "unitPrice": 99000,
    "totalAmount": 99000,
    "orderStatus": "ORDER_CREATED",
    "createdAt": "2026-08-21T10:05:00",
    "expiresAt": "2026-08-21T10:10:00"
  },
  "error": null
}
```

* **인증:** JWT 필요(일반 사용자 모두 가능). 주문자는 토큰의 `uid`로 정하며 요청 본문으로 받지 않는다(응답에도 `uid`를 싣지 않음).
* **검증 규칙 (2026-11-01 확정, 가정값):** `gid` 필수·1 이상. `qty` 필수·1 이상이며 **1인당 최대 수량(현재 1, 서비스의 상수)을 넘으면 `400 EXCEEDED_MAX_QUANTITY`** (DB는 제한 없이 저장, 정책 변경 시 상수만 수정). `deliveryAddress` 필수·255자 이하, 주문 시점의 문자열을 그대로 저장한다(이후 주소가 바뀌어도 주문은 그대로). `unitPrice`는 서버가 공동구매의 `priceGroupbuying`으로, `totalAmount`는 `unitPrice × qty`로 계산하며 `expiresAt`은 `createdAt` + 5분이다.
* **서비스 확인 순서:** ① `gid` 존재(`404 RESOURCE_NOT_FOUND`) ② 같은 사용자의 같은 공동구매에 진행 중(`ORDER_CREATED`/`PAYMENT_COMPLETED`)인 주문이 있으면 새로 만들지 않고 **기존 주문을 `200 OK`로 반환**(중복 요청 멱등, 요구사항 §6) ③ 판매 기간 아님(`400 INVALID_PERIOD`) ④ 수량 초과(`400 EXCEEDED_MAX_QUANTITY`, 위반 시 서버 `warn` 로그) ⑤ 재고 부족(`409 OUT_OF_STOCK`) → 통과하면 `qtySold`를 `qty`만큼 증가시키고 주문 저장. `CANCELLED`된 주문은 진행 중으로 보지 않아 다시 주문할 수 있다.
* **실패 응답:** `400 INVALID_INPUT`, `400 INVALID_PERIOD`, `400 EXCEEDED_MAX_QUANTITY`, `401 UNAUTHORIZED`, `404 RESOURCE_NOT_FOUND`, `409 OUT_OF_STOCK`
* **참고(동시성):** 이 단계는 락 없이 구현한다. 같은 사용자의 동시 중복 요청과 재고 오버셀은 S8에서 재현·해결한다.

### 4.2 [GET] 내 주문 목록 조회 (F-ORD-02)
* **Endpoint:** `GET /api/v1/orders`
* **설명:** **인증된 사용자 본인**의 주문 목록을 조회합니다. URL에 `uid`를 노출하지 않고, 서버에서 JWT 인증 토큰의 `uid`를 추출하여 해당 사용자의 주문 목록만 안전하게 반환합니다.
* **Query Parameters:**
  * `page`: 페이지 번호 (기본값: `0`)
  * `size`: 페이지 크기 (기본값: `20`)
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "content": [
      {
        "oid": 10001,
        "gid": 1,
        "productName": "아티스트 한정판 LP 앨범",
        "qty": 1,
        "totalAmount": 99000,
        "orderStatus": "ORDER_CREATED",
        "createdAt": "2026-08-21T10:05:00",
        "expiresAt": "2026-08-21T10:10:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "error": null
}
```

* **조회 규칙 (2026-11-02 확정):** `page`는 0부터(기본 0, 음수는 `400 INVALID_INPUT`), `size`는 기본 20·최대 100(범위 밖은 `400 INVALID_INPUT`). 정렬은 `createdAt` 내림차순(최신 주문 먼저). 상태 필터는 제공하지 않는다. `orderStatus`는 저장된 값을 그대로 보여준다(`ORDER_CREATED`가 `expiresAt`을 지났어도 취소 처리(S6-c) 전까지는 그대로 표시). 상품명은 주문 → 공동구매 → 상품을 따라 가져오며 N+1이 생기지 않게 한 번에 조회한다. 주문이 없으면 `content`가 빈 배열인 `200 OK`.

### 4.3 [GET] 특정 사용자 주문 목록 조회 (관리자/CS용)
* **Endpoint:** `GET /api/v1/users/{uid}/orders` — **미구현**(설계만 있음, `ADMIN` 역할 없음)
* **상태 (2026-11-02):** `Role`에 `ADMIN`이 없으므로 **`ADMIN` 역할 도입 시 구현 예정이며 현재 범위에 포함하지 않는다.** 아래는 도입 시 따를 설계이다.
* **설명:** 관리자(`ADMIN`) 권한으로 특정 회원(`uid`)의 전체 주문 내역을 조회합니다. 일반 사용자가 타인의 `uid`로 접근할 경우 `403 Forbidden`을 반환합니다.
* **Query Parameters:** `page`, `size`
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "content": [
      {
        "oid": 10001,
        "gid": 1,
        "uid": 1,
        "productName": "아티스트 한정판 LP 앨범",
        "qty": 1,
        "totalAmount": 99000,
        "orderStatus": "ORDER_CREATED",
        "createdAt": "2026-08-21T10:05:00",
        "expiresAt": "2026-08-21T10:10:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "error": null
}
```

### 4.4 [GET] 주문 상세 조회
* **Endpoint:** `GET /api/v1/orders/{oid}`
* **설명:** 단건 주문의 상세 정보를 조회합니다. 본인 주문이 아니거나 관리자 권한이 없으면 접근이 거부됩니다.
* **현재 구현 범위 (2026-11-02 확정):** 본인 주문만 조회할 수 있다. 다른 사용자의 주문이면 `403 FORBIDDEN_ACCESS`, 없는 `oid`면 `404 RESOURCE_NOT_FOUND`. 관리자 접근은 `ADMIN` 역할 도입 시 추가한다(§4.3과 함께).
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "oid": 10001,
    "gid": 1,
    "product": {
      "pid": 10,
      "name": "아티스트 한정판 LP 앨범"
    },
    "deliveryAddress": "서울특별시 강남구 테헤란로 123 4층",
    "qty": 1,
    "totalAmount": 99000,
    "orderStatus": "ORDER_CREATED",
    "createdAt": "2026-08-21T10:05:00",
    "expiresAt": "2026-08-21T10:10:00"
  },
  "error": null
}
```

### 4.5 [POST] 주문 취소 (사용자 직접 취소 / F-ORD-03)
* **Endpoint:** `POST /api/v1/orders/{oid}/cancel`
* **설명:** 결제 이전 상태(`ORDER_CREATED`)의 주문을 취소하고 선차감된 재고를 즉시 복구(`qty_sold` 차감)합니다.
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "oid": 10001,
    "orderStatus": "CANCELLED",
    "cancelledAt": "2026-08-21T10:07:30"
  },
  "error": null
}
```
* **인증·규칙 (2026-11-03 확정):** JWT 필요. 본인 주문만 취소할 수 있다(타인 주문 `403 FORBIDDEN_ACCESS`, 없는 `oid` `404 RESOURCE_NOT_FOUND`). **`ORDER_CREATED`만 취소할 수 있으며 `PAYMENT_COMPLETED`·`CANCELLED` 주문은 `409 ALREADY_PROCESSED_ORDER`** (Rule-ORD-03 상태 불변성). **그 주문에 결제가 진행 중(`PENDING` 결제)이면 `409 PAYMENT_IN_PROGRESS`** (PG 응답을 기다리는 동안 취소하면 승인된 결제와 취소된 주문이 어긋나므로, 결제가 끝난 뒤 다시 요청해야 한다). 취소하면 상태를 `CANCELLED`로 바꾸고 `orders.cancelled_at`에 취소 시각을 저장하며, 같은 트랜잭션에서 공동구매의 `qty_sold`를 주문 수량만큼 되돌린다(재고 복구). 응답의 `cancelledAt`은 저장된 값이다.
* **실패 응답:** `401 UNAUTHORIZED`, `403 FORBIDDEN_ACCESS`, `404 RESOURCE_NOT_FOUND`, `409 ALREADY_PROCESSED_ORDER`
* **만료 자동 취소 (Rule-ORD-02, 2026-11-03 확정):** 서버가 일정 간격(가정값 1분)마다 `ORDER_CREATED`이면서 `expires_at`이 지난 주문을 찾아 위 취소와 같은 규칙으로 `CANCELLED` 처리하고 재고를 복구한다. 따라서 만료 후 취소까지 최대 한 간격만큼 지연될 수 있다. 사용자 취소와 만료 처리가 같은 주문을 동시에 건드리는 경우는 이번 단계에서는 상태 확인으로만 막고(이미 `CANCELLED`면 건너뜀), 락을 통한 정리는 S8에서 다룬다.

---

## 5. 결제 도메인 (Payment API)

### 5.1 [POST] 결제 승인 요청 (F-PAY-01)
* **Endpoint:** `POST /api/v1/payments/request`
* **설명:** 외부 PG사에 결제 승인을 요청하고, 성공 시 주문 상태를 `PAYMENT_COMPLETED`로 확정합니다.
* **Request Body:**
```json
{
  "oid": 10001,
  "amount": 99000,
  "pgProvider": "LOSS_PAYMENTS"
}
```
* **Response (201 Created - 새 결제 승인 성공, 이미 성공한 결제가 있으면 200 OK로 기존 결과 반환):**
```json
{
  "success": true,
  "data": {
    "paymentId": 5001,
    "oid": 10001,
    "amount": 99000,
    "pgProvider": "LOSS_PAYMENTS",
    "status": "SUCCESS",
    "txid": 9876543210123,
    "requestedAt": "2026-08-21T10:06:10",
    "approvedAt": "2026-08-21T10:06:12"
  },
  "error": null
}
```
* **인증·검증 (2026-11-04 확정, 범위는 가정값):** JWT 필요, 본인 주문만 결제할 수 있다. `oid` 필수·1 이상, `amount` 필수·1 이상, `pgProvider` 필수이며 허용값은 `LOSS_PAYMENTS`, `CACAO_PAY`(그 외 값은 `400 INVALID_INPUT`). 응답 키는 요청과 같은 `pgProvider`로 통일한다(이전 초안의 `pg`는 사용하지 않음). 저장소 컬럼은 `pg_provider`이다.
* **서비스 확인 순서:** ① 주문 존재(`404 RESOURCE_NOT_FOUND`) ② 본인 주문(`403 FORBIDDEN_ACCESS`) ③ 이 주문에 이미 `SUCCESS` 결제가 있으면 새로 요청하지 않고 **기존 결제를 `200 OK`로 반환**(NFR-ACC-03 멱등) ③-1 이 주문에 **결제가 진행 중**(PG 응답을 기다리는 `PENDING` 결제)이면 `409 PAYMENT_IN_PROGRESS`(같은 주문의 이중 승인 방지, 진행 중인 결제가 끝난 뒤에는 ③에 따라 `200`) ④ 주문 상태가 `ORDER_CREATED`가 아니면 `409 ALREADY_PROCESSED_ORDER` ⑤ 현재 시각이 `expiresAt` 이후이거나 같으면(`now ≥ expiresAt`, 만료 배치와 같은 기준) `400 ORDER_EXPIRED` (주문은 만료 배치가 취소하며 여기서는 건드리지 않음) ⑥ `amount`가 주문 `totalAmount`와 다르면 `400 PAYMENT_AMOUNT_MISMATCH` (⑤, ⑥은 PG 호출 전에 거절하며 결제 기록을 만들지 않음) ⑦ 결제를 `PENDING`으로 저장(`requestedAt`)하고 **그 트랜잭션을 커밋한 뒤** PG에 승인을 요청한다(PG를 기다리는 동안 DB 커넥션과 주문 행 락을 쥐지 않는다). PG 응답이 오면 새 트랜잭션에서 결과를 반영한다.
* **PG 결과 처리:** 승인되면 결제를 `SUCCESS`(`txid`, `approvedAt` 기록)로, 주문을 `PAYMENT_COMPLETED`로 바꾸고 `201`로 응답한다. PG 통신 실패·타임아웃·거절이면 결제를 `FAILED`로 기록하고, 요구사항 §2.4에 따라 **주문을 취소(`CANCELLED`)하고 재고를 복구**한 뒤(S6-c의 취소 규칙 재사용) `502 PG_SERVICE_UNAVAILABLE`로 응답한다. 이 실패 기록과 보상은 응답이 오류여도 **저장되어야 한다**(별도의 트랜잭션에서 커밋한 뒤 오류로 응답하므로 롤백되지 않는다). 실패한 주문은 다시 주문해야 한다.
* **PG 연동(학습용 범위):** 실제 PG가 없으므로 `PaymentGateway` 인터페이스 뒤에 가짜 구현을 두고, 테스트에서 성공·실패·지연을 흉내 낸다. **PG 호출은 DB 트랜잭션 밖에서 한다(2026-11-11, S8).** 결제 요청은 ①~⑦ 검증과 `PENDING` 저장(트랜잭션 1) → PG 호출(트랜잭션 없음) → 결과 반영(트랜잭션 2: 성공이면 결제 `SUCCESS`·주문 `PAYMENT_COMPLETED`, 실패면 결제 `FAILED`·주문 취소·재고 복구)으로 나뉜다. `PENDING` 결제가 "결제 진행 중" 표시이며, 진행 중인 동안에는 같은 주문의 결제 재요청, 사용자 취소, 만료 배치가 이 표시를 존중한다(아래 참고). 서버가 트랜잭션 1 이후 응답 전에 죽으면 `PENDING`이 남을 수 있고, 이를 PG의 실제 승인 여부와 맞춰 정리하는 보정은 이번 범위가 아니다.
* **실패 응답:** `400 INVALID_INPUT`, `400 ORDER_EXPIRED`, `400 PAYMENT_AMOUNT_MISMATCH`, `401 UNAUTHORIZED`, `403 FORBIDDEN_ACCESS`, `404 RESOURCE_NOT_FOUND`, `409 ALREADY_PROCESSED_ORDER`, `409 PAYMENT_IN_PROGRESS`, `502 PG_SERVICE_UNAVAILABLE`
* **동시성(2026-11-11 확정, S8):** 같은 주문의 동시 결제 요청은 하나만 PG를 호출하고 나머지는 `409 PAYMENT_IN_PROGRESS`(진행 중) 또는 이미 끝난 뒤라면 `200`(기존 결제)을 받는다. 결제가 진행 중인 주문은 사용자 취소가 `409 PAYMENT_IN_PROGRESS`이고 만료 배치는 그 주문을 건너뛴다(결제가 끝나면 주문이 `PAYMENT_COMPLETED` 또는 `CANCELLED`가 된다). 주문 행 잠금과 재고 증감 `UPDATE`로 결제·취소·만료의 경합을 막는다(`docs/troubleshooting/level_1.md`).

### 5.2 [GET] 결제 내역 상세 조회
* **Endpoint:** `GET /api/v1/payments/{paymentId}`
* **권한 (2026-11-04 확정):** 본인 주문의 결제만 조회할 수 있다(타인 `403 FORBIDDEN_ACCESS`, 없는 `paymentId` `404 RESOURCE_NOT_FOUND`). 실패(`FAILED`)한 결제도 조회된다. 이때 `txid`, `approvedAt`은 `null`이다.
* **Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "paymentId": 5001,
    "oid": 10001,
    "amount": 99000,
    "pgProvider": "LOSS_PAYMENTS",
    "status": "SUCCESS",
    "txid": 9876543210123,
    "requestedAt": "2026-08-21T10:06:10",
    "approvedAt": "2026-08-21T10:06:12"
  },
  "error": null
}
```

---

## 6. 비즈니스 에러 코드 정의 (Custom Business Error Codes)

| HTTP Status | 에러 코드 (code) | 기본 메시지 | 발생 원인 및 비즈니스 상황 |
| :--- | :--- | :--- | :--- |
| **409 Conflict** | `OUT_OF_STOCK` | "준비된 재고가 모두 소진되었습니다." | 주문 요청 수량 > 잔여 재고 (`qty_limited - qty_sold`) |
| **400 Bad Request** | `INVALID_PERIOD` | "현재 공동구매 판매 기간이 아닙니다." | 오픈 이전(`start_at` 미도달) 또는 마감(`end_at` 경과) 시 주문 |
| **400 Bad Request** | `EXCEEDED_MAX_QUANTITY` | "1인당 최대 구매 가능 수량을 초과했습니다." | 인당 구매 제한 수량 초과 주문 |
| **400 Bad Request** | `ORDER_EXPIRED` | "결제 시간이 초과되어 주문이 취소되었습니다." | 결제 요청 시 주문 유효시간(`expires_at`) 만료됨 |
| **409 Conflict** | `PAYMENT_IN_PROGRESS` | "이미 결제가 진행 중입니다." | 같은 주문에 PG 응답을 기다리는 결제가 있는 동안의 결제 재요청·사용자 취소 |
| **409 Conflict** | `ALREADY_PROCESSED_ORDER`| "이미 완료되었거나 취소된 주문입니다." | 상태 불변성 위반 (이미 `PAYMENT_COMPLETED` 또는 `CANCELLED`된 주문에 재요청) |
| **400 Bad Request** | `PAYMENT_AMOUNT_MISMATCH`| "주문 금액과 결제 요청 금액이 일치하지 않습니다." | 주문 `totalAmount`와 결제 `amount` 불일치 |
| **502 Bad Gateway** | `PG_SERVICE_UNAVAILABLE` | "결제 대행사 응답 지연으로 결제에 실패했습니다." | 외부 PG 통신 실패 또는 타임아웃 |
| **404 Not Found** | `RESOURCE_NOT_FOUND` | "요청하신 리소스를 찾을 수 없습니다." | 존재하지 않는 `gid`, `oid`, `pid` 조회 |
| **403 Forbidden** | `FORBIDDEN_ACCESS` | "해당 리소스에 접근할 권한이 없습니다." | 타인의 주문 조회 시도 또는 판매자/관리자 전용 API 무단 접근 |
| **400 Bad Request** | `INVALID_INPUT` | "요청 값이 올바르지 않습니다." | 요청 본문/파라미터 검증 실패 (형식 오류, 필수값 누락 등) |
| **401 Unauthorized** | `INVALID_CREDENTIALS` | "이메일 또는 비밀번호가 올바르지 않습니다." | 로그인 시 이메일 미존재 또는 비밀번호 불일치 (어느 쪽이 틀렸는지는 구분해 알리지 않음) |
| **401 Unauthorized** | `UNAUTHORIZED` | "인증이 필요합니다." | 인증이 필요한 API에 토큰이 없거나 만료·위조된 토큰으로 접근 (만료와 위조는 구분하지 않음) |
| **405 Method Not Allowed** | `NOT_SUPPORTED_HTTP_METHOD` | "지원되지 않는 HTTP 메서드입니다." | 해당 경로가 지원하지 않는 HTTP 메서드로 요청 (예: `GET /api/v1/auth/login`) |
| **409 Conflict** | `DUPLICATE_EMAIL` | "이미 사용 중인 이메일입니다." | 이미 가입된 이메일로 회원가입 시도 |
| **409 Conflict** | `ALREADY_SELLER` | "이미 판매자로 등록된 사용자입니다." | 이미 `SELLER`인 사용자가 판매자 등록을 다시 요청 |
| **409 Conflict** | `DUPLICATE_BUSINESS_NUM` | "이미 등록된 사업자등록번호입니다." | 다른 판매자가 사용 중인 사업자등록번호로 등록 시도 |
| **409 Conflict** | `DUPLICATE_ROUND` | "이미 개설된 회차입니다." | 같은 판매자가 같은 상품에 같은 회차의 공동구매를 다시 개설 |
| **500 Internal Server Error** | `INTERNAL_SERVER_ERROR` | "서버 내부 오류가 발생했습니다." | 예상치 못한 서버 예외 (상세 원인은 응답에 노출하지 않고 서버 로그에만 기록) |
