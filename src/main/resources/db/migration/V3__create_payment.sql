-- V1: ddl-auto: update 로 만들어지던 스키마를 그대로 옮긴 초기 스냅샷 (2026-11-02, S6-a까지의 엔티티 기준)
-- 제약 이름은 Hibernate가 만든 해시 대신 읽을 수 있는 이름으로 정했다. 컬럼 구성은 엔티티와 동일하다.
-- 개선 사항(예: business_num 길이, orders 인덱스)은 이 파일을 고치지 말고 V2 이후 파일로 추가한다.

CREATE TABLE users (
    uid        BIGINT       NOT NULL AUTO_INCREMENT,
    email      VARCHAR(100) NOT NULL,
    password   VARCHAR(255) NOT NULL,
    name       VARCHAR(50)  NOT NULL,
    role       ENUM ('SELLER', 'USER') NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (uid),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE seller (
    sid          BIGINT       NOT NULL AUTO_INCREMENT,
    uid          BIGINT       NOT NULL,
    store_name   VARCHAR(100) NOT NULL,
    business_num VARCHAR(255) NOT NULL,
    PRIMARY KEY (sid),
    CONSTRAINT uk_seller_uid UNIQUE (uid),
    CONSTRAINT uk_seller_business_num UNIQUE (business_num),
    CONSTRAINT fk_seller_user FOREIGN KEY (uid) REFERENCES users (uid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE address (
    address_num BIGINT       NOT NULL AUTO_INCREMENT,
    uid         BIGINT       NOT NULL,
    address     VARCHAR(255) NOT NULL,
    PRIMARY KEY (address_num),
    CONSTRAINT fk_address_user FOREIGN KEY (uid) REFERENCES users (uid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE product (
    pid         BIGINT        NOT NULL AUTO_INCREMENT,
    name        VARCHAR(100)  NOT NULL,
    category    ENUM ('ALBUM', 'GOODS') NOT NULL,
    base_price  INT           NOT NULL,
    description VARCHAR(1000) NULL,
    PRIMARY KEY (pid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE product_seller (
    id  BIGINT NOT NULL AUTO_INCREMENT,
    sid BIGINT NOT NULL,
    pid BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_product_seller_sid_pid UNIQUE (sid, pid),
    CONSTRAINT fk_product_seller_seller FOREIGN KEY (sid) REFERENCES seller (sid),
    CONSTRAINT fk_product_seller_product FOREIGN KEY (pid) REFERENCES product (pid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE group_buying (
    gid               BIGINT      NOT NULL AUTO_INCREMENT,
    sid               BIGINT      NOT NULL,
    pid               BIGINT      NOT NULL,
    round             INT         NOT NULL,
    qty_limited       INT         NOT NULL,
    qty_sold          INT         NOT NULL,
    price_groupbuying INT         NOT NULL,
    discount_rate     DOUBLE      NOT NULL,
    start_at          DATETIME(6) NOT NULL,
    end_at            DATETIME(6) NOT NULL,
    status            ENUM ('ENDED', 'ONGOING', 'SOLD_OUT', 'UPCOMING') NOT NULL,
    PRIMARY KEY (gid),
    CONSTRAINT uk_group_buying_sid_pid_round UNIQUE (sid, pid, round),
    CONSTRAINT fk_group_buying_seller FOREIGN KEY (sid) REFERENCES seller (sid),
    CONSTRAINT fk_group_buying_product FOREIGN KEY (pid) REFERENCES product (pid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE orders (
    oid              BIGINT       NOT NULL AUTO_INCREMENT,
    gid              BIGINT       NOT NULL,
    uid              BIGINT       NOT NULL,
    delivery_address VARCHAR(255) NOT NULL,
    qty              INT          NOT NULL,
    unit_price       INT          NOT NULL,
    total_amount     INT          NOT NULL,
    order_status     ENUM ('CANCELLED', 'ORDER_CREATED', 'PAYMENT_COMPLETED') NOT NULL,
    created_at       DATETIME(6)  NOT NULL,
    expires_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (oid),
    CONSTRAINT fk_orders_group_buying FOREIGN KEY (gid) REFERENCES group_buying (gid),
    CONSTRAINT fk_orders_user FOREIGN KEY (uid) REFERENCES users (uid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
