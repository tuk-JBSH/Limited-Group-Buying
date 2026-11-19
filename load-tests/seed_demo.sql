-- 시연용 데이터(개발 DB). 기존 데이터를 지우지 않는다(INSERT IGNORE, 고정 id 9001~9004라 여러 번 실행해도 같은 결과).
-- 사용: (echo "SET @rows=600;"; cat load-tests/seed_demo.sql) | docker exec -i -e MYSQL_PWD=<root 비밀번호> limited-gb-mysql mysql -uroot --default-character-set=utf8mb4 groupbuying
-- 주의: --default-character-set=utf8mb4를 빼면 한글이 깨져 저장된다. 컨테이너의 LANG이 비어 있어 mysql 클라이언트가 latin1로 연결하기 때문이다(2026-11-19 겪음, 상품명이 "ì½˜ì„œíŠ¸..."로 보임).
-- 상태 분포(목록 시연이 보기 좋게): ONGOING 30%, UPCOMING 20%, SOLD_OUT 20%, ENDED 30%. 측정용 seed_list.sql(ENDED 90%)과 다르다.
SET SESSION cte_max_recursion_depth = 2000000;

INSERT IGNORE INTO users (uid, email, password, name, role, created_at) VALUES (9001, 'demo-seller@example.test', 'not-a-login', '데모 판매자', 'SELLER', NOW(6));
INSERT IGNORE INTO seller (sid, uid, store_name, business_num) VALUES (9001, 9001, '데모 상점', '900-00-90001');
INSERT IGNORE INTO product (pid, name, category, base_price, description) VALUES
  (9001, '한정판 LP 앨범', 'ALBUM', 150000, '시연용'), (9002, '아티스트 포토카드 세트', 'ALBUM', 150000, '시연용'),
  (9003, '콘서트 라이트스틱', 'ALBUM', 150000, '시연용'), (9004, '사인 CD 박스', 'ALBUM', 150000, '시연용');

INSERT IGNORE INTO group_buying (sid, pid, round, qty_limited, qty_sold, price_groupbuying, discount_rate, start_at, end_at, status)
SELECT 9001, 9001 + (n % 4), n, 100,
       CASE WHEN n % 10 IN (5, 6) THEN 100 WHEN n % 10 IN (0, 1, 2) THEN n % 90 ELSE 0 END,
       99000, 34.0,
       CASE WHEN n % 10 IN (7, 8, 9) THEN NOW(6) - INTERVAL (n + 172800) SECOND   -- ENDED: 이틀 전부터
            WHEN n % 10 IN (3, 4)    THEN NOW(6) + INTERVAL (n * 60) SECOND        -- UPCOMING: 곧 시작
            ELSE                          NOW(6) - INTERVAL (n * 60) SECOND END,   -- ONGOING, SOLD_OUT
       CASE WHEN n % 10 IN (7, 8, 9) THEN NOW(6) - INTERVAL (n + 172800) SECOND + INTERVAL 1 HOUR
            WHEN n % 10 IN (3, 4)    THEN NOW(6) + INTERVAL (n * 60) SECOND + INTERVAL 2 DAY
            ELSE                          NOW(6) + INTERVAL 30 DAY END,
       CASE WHEN n % 10 IN (7, 8, 9) THEN 'ENDED' WHEN n % 10 IN (3, 4) THEN 'UPCOMING' WHEN n % 10 IN (5, 6) THEN 'SOLD_OUT' ELSE 'ONGOING' END
FROM (WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM seq WHERE n < @rows) SELECT n FROM seq) t;
