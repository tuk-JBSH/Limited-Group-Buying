#!/bin/bash
# 혼합·지속 부하 실행기(WSL/리눅스). 앱 jar를 띄우고 DB를 시드한 뒤 k6(mixed_sustained.js)를 돌리면서
# 만료 주문을 주기적으로 주입하고(만료 배치 가동), DB 상태를 표본 추출한다. 끝나면 정합성을 검사한다.
#
# 사전 준비: run_race.sh 머리말의 측정 전용 MySQL 컨테이너(포트 3308), k6 실행 파일(K6 환경변수), 앱 jar.
# 사용법: load-tests/run_mixed.sh <jar> <라벨> [지속 초=300]
# 환경변수: LIST_RPS(40) DETAIL_RPS(10) MYORDERS_RPS(15) ORDER_RPS(8) PAYMENT_FAKE_LATENCY_MS(300)
#          INJECT_N(300, 주입 건수) INJECT_EVERY(30, 주입 간격 초) BUYERS(3000) LIST_ROWS(200000) BATCH_INTERVAL_MS(10000)
# 주의: 컨테이너를 방금 만들었다면 초기화가 끝날 때까지(로그의 "ready for connections"가 두 번 나올 때까지) 기다린 뒤 실행한다(초기화 중 임시 서버가 핑에 응답해서 앱이 연결에 실패한 적이 있다).
# 끝나면 컨테이너를 `docker rm -fv limited-gb-loadtest-mysql`로 지우고 `docker volume prune -f`를 한다.
set -u
JAR=$1; LABEL=$2; DURATION=${3:-300}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
K6=${K6:-k6}
CONTAINER=${MYSQL_CONTAINER:-limited-gb-loadtest-mysql}
BUYERS=${BUYERS:-3000}; LIST_ROWS=${LIST_ROWS:-200000}; INJECT_N=${INJECT_N:-300}; INJECT_EVERY=${INJECT_EVERY:-30}
MYSQL="docker exec -i $CONTAINER mysql -uroot -ploadroot groupbuying"
WORK=$(mktemp -d)
mkdir -p "$ROOT/load-tests/results"

for i in $(seq 1 60); do   # 초기화용 임시 서버가 아니라 최종 서버(port: 3306)가 뜰 때까지 기다린다
  docker logs "$CONTAINER" 2>&1 | grep -q "port: 3306  MySQL Community" && timeout 3 bash -c "echo > /dev/tcp/127.0.0.1/3308" 2>/dev/null && break; sleep 2
done
docker exec "$CONTAINER" mysql -uroot -ploadroot -e \
  "DROP DATABASE IF EXISTS groupbuying; CREATE DATABASE groupbuying; GRANT ALL ON groupbuying.* TO 'appuser'@'%';" 2>/dev/null
if curl -s -o /dev/null http://localhost:8080/api/v1/none; then echo "[$LABEL] 8080 포트를 이미 다른 프로세스가 쓰고 있다. 중단"; exit 1; fi
( cd "$WORK" && exec env MYSQL_PORT=3308 DB_USERNAME=appuser DB_PASSWORD=loadpass JWT_SECRET="${JWT_SECRET:-dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm}" \
    ORDER_EXPIRATION_ENABLED=true ORDER_EXPIRATION_INTERVAL_MS=${BATCH_INTERVAL_MS:-10000} PAYMENT_FAKE_LATENCY_MS=${PAYMENT_FAKE_LATENCY_MS:-300} \
    java -jar "$JAR" > "$WORK/app.log" 2>&1 ) &
APP=$!
for i in $(seq 1 90); do curl -s -o /dev/null http://localhost:8080/api/v1/none && break; sleep 1; done
echo "[$LABEL] 앱 기동 확인 (대기 ${i}s)"

(echo "SET @buyers=$BUYERS; SET @rows=$LIST_ROWS; SET @stock=1000000;"; cat "$ROOT/load-tests/seed_mixed.sql") | $MYSQL 2>/dev/null
echo "[$LABEL] 시드 완료: 공동구매 $($MYSQL -N -e 'SELECT COUNT(*) FROM group_buying' 2>/dev/null)건"

INJ_UID=$((BUYERS + 2))
( sleep 5; while true; do
    echo "inject $(date -u +%Y-%m-%dT%H:%M:%S)" >> "$WORK/events.log"
    (echo "SET @n=$INJECT_N; SET @inj=$INJ_UID;"; cat "$ROOT/load-tests/inject_expired.sql") | $MYSQL 2>/dev/null
    sleep "$INJECT_EVERY"
  done ) &
INJECTOR=$!
( while true; do   # 1초마다: 동시 실행 쓰레드, InnoDB 락 대기 트랜잭션 수
    docker exec "$CONTAINER" mysql -uroot -ploadroot -N -e \
      "SELECT (SELECT VARIABLE_VALUE FROM performance_schema.global_status WHERE VARIABLE_NAME='Threads_running'), (SELECT COUNT(*) FROM information_schema.INNODB_TRX WHERE trx_state='LOCK WAIT')" 2>/dev/null
    sleep 1
  done ) > "$WORK/db_sample.txt" &
SAMPLER=$!

BASE_URL=http://localhost:8080 DURATION=$DURATION BUYERS=$BUYERS LIST_ROWS=$LIST_ROWS \
  RESULT_FILE="$ROOT/load-tests/results/${LABEL}.json" \
  "$K6" run --quiet "$ROOT/load-tests/mixed_sustained.js" 2>&1 | grep -v "^$" | tee "$WORK/k6.log" | grep -v "SLOW" | sed "s/^/[$LABEL] /"

kill "$INJECTOR" "$SAMPLER" 2>/dev/null; wait "$INJECTOR" "$SAMPLER" 2>/dev/null
echo "[$LABEL] 부하 종료. 배치가 남은 만료 주문을 비울 때까지 대기"
for i in $(seq 1 60); do
  [ "$($MYSQL -N -e "SELECT COUNT(*) FROM orders WHERE order_status='ORDER_CREATED' AND expires_at < NOW(6)" 2>/dev/null)" = "0" ] && break; sleep 2
done
awk '{ s+=$1; n++; if ($1>t) t=$1; if ($2>w) w=$2 } END { printf "DB 표본(1초 간격, %d개): Threads_running 평균 %.1f 최대 %d, 락 대기 트랜잭션 최대 %d\n", n, s/n, t, w }' "$WORK/db_sample.txt" | sed "s/^/[$LABEL] /"
$MYSQL -N -e "SELECT CONCAT('정합성: qty_sold=', g.qty_sold, ', 진행 중 주문 수량 합=', IFNULL((SELECT SUM(qty) FROM orders WHERE gid=1 AND order_status IN ('ORDER_CREATED','PAYMENT_COMPLETED')),0)) FROM group_buying g WHERE gid=1;" 2>/dev/null | sed "s/^/[$LABEL] /"
$MYSQL -N -e "SELECT CONCAT('정합성: 결제 SUCCESS=', (SELECT COUNT(*) FROM payment WHERE status='SUCCESS'), ', 주문 PAYMENT_COMPLETED=', (SELECT COUNT(*) FROM orders WHERE order_status='PAYMENT_COMPLETED'), ', 결제 PENDING 남음=', (SELECT COUNT(*) FROM payment WHERE status='PENDING'), ', 만료됐는데 ORDER_CREATED=', (SELECT COUNT(*) FROM orders WHERE order_status='ORDER_CREATED' AND expires_at < NOW(6)));" 2>/dev/null | sed "s/^/[$LABEL] /"
$MYSQL -N -e "SELECT CONCAT('주문 상태별: ', GROUP_CONCAT(CONCAT(order_status,'=',c) SEPARATOR ', ')) FROM (SELECT order_status, COUNT(*) c FROM orders GROUP BY order_status) t;" 2>/dev/null | sed "s/^/[$LABEL] /"

kill "$APP"; wait "$APP" 2>/dev/null
echo "[$LABEL] 작업 폴더(앱 로그·k6 로그·주입 시각): $WORK"
echo "[$LABEL] 앱 로그: 교착 관련 $(grep -cE 'Deadlock|CannotAcquireLock' "$WORK/app.log")줄, ERROR $(grep -c ' ERROR ' "$WORK/app.log")줄, 만료 배치 취소 로그 $(grep -c 'orders have been cancelled' "$WORK/app.log")회"
