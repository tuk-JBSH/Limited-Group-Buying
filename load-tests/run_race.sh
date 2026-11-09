#!/bin/bash
# 주문 폭주 부하 측정 실행기(WSL/리눅스). 앱 jar를 띄우고, DB를 시드한 뒤 k6를 워밍업 1회 + 측정 N회 돌린다.
#
# 사전 준비
#  1) 측정 전용 MySQL(개발 DB와 분리, 포트 3308):
#       docker run -d --name limited-gb-loadtest-mysql -p 3308:3306 -e MYSQL_ROOT_PASSWORD=loadroot \
#         -e MYSQL_DATABASE=groupbuying -e MYSQL_USER=appuser -e MYSQL_PASSWORD=loadpass -e TZ=Asia/Seoul \
#         mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
#  2) 비교할 jar: ./gradlew bootJar -x test (이전 버전은 git worktree에서 같은 방법으로 빌드)
#  3) k6 실행 파일(PATH에 있거나 K6 환경변수로 지정)
#
# 사용법: load-tests/run_race.sh <jar> <라벨> [재고=100] [구매자수=1000] [측정횟수=5]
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
(cd "$WORK" && MYSQL_PORT=3308 DB_USERNAME=appuser DB_PASSWORD=loadpass ORDER_EXPIRATION_ENABLED=false \
  nohup java -jar "$JAR" > "$WORK/app.log" 2>&1 & echo $! > "$WORK/app.pid")
APP=$(cat "$WORK/app.pid")
for i in $(seq 1 90); do curl -s -o /dev/null http://localhost:8080/api/v1/none && break; sleep 1; done
echo "[$LABEL] 앱 기동 확인 (대기 ${i}s)"

for r in $(seq 0 "$RUNS"); do
  (echo "SET @stock=$STOCK; SET @buyers=$BUYERS;"; cat "$ROOT/load-tests/seed.sql") | $MYSQL 2>/dev/null
  BASE_URL=http://localhost:8080 VUS=$BUYERS GID=1 FIRST_BUYER_UID=2 \
    RESULT_FILE="$ROOT/load-tests/results/${LABEL}_run${r}.json" \
    "$K6" run --quiet "$ROOT/load-tests/order_concurrency_test.js" 2>&1 | grep RESULT | sed "s/^/[$LABEL run$r] /"
  $MYSQL -N -e "SELECT CONCAT('DB: 저장된 주문=', (SELECT COUNT(*) FROM orders), ', qty_sold=', (SELECT qty_sold FROM group_buying WHERE gid=1), ', 재고=', (SELECT qty_limited FROM group_buying WHERE gid=1));" 2>/dev/null \
    | sed "s/^/[$LABEL run$r] /"
done

kill "$APP"; wait "$APP" 2>/dev/null
echo "[$LABEL] 앱 로그의 교착 관련 줄 수: $(grep -cE 'Deadlock|CannotAcquireLock' "$WORK/app.log")"
