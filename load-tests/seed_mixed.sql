-- 혼합·지속 부하용 시드. 실행 전에 SET @buyers = 3000; SET @rows = 200000; SET @stock = 1000000; 처럼 정한다.
-- 판매자 uid=1, 구매자 uid=2..(@buyers+1), 만료 주문 주입용 사용자 uid=@buyers+2(부하 요청에는 쓰지 않음).
-- 공동구매 gid=1은 부하 대상(재고 @stock, 진행 중). 나머지 @rows건은 목록 조회용(ENDED 90%, ONGOING 4%, UPCOMING 3%, SOLD_OUT 3%).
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
INSERT INTO users (uid, email, password, name, role, created_at)
SELECT n + 1, CONCAT('buyer', n, '@load.test'), 'x', CONCAT('구매자', n), 'USER', NOW(6)
FROM (WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM seq WHERE n < @buyers + 1) SELECT n FROM seq) t;
INSERT INTO seller (sid, uid, store_name, business_num) VALUES (1, 1, '부하 측정 상점', '000-00-00000');
INSERT INTO product (pid, name, category, base_price, description) VALUES (1, '한정판 LP', 'ALBUM', 150000, '부하 측정용');

INSERT INTO group_buying (gid, sid, pid, round, qty_limited, qty_sold, price_groupbuying, discount_rate, start_at, end_at, status)
VALUES (1, 1, 1, 1, @stock, 0, 99000, 34.0, NOW(6) - INTERVAL 1 DAY, NOW(6) + INTERVAL 30 DAY, 'ONGOING');

INSERT INTO group_buying (sid, pid, round, qty_limited, qty_sold, price_groupbuying, discount_rate, start_at, end_at, status)
SELECT 1, 1, n + 1, 100,
       CASE WHEN n % 100 >= 97 THEN 100 WHEN n % 100 >= 90 AND n % 100 < 94 THEN 10 ELSE n % 100 END,
       99000, 34.0,
       CASE WHEN n % 100 < 90  THEN NOW(6) - INTERVAL (n + 1000000) SECOND
            WHEN n % 100 < 94  THEN NOW(6) - INTERVAL n SECOND
            WHEN n % 100 < 97  THEN NOW(6) + INTERVAL n SECOND
            ELSE                    NOW(6) - INTERVAL n SECOND END,
       CASE WHEN n % 100 < 90  THEN NOW(6) - INTERVAL (n + 1000000) SECOND + INTERVAL 1 HOUR
            WHEN n % 100 < 94  THEN NOW(6) + INTERVAL 30 DAY
            WHEN n % 100 < 97  THEN NOW(6) + INTERVAL n SECOND + INTERVAL 1 DAY
            ELSE                    NOW(6) + INTERVAL 30 DAY END,
       CASE WHEN n % 100 < 90 THEN 'ENDED' WHEN n % 100 < 94 THEN 'ONGOING' WHEN n % 100 < 97 THEN 'UPCOMING' ELSE 'SOLD_OUT' END
FROM (WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM seq WHERE n < @rows) SELECT n FROM seq) t;
