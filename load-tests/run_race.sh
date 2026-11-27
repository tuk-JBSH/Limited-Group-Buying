#!/bin/bash
# 주문 폭주 부하 측정 실행기(WSL/리눅스). 앱 jar를 띄우고, DB를 시드한 뒤 k6를 워밍업 1회 + 측정 N회 돌린다.
#
# 사전 준비
#  1) 측정 전용 MySQL(개발 DB와 분리, 포트 3308):
#       docker run -d --name limited-gb-loadtest-mysql -p 3308:3306 -e MYSQL_ROOT_PASSWORD=loadroot \
#         -e MYSQL_DATABASE=groupbuying -e MYSQL_USER=appuser -e MYSQL_PASSWORD=loadpass -e TZ=Asia/Seoul \
#         mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
#     끝나면 컨테이너를 **`docker rm -fv limited-gb-loadtest-mysql`** 로 지운다(`-v`가 없으면 MySQL의 익명 볼륨이 남아 측정마다 200~400MB씩 쌓인다).
#     정리가 더 필요하면 `docker volume prune -f`(익명 볼륨만 삭제, 이름 있는 개발 DB 볼륨은 유지). `docker system prune -a --volumes`는 쓰지 않는다.
#  2) 비교할 jar: ./gradlew bootJar -x test (이전 버전은 git worktree에서 같은 방법으로 빌드)
#  3) k6 실행 파일(PATH에 있거나 K6 환경변수로 지정)
#
# 사용법: load-tests/run_race.sh <jar> <라벨> [재고=100] [구매자수=1000] [측정횟수=5]
# 앱 설정은 환경변수로 바꿀 수 있다(예: SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=50, SERVER_TOMCAT_THREADS_MAX=400).
# K6_SCRIPT=payment_race.js, SEED_ORDERS=200처럼 다른 시나리오와 결제 전 주문 시드를 지정할 수 있다.
# SAMPLE_LOCKS=1을 붙이면 DB의 최대 동시 트랜잭션 수와 최대 락 대기 수도 출력한다.
# 결과: load-tests/results/<라벨>_run<번호>.json (번호 0은 워밍업, git에는 올리지 않음)
set -u
JAR=$1; LABEL=$2; STOCK=${3:-100}; BUYERS=${4:-1000}; RUNS=${5:-5}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
K6=${K6:-k6}
CONTAINER=${MYSQL_CONTAINER:-limited-gb-loadtest-mysql}
MYSQL="docker exec -i $CONTAINER mysql -uroot -ploadroot groupbuying"
WORK=$(mktemp -d)   # 앱의 작업 디렉터리: 개발용 .env가 읽히지 않게 별도 폴더에서 실행한다
mkdir -p "$ROOT/load-tests/results"

docker exec "$CONTAINER" mysql -uroot -ploadroot -e \
  "DROP DATABASE IF EXISTS groupbuying; CREATE DATABASE groupbuying; GRANT ALL ON groupbuying.* TO 'appuser'@'%';" 2>/dev/null
# 8080에 이미 다른 프로세스가 있으면 새 앱이 못 뜨는데 응답은 오므로, 띄우기 전에 비어 있는지 확인한다.
if curl -s -o /dev/null http://localhost:8080/api/v1/none; then echo "[$LABEL] 8080 포트를 이미 다른 프로세스가 쓰고 있다. 중단"; exit 1; fi
# exec로 서브셸을 java로 바꿔서 $!가 java의 PID가 되게 한다(안 그러면 kill이 서브셸만 죽이고 java가 남는다).
( cd "$WORK" && exec env MYSQL_PORT=3308 DB_USERNAME=appuser DB_PASSWORD=loadpass JWT_SECRET="${JWT_SECRET:-dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm}" ORDER_EXPIRATION_ENABLED=false \
    java -jar "$JAR" > "$WORK/app.log" 2>&1 ) &
APP=$!
for i in $(seq 1 90); do curl -s -o /dev/null http://localhost:8080/api/v1/none && break; sleep 1; done
echo "[$LABEL] 앱 기동 확인 (대기 ${i}s)"

# SAMPLE_LOCKS=1이면 부하 중 DB의 동시 트랜잭션 수와 락 대기 수를 표본 추출한다(InnoDB 트랜잭션 목록, 약 0.1초 간격).
# 표본 추출 쿼리 자체가 1건 정도 잡힐 수 있어 최댓값에는 ±1의 오차가 있다.
sample_start() {
  ( while true; do
      docker exec "$CONTAINER" mysql -uroot -ploadroot -N -e \
        "SELECT COUNT(*), COALESCE(SUM(trx_state='LOCK WAIT'),0) FROM information_schema.INNODB_TRX" 2>/dev/null
      sleep 0.05
    done ) > "$1" &
  echo $!
}

for r in $(seq 0 "$RUNS"); do
  (echo "SET @stock=$STOCK; SET @buyers=$BUYERS; SET @orders=${SEED_ORDERS:-0};"; cat "$ROOT/load-tests/seed.sql") | $MYSQL 2>/dev/null
  if [ "${SAMPLE_LOCKS:-0}" = "1" ]; then SAMPLE_FILE="$WORK/sample_$r.txt"; SPID=$(sample_start "$SAMPLE_FILE"); fi
  BASE_URL=http://localhost:8080 VUS=$BUYERS GID=1 FIRST_BUYER_UID=2 \
    RESULT_FILE="$ROOT/load-tests/results/${LABEL}_run${r}.json" \
    "$K6" run --quiet "$ROOT/load-tests/${K6_SCRIPT:-order_concurrency_test.js}" 2>&1 | grep RESULT | sed "s/^/[$LABEL run$r] /"
  $MYSQL -N -e "SELECT CONCAT('DB: 저장된 주문=', (SELECT COUNT(*) FROM orders), ', qty_sold=', (SELECT qty_sold FROM group_buying WHERE gid=1), ', 재고=', (SELECT qty_limited FROM group_buying WHERE gid=1));" 2>/dev/null \
    | sed "s/^/[$LABEL run$r] /"
  $MYSQL -N -e "SELECT CONCAT('DB: 결제 SUCCESS=', (SELECT COUNT(*) FROM payment WHERE status='SUCCESS'), ', PENDING=', (SELECT COUNT(*) FROM payment WHERE status='PENDING'), ', FAILED=', (SELECT COUNT(*) FROM payment WHERE status='FAILED'), ', 주문 PAYMENT_COMPLETED=', (SELECT COUNT(*) FROM orders WHERE order_status='PAYMENT_COMPLETED'));" 2>/dev/null \
    | sed "s/^/[$LABEL run$r] /"
  if [ "${SAMPLE_LOCKS:-0}" = "1" ]; then
    kill "$SPID" 2>/dev/null; wait "$SPID" 2>/dev/null
    awk '{ if ($1>t) t=$1; if ($2>w) w=$2 } END { printf "최대 동시 트랜잭션=%d, 최대 락 대기=%d\n", t, w }' "$SAMPLE_FILE" \
      | sed "s/^/[$LABEL run$r] /"
  fi
done

kill "$APP"; wait "$APP" 2>/dev/null
echo "[$LABEL] 앱 로그의 교착 관련 줄 수: $(grep -cE 'Deadlock|CannotAcquireLock' "$WORK/app.log")"
