-- 이미 만료된 주문(ORDER_CREATED, 만료 시각 경과) @n건을 공동구매 gid=1에 주입한다(재고 qty_sold도 같이 올림). 실행 전 SET @n=300; SET @inj=<주입용 uid>;
SET SESSION cte_max_recursion_depth = 100000;
INSERT INTO orders (gid, uid, delivery_address, qty, unit_price, total_amount, order_status, created_at, expires_at)
SELECT 1, @inj, '서울특별시 강남구', 1, 99000, 99000, 'ORDER_CREATED', NOW(6) - INTERVAL 1 HOUR, NOW(6) - INTERVAL 55 MINUTE
FROM (WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM seq WHERE n < @n) SELECT n FROM seq) t;
UPDATE group_buying SET qty_sold = qty_sold + @n WHERE gid = 1;
