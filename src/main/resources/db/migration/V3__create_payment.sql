-- V3: payment 테이블 생성

CREATE TABLE payment (
    payment_id        BIGINT      NOT NULL AUTO_INCREMENT,
    oid               BIGINT      NOT NULL,
    amount            INT         NOT NULL,
    pg_provider       ENUM ('CACAO_PAY', 'LOSS_PAYMENTS')    NOT NULL,
    status            ENUM ('FAILED', 'PENDING', 'SUCCESS')	 NOT NULL,
    txid              BIGINT,
    requested_at      DATETIME(6) NOT NULL,
    approved_at       DATETIME(6),
    PRIMARY KEY (payment_id),
    CONSTRAINT fk_payment_order FOREIGN KEY (oid) REFERENCES orders (oid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;