-- 부하 측정용 시드. 실행 전에 변수를 정한다: SET @stock = 100; SET @buyers = 1000; (선택) SET @orders = 0;
-- @orders > 0이면 구매자 1..@orders에게 결제 전 주문(ORDER_CREATED, oid = n, uid = n + 1)을 미리 만들고 재고(@stock)를 그만큼 차감해 둔다.
-- (docker exec -i <mysql> mysql ... < (echo 'SET @stock=100; SET @buyers=1000;'; cat seed.sql))
-- 판매자 uid=1, 구매자 uid=2..(@buyers+1), 공동구매 gid=1(재고 @stock). 비밀번호는 쓰지 않으므로 더미 값이다(토큰은 k6가 직접 서명).
SET SESSION cte_max_recursion_depth = 100000;
SET FOREIGN_KEY_CHECKS = 0;
DELETE FROM payment;
DELETE FROM orders;
DELETE FROM group_buying;
DELETE FROM product_seller;
DELETE FROM product;
DELETE FROM seller;
DELETE FROM users;
SET FOREIGN_KEY_CHECKS = 1;

INSERT INTO users (uid, email, password, name, role, created_at)
VALUES (1, 'seller@load.test', 'x', '판매자', 'SELLER', NOW(6));
INSERT INTO users (uid, email, password, name, role, created_at)
SELECT n + 1, CONCAT('buyer', n, '@load.test'), 'x', CONCAT('구매자', n), 'USER', NOW(6)
FROM (WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM seq WHERE n < @buyers) SELECT n FROM seq) t;

INSERT INTO seller (sid, uid, store_name, business_num) VALUES (1, 1, '부하 측정 상점', '000-00-00000');
INSERT INTO product (pid, name, category, base_price, description) VALUES (1, '한정판 LP', 'ALBUM', 150000, '부하 측정용');
INSERT INTO group_buying (gid, sid, pid, round, qty_limited, qty_sold, price_groupbuying, discount_rate, start_at, end_at, status)
VALUES (1, 1, 1, 1, @stock, 0, 99000, 34.0, NOW(6) - INTERVAL 1 DAY, NOW(6) + INTERVAL 1 DAY, 'ONGOING');

INSERT INTO orders (oid, gid, uid, delivery_address, qty, unit_price, total_amount, order_status, created_at, expires_at)
SELECT n, 1, n + 1, '서울특별시 강남구', 1, 99000, 99000, 'ORDER_CREATED', NOW(6), NOW(6) + INTERVAL 5 MINUTE
FROM (WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM seq WHERE n < IFNULL(@orders, 0)) SELECT n FROM seq) t
WHERE n <= IFNULL(@orders, 0);
UPDATE group_buying SET qty_sold = IFNULL(@orders, 0) WHERE gid = 1;
