# 📋 한정수량 공동구매 서비스 요구사항 정의서 (Pure PRD v1.0)

> **Document Version:** Pure PRD v1.0 (엔지니어링 솔루션 명시 제거 & 순수 제품 요구사항화)  
> **Last Updated:** 2026-08-21  
> **Document Scope:** 사용자 관점의 서비스 기능, 비즈니스 규칙, 제약 조건, 품질 목표(비기능 요구사항) 및 데이터 모델(ERD) 명세  

---

## 1. 프로젝트 개요 (Overview)

### 1.1 프로젝트 목적 (Product Goal)
> **한정된 재고에 대규모 구매 요청이 집중되는 공동구매 서비스를 구축하고, 사용자에게 정확하고 안정적인 구매 경험을 제공한다.**

**서비스 도메인:** 한정판 음반·아티스트 굿즈 공동구매. (도메인은 예시 성격의 스킨이며 핵심 요구사항은 동일하다: 한정 재고, 대량 동시 요청, 주문·결제 정합성)

본 요구사항 정의서는 기술 구현 방식(특정 데이터베이스 락, 캐시, 메시지 큐 등)을 사전에 정의하지 않으며, **서비스가 갖추어야 할 비즈니스 기능, 정책, 예외 상황, 품질 기준 및 도메인 데이터 구조**를 명세합니다.

### 1.2 핵심 사용자 시나리오 (Core User Scenario)

```mermaid
sequenceDiagram
    autonumber
    actor Purchaser as 구매자 (USER)
    actor Seller as 판매자 (SELLER)
    participant System as 공동구매 서비스
    participant PG as 결제 대행사 (PG)

    Seller->>System: 상품(PRODUCT) 및 공동구매(GROUPBUYING) 생성 (한정수량 100개, 오픈 10:00)
    Note over Purchaser, System: 10:00 오픈 직후 구매자 대량 접속
    Purchaser->>System: 공동구매 상품 목록 및 상세 조회
    Purchaser->>System: 주문(ORDER) 생성 요청 (구매 수량 qty 선택)
    System-->>Purchaser: 주문 생성 성공 및 결제 대기 (재고 선차감: qty_sold 증가)
    Purchaser->>System: 결제(PAYMENT) 진행 요청
    System->>PG: 결제 승인 요청 (amount, txid)
    alt 결제 성공
        PG-->>System: 결제 승인 완료 응답
        System-->>Purchaser: 주문 확정 완료 (order_status: PAYMENT_COMPLETED)
    else 결제 실패 또는 5분 유효시간 초과
        PG-->>System: 결제 실패 / 타임아웃
        System->>System: 주문 자동 취소 (order_status: CANCELLED) 및 차감된 재고 복구 (qty_sold 복구)
        System-->>Purchaser: 결제 실패/취소 안내
    end
```

---

## 2. 비즈니스 요구사항 (Business Requirements)

### 2.1 사용자 및 판매자 (User & Seller)
* 서비스의 기본 이용 주체는 **사용자(USER)**이다.
* 사용자는 배송지 주소 정보(**ADDRESS**)를 1개 이상 등록 및 관리할 수 있다.
* 사용자가 상품 판매를 위해 사업자 등록 정보를 등록하면 **판매자(SELLER)** 역할을 획득한다 (`USER 1 : 0..1 SELLER`).
* 모든 비즈니스 기능은 인증된 사용자(`USER`) 및 권한이 검증된 판매자(`SELLER`)만 이용 가능하다.

### 2.2 상품 및 공동구매 (Product & Group Buying)
* 판매자(`SELLER`)는 판매할 상품(**PRODUCT**) 정보(상품명 `name`, 분류 `category`(`ALBUM`, `GOODS`), 기본가 `base_price`, 설명 `description`)를 등록하고, 취급 상품 목록(**PRODUCT_SELLER**)에 매핑할 수 있다.
* 판매자는 취급 상품에 대해 **회차(`round`)**, **한정 판매 수량(`qty_limited`)**, **공동구매 할인가(`price_groupbuying`)**, **판매 시작 일시(`start_at`)**, **판매 종료 일시(`end_at`)**를 설정하여 공동구매(**GROUPBUYING**)를 개설한다. 할인율(`discount_rate`)은 기본가와 할인가로 서버가 계산해 저장한다.
* 구매자(`USER`)는 진행 상태(`status`: `UPCOMING`, `ONGOING`, `SOLD_OUT`, `ENDED`)별 공동구매 목록을 조회하고 상세 정보(남은 잔여 수량 `qty_limited - qty_sold`, 할인율, 마감 일시)를 확인할 수 있다.
* 공동구매는 오픈 시각(`start_at`) 이전에는 주문할 수 없으며, 마감 시각(`end_at`) 도달 또는 재고 소진(`qty_sold >= qty_limited`) 시 신규 주문이 마감된다.

### 2.3 주문 (Order)
* 구매자(`USER`)는 진행 중(`ONGOING`)인 공동구매(`GROUPBUYING`)에 대해 주문(**ORDER**)을 요청할 수 있다.
* **구매 수량 제약 정책:** 
  * 초기 정책: 1인당 1개 구매 가능 (`qty = 1`)
  * 확장 정책: 1인당 최대 N개 구매 가능 (설정된 최대 수량 초과 주문 불가)
* 주문 요청 시 잔여 재고(`qty_limited - qty_sold >= qty`)가 존재하는 경우에만 주문이 생성(`ORDER_CREATED`)되며, 누적 판매 수량(`qty_sold`)이 선차감(예약)된다.
* 생성된 주문은 지정된 결제 유효 만료 시간(`expires_at` = `created_at` + 5분) 내에 결제가 완료되어야 한다.

### 2.4 결제 (Payment)
* 구매자는 생성된 주문(`ORDER`)에 대해 결제(**PAYMENT**)를 요청할 수 있다.
* 외부 결제 대행사(`PG`)의 결제 승인이 완료되면 결제 정보(`PAYMENT.status = SUCCESS`, `approved_at` 기록)가 저장되고 주문은 최종 확정(`ORDER.order_status = PAYMENT_COMPLETED`) 처리된다.
* 결제가 실패하거나 유효 시간(`expires_at`)을 초과한 경우 주문은 취소(`ORDER.order_status = CANCELLED`)되고, 선차감되었던 재고는 즉시 원상 복구(`GROUPBUYING.qty_sold` 차감)되어 타 사용자가 구매할 수 있어야 한다.

---

## 3. 기능 요구사항 (Functional Requirements)

| 기능 ID | 기능명 | 상세 설명 | 대상 주체 | 관련 엔티티 |
| :--- | :--- | :--- | :--- | :--- |
| **F-AUTH-01** | 회원가입 및 로그인 | 이메일/비밀번호 기반 사용자 인증 및 식별자 발급 | 전체 | `USER` |
| **F-PROD-01** | 상품 등록/조회 | 판매자의 상품 등록 및 기본 정보 조회 | 판매자/구매자 | `PRODUCT`, `PRODUCT_SELLER` |
| **F-GB-01** | 공동구매 개설 | 한정 수량, 할인가, 오픈/마감 일시 설정하여 공동구매 생성 | 판매자 | `GROUPBUYING`, `SELLER` |
| **F-GB-02** | 공동구매 목록 조회 | 상태별(`UPCOMING`, `ONGOING`, `ENDED`) 목록 페이징 조회 | 전체 | `GROUPBUYING`, `PRODUCT` |
| **F-GB-03** | 공동구매 상세 조회 | 남은 재고(`qty_limited - qty_sold`), 진행 상태, 마감 시간 등 상세 조회 | 전체 | `GROUPBUYING`, `PRODUCT` |
| **F-ORD-01** | 주문 생성 및 재고 예약 | 잔여 재고 확인 후 주문 생성(`ORDER_CREATED`) 및 재고 선차감(`qty_sold` 증가) | 구매자 | `ORDER`, `GROUPBUYING` |
| **F-ORD-02** | 내 주문 내역 조회 | 본인이 주문한 내역 및 현재 주문 상태(`order_status`) 조회 | 구매자 | `ORDER`, `GROUPBUYING` |
| **F-ORD-03** | 미결제 주문 자동 취소 | 결제 만료 시각(`expires_at`) 초과 시 주문 취소(`CANCELLED`) 및 재고 복구 | 시스템 | `ORDER`, `GROUPBUYING` |
| **F-PAY-01** | 결제 요청 및 승인 | PG사 승인 요청 및 결과 반영 (`PAYMENT_COMPLETED`) | 구매자 | `PAYMENT`, `ORDER` |
| **F-PAY-02** | 결제 실패 보상 처리 | 결제 실패/타임아웃 시 주문 취소 및 재고 복구 처리 | 시스템 | `PAYMENT`, `ORDER`, `GROUPBUYING` |

---

## 4. 비기능 요구사항 (Non-Functional Requirements / Service Level Goals)

*본 비기능 요구사항은 서비스 품질 관점의 목표이며, 특정 기술 스택이나 엔지니어링 구현체를 사전 지정하지 않습니다.*

### 4.1 데이터 정합성 (Data Accuracy Goals)
* **NFR-ACC-01 (초과 판매 최소화 및 방어):** 준비된 한정 재고 수량(`qty_limited`)을 초과하여 판매(`qty_sold > qty_limited`)되는 정합성 오류 현상을 억제하는 것을 최우선 목표로 하며, 고동시성 상황에서도 오차 범위를 0건에 수렴하도록 설계한다.
* **NFR-ACC-02 (재고 누수 방지):** 주문 생성 실패, 결제 실패, 타임아웃 발생 시 선차감된 재고가 정상 복구되도록 일관성을 유지하되, 네트워크 분단이나 시스템 강제 종료 시의 예외적 누수 가능성을 감안하여 보상 메커니즘을 둔다.
* **NFR-ACC-03 (중복 처리 방지):** 동일 주문(`oid`)에 대해 이중 결제나 중복 주문 확정이 일어날 위험을 낮추고, 중복 요청 유입 시 기존 처리 결과를 멱등하게 응답하는 것을 지향한다.

### 4.2 시스템 응답성 및 안정성 (Responsiveness & Stability)
* **NFR-RES-01 (조회 응답 지연 억제):** 공동구매 오픈 시점의 대규모 동시 접속 상황에서도 상품 상세 페이지 조회 지연을 최소화하여 안정적인 p95 응답시간을 유지하는 것을 목표로 한다.
* **NFR-RES-02 (장애 격리 및 연쇄 실패 방지):** 외부 결제 기관(`PG`) 등의 시스템 지연이나 장애가 발생하더라도, 그 여파가 서비스 전체로 전이되어 타 기능(조회 등)이 마비될 위험을 차단하는 구조를 지향한다.

---

## 5. 핵심 비즈니스 정책 및 제약 조건 (Business Rules & Constraints)

### 5.1 공동구매 상태 머신 정책 (Group Buying Life-Cycle)
```mermaid
stateDiagram-v2
    [*] --> UPCOMING: 공동구매 생성 (start_at 이전)
    UPCOMING --> ONGOING: 오픈 시각 도달 (start_at 도달)
    ONGOING --> SOLD_OUT: 재고 전량 소진 (qty_sold >= qty_limited)
    ONGOING --> ENDED: 마감 시각 도달 (end_at 도달)
    SOLD_OUT --> ENDED: 마감 시각 도달 (end_at 도달)
```
* **Rule-GB-01:** 공동구매가 `ONGOING`(진행 중) 상태로 진입한 이후에는 판매 수량(`qty_limited`), 할인가격(`price_groupbuying`), 마감 일시(`end_at`)를 수정할 수 없다.
* **Rule-GB-02:** 잔여 재고가 0이 되는 순간(`qty_sold >= qty_limited`) 공동구매 상태는 즉시 `SOLD_OUT`으로 전환되며 신규 주문 요청을 받지 않는다.

### 5.2 주문 및 결제 라이프사이클 정책 (Order & Payment Life-Cycle)
```mermaid
stateDiagram-v2
    [*] --> ORDER_CREATED: 주문 생성 (재고 선차감: qty_sold 증가)
    ORDER_CREATED --> PAYMENT_COMPLETED: 결제 성공 (주문 확정)
    ORDER_CREATED --> CANCELLED: 결제 실패 / 5분 유효시간 초과 (expires_at 도달 시 재고 복구)
    PAYMENT_COMPLETED --> [*]
    CANCELLED --> [*]
```
* **Rule-ORD-01:** 주문 생성 성공 시 재고는 결제 대기 상태로 선차감(`qty_sold` 증가)된다.
* **Rule-ORD-02:** `ORDER_CREATED` 생성 후 5분 이내(`expires_at`) 결제가 승인되지 않으면 해당 주문은 취소(`CANCELLED`)되고 재고가 즉시 복구(`qty_sold` 감소)된다.
* **Rule-ORD-03 (상태 불변성):** 한번 `PAYMENT_COMPLETED` (주문 확정)된 주문은 시스템 오류나 재시도로 인해 다시 결제 대기 상태로 되돌아가지 않는다.

---

## 6. 예외 비즈니스 상황 정의 (Business Exceptions)

| 예외 상황 | 발생 조건 | 비즈니스 결과 | 사용자 응답 |
| :--- | :--- | :--- | :--- |
| **재고 부족** | 주문 요청 수량(`qty`) > 현재 잔여 재고(`qty_limited - qty_sold`) | 주문 생성 거부 | "준비된 재고가 모두 소진되었습니다." |
| **판매 기간 아님** | 현재 시각 < `start_at` 또는 현재 시각 > `end_at` | 주문 생성 거부 | "현재 공동구매 판매 기간이 아닙니다." |
| **구매 수량 초과** | 1인당 구매 가능 최대 수량 초과 | 주문 생성 거부 | "1인당 최대 구매 가능 수량을 초과했습니다." |
| **결제 타임아웃** | 현재 시각 > `expires_at` 또는 PG 응답 지연/실패 | 주문 취소(`CANCELLED`) 및 재고 복구 | "결제 시간이 초과되어 주문이 취소되었습니다." |
| **중복 주문 요청** | 동일 사용자의 동일 주문 요청 연속 유입 | 1회만 처리하고 중복 요청 무시 | 기존 처리된 주문 결과 반환 |

---

## 7. 도메인 데이터 모델 및 ERD (Domain Model & ERD)

### 7.1 Entity-Relationship Diagram (Mermaid)

```mermaid
erDiagram
    USER {
        bigint uid PK "사용자 고유 식별자"
        varchar name "사용자 이름"
        varchar email "사용자 이메일 (로그인 ID, UNIQUE)"
        varchar password "비밀번호 (해시 저장, 응답에 노출 금지)"
        varchar role "역할 (USER/SELLER, 기본 USER)"
        datetime created_at "가입 일시"
    }

    SELLER {
        bigint sid PK "판매자 고유 식별자"
        bigint uid FK "사용자 참조 식별자 (1:0..1)"
        varchar business_num "사업자등록번호"
        varchar store_name "상호명 / 상점명"
    }

    ADDRESS {
        bigint address_num PK "배송지 고유 식별자"
        bigint uid FK "소유 사용자 식별자"
        varchar address "배송지 기본/상세 주소"
    }

    PRODUCT {
        bigint pid PK "상품 고유 식별자"
        varchar name "상품명"
        varchar category "상품 분류 (ALBUM, GOODS)"
        int base_price "상품 기본 정가"
        varchar description "상품 설명"
    }

    PRODUCT_SELLER {
        bigint id PK "취급 관계 고유 식별자 (대리 키, sid+pid는 UNIQUE)"
        bigint sid FK "판매자 식별자"
        bigint pid FK "상품 식별자"
    }

    GROUPBUYING {
        bigint gid PK "공동구매 고유 식별자"
        bigint sid FK "주최 판매자 식별자"
        bigint pid FK "대상 상품 식별자"
        int round "공동구매 진행 회차"
        int qty_limited "한정 판매 수량 (재고 총량)"
        int qty_sold "현재 누적 판매 수량"
        int price_groupbuying "공동구매 할인 판매가"
        float discount_rate "할인율 (%)"
        datetime start_at "판매 시작 일시 (오픈 시각)"
        datetime end_at "판매 종료 일시 (마감 시각)"
        varchar status "진행 상태 (UPCOMING/ONGOING/SOLD_OUT/ENDED)"
    }

    ORDER {
        bigint oid PK "주문 고유 식별자"
        bigint gid FK "대상 공동구매 식별자"
        bigint uid FK "주문자 사용자 식별자"
        varchar delivery_address "주문 시 배송지 주소"
        int qty "주문 구매 수량"
        timestamp order_date "주문 일시"
        varchar order_status "주문 상태 (ORDER_CREATED/PAYMENT_COMPLETED/CANCELLED)"
        datetime created_at "주문 생성 시각"
        datetime expires_at "결제 유효 만료 시각 (created_at + 5분)"
        datetime cancelled_at "취소 시각 (취소·만료 시 기록, 그 외 NULL)"
    }

    PAYMENT {
        bigint payment_id PK "결제 고유 식별자"
        bigint oid FK "대상 주문 식별자"
        int amount "최종 결제 금액"
        varchar pg_provider "결제 대행사 식별자 (TOSS_PAYMENTS/KAKAO_PAY)"
        varchar status "결제 상태 (PENDING/SUCCESS/FAILED)"
        bigint txid "PG 결제 트랜잭션 식별자 (승인 전·실패 시 NULL)"
        datetime requested_at "결제 요청 일시"
        datetime approved_at "결제 승인 일시 (승인 전·실패 시 NULL)"
    }

    USER ||--o{ ADDRESS : "has (소유)"
    USER ||--o| SELLER : "role (판매자 등록 확장)"
    USER ||--o{ ORDER : "places (주문 생성)"

    SELLER ||--o{ PRODUCT_SELLER : "sells (상품 취급)"
    PRODUCT ||--o{ PRODUCT_SELLER : "listed_by (취급 판매자)"

    SELLER ||--o{ GROUPBUYING : "opens (공동구매 주최)"
    PRODUCT ||--o{ GROUPBUYING : "targets (공동구매 대상)"

    GROUPBUYING ||--o{ ORDER : "receives (주문 접수)"
    ORDER ||--o{ PAYMENT : "has (결제 트랜잭션)"
```

### 7.2 엔티티 및 속성 용어 사전 (Data Dictionary & Naming Convention)

| 구분 | 엔티티 / 속성명 (ERD) | 한글 비즈니스 명칭 | 설명 및 비즈니스 규칙 |
| :--- | :--- | :--- | :--- |
| **USER** | `uid`, `name`, `email`, `password`, `role`, `created_at` | 사용자 (회원) | 시스템의 기본 회원 엔티티. 주문 및 배송지를 소유. `role`은 `USER`(기본)/`SELLER`이며 판매자 등록 시 `SELLER`로 변경 |
| **SELLER** | `sid`, `uid`, `business_num`, `store_name` | 판매자 | `USER`가 사업자 정보를 등록하여 확장된 판매자 엔티티 (1:0..1). `business_num`은 `123-45-67890` 형식·UNIQUE, `store_name`은 필수·최대 100자(가정값) |
| **ADDRESS** | `address_num`, `uid`, `address` | 배송지 주소 | 사용자가 등록한 배송지 정보 (1:N). `address`는 필수, 최대 255자(2026-10-15 가정값). 등록 개수·중복 제한 없음 |
| **PRODUCT** | `pid`, `name`, `category`, `base_price`, `description` | 상품 | 판매 대상 원본 상품 정보 (이름, 분류, 정가, 설명). `name` 필수·100자, `base_price` 1~9,999,999, `description` 선택·1000자(가정값) |
| **PRODUCT_SELLER** | `id`, `sid`, `pid` | 판매자 취급 상품 | 판매자와 상품 간의 다대다(M:N) 매핑 테이블. 같은 상품을 여러 판매자가 취급할 수 있으며(예: 같은 모델을 A·B 유통사가 판매), `(sid, pid)`는 UNIQUE |
| **GROUPBUYING** | `gid`, `sid`, `pid`, `round` | 공동구매 | 특정 상품에 대해 판매자가 오픈한 공동구매 이벤트 단위. `(sid, pid, round)`는 UNIQUE이며 판매자는 **자신이 취급하는 상품**(`PRODUCT_SELLER`)에 대해서만 개설할 수 있음 |
| | `qty_limited` | 한정 판매 수량 | 공동구매에 할당된 전체 목표/한정 수량 |
| | `qty_sold` | 누적 판매 수량 | 현재까지 주문 생성으로 선차감된 누적 수량 (잔여 재고 = `qty_limited - qty_sold`) |
| | `price_groupbuying` | 공동구매 할인가 | 공동구매 시 적용되는 할인 판매 가격 |
| | `discount_rate` | 할인율 | 정가(`base_price`) 대비 할인 비율. 개설 시 `(base_price - price_groupbuying) / base_price × 100`을 소수 첫째 자리로 반올림해 서버가 계산·저장 |
| | `start_at`, `end_at` | 판매 시작/종료 일시 | 공동구매 오픈 및 마감 시각 |
| | `status` | 공동구매 진행 상태 | `UPCOMING`(오픈전), `ONGOING`(진행중), `SOLD_OUT`(품절), `ENDED`(마감). 조회 시 현재 시각과 재고로 계산한 유효 상태를 응답한다(`ENDED` > `SOLD_OUT` > `UPCOMING` > `ONGOING` 순으로 판정) |
| **ORDER** | `oid`, `gid`, `uid` | 주문 | 구매자가 특정 공동구매에 대해 생성한 주문 건 |
| | `delivery_address` | 배송지 주소 | 주문 시점에 스냅샷으로 저장된 배송지 |
| | `qty` | 주문 수량 | 해당 주문에서 구매하는 수량 |
| | `order_status` | 주문 상태 | `ORDER_CREATED`(결제대기), `PAYMENT_COMPLETED`(결제완료/확정), `CANCELLED`(취소) |
| | `created_at`, `expires_at` | 주문 생성/만료 시각 | 결제 유효시간 5분 정책 적용 (`expires_at = created_at + 5min`) |
| **PAYMENT** | `payment_id`, `oid` | 결제 | 주문에 대해 발생한 결제 시도/승인 트랜잭션 |
| | `amount`, `PG`, `status` | 결제 금액, PG사, 상태 | 결제 승인 금액 및 PG사 연동 상태 (`PENDING`, `SUCCESS`, `FAILED`) |
| | `txid`, `requested_at`, `approved_at` | 트랜잭션ID, 요청/승인시각 | 외부 결제 기관과의 고유 거래 식별자 및 일시 기록 |
