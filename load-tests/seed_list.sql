-- 목록 API 측정용 대량 시드. 실행 전에 SET @rows = 500000; 처럼 건수를 정한다. (docker exec ... mysql ... 으로 파이프)
-- 공동구매 @rows건을 현실적인 비율로 만든다: ENDED 90%, ONGOING 4%, UPCOMING 3%, SOLD_OUT 3%.
-- 시작 일시는 행마다 다르게(초 단위) 만들어 정렬이 흔들리지 않게 한다. 판매자 1, 상품 1, 구매자 uid=2 한 명(토큰 서명용)이다.
SET SESSION cte_max_recursion_depth = 2000000;
SET FOREIGN_KEY_CHECKS = 0;
DELETE FROM payment;
DELETE FROM orders;
DELETE FROM group_buying;
DELETE FROM product_seller;
DELETE FROM product;
DELETE FROM seller;
DELETE FROM users;
SET FOREIGN_KEY_CHECKS = 1;

INSERT INTO users (uid, email, password, name, role, created_at) VALUES (1, 'seller@load.test', 'x', '판매자', 'SELLER', NOW(6));
INSERT INTO users (uid, email, password, name, role, created_at) VALUES (2, 'buyer@load.test', 'x', '구매자', 'USER', NOW(6));
INSERT INTO seller (sid, uid, store_name, business_num) VALUES (1, 1, '부하 측정 상점', '000-00-00000');
INSERT INTO product (pid, name, category, base_price, description) VALUES (1, '한정판 LP', 'ALBUM', 150000, '부하 측정용');

INSERT INTO group_buying (sid, pid, round, qty_limited, qty_sold, price_groupbuying, discount_rate, start_at, end_at, status)
SELECT 1, 1, n, 100,
       CASE WHEN n % 100 >= 97 THEN 100 WHEN n % 100 >= 90 AND n % 100 < 94 THEN 10 ELSE n % 100 END,
       99000, 34.0,
       CASE WHEN n % 100 < 90  THEN NOW(6) - INTERVAL (n + 1000000) SECOND      -- ENDED
            WHEN n % 100 < 94  THEN NOW(6) - INTERVAL n SECOND                  -- ONGOING
            WHEN n % 100 < 97  THEN NOW(6) + INTERVAL n SECOND                  -- UPCOMING
            ELSE                    NOW(6) - INTERVAL n SECOND END,             -- SOLD_OUT
       CASE WHEN n % 100 < 90  THEN NOW(6) - INTERVAL (n + 1000000) SECOND + INTERVAL 1 HOUR
            WHEN n % 100 < 94  THEN NOW(6) + INTERVAL 30 DAY
            WHEN n % 100 < 97  THEN NOW(6) + INTERVAL n SECOND + INTERVAL 1 DAY
            ELSE                    NOW(6) + INTERVAL 30 DAY END,
       CASE WHEN n % 100 < 90 THEN 'ENDED' WHEN n % 100 < 94 THEN 'ONGOING' WHEN n % 100 < 97 THEN 'UPCOMING' ELSE 'SOLD_OUT' END
FROM (WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM seq WHERE n < @rows) SELECT n FROM seq) t;
