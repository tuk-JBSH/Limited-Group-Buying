#!/usr/bin/env python3
"""부하 중 앱의 Actuator 지표를 일정 간격으로 읽어 CSV로 출력한다.

목적: 포화가 났을 때 병목이 어디인지 앱 안의 숫자로 구분한다.
  - hikari_pending  > 0 이 계속되면 커넥션 풀이 모자라 요청이 기다리는 중(풀 크기 또는 DB가 느림)
  - tomcat_busy 가 tomcat_max 에 붙으면 요청 처리 스레드가 모자람
  - cpu 가 높고 pending 은 0 이면 앱 CPU가 병목, 둘 다 낮은데 응답이 느리면 DB(또는 네트워크)를 의심

사용법: python3 load-tests/sample_metrics.py <앱 주소> <지속 초> [간격 초=1] > out.csv
  예) python3 load-tests/sample_metrics.py http://localhost:8080 60 1
환경변수: JWT_SECRET(기본은 개발용 기본키). /actuator/metrics는 로그인이 필요해서 같은 키로 토큰을 만들어 붙인다(health만 공개).
          URI(기본 /api/v1/groupbuyings): req_per_s·req_avg_ms를 셀 요청 경로. 비우면 전체를 세지만 이 스크립트 자신의 지표 조회(틱마다 10번)도 섞인다.
각 줄은 한 간격의 값이고, req_per_s·req_avg_ms는 누적 카운터의 간격 차이로 계산한다.
"""
import base64
import hashlib
import hmac
import json
import os
import sys
import time
import urllib.request

BASE = sys.argv[1].rstrip("/")
DURATION = float(sys.argv[2])
INTERVAL = float(sys.argv[3]) if len(sys.argv) > 3 else 1.0
SECRET = os.environ.get("JWT_SECRET", "dev_secret_key_minimum_32_bytes_long_for_hs256_algorithm")
URI = os.environ.get("URI", "/api/v1/groupbuyings")


def b64(obj):
    return base64.urlsafe_b64encode(json.dumps(obj, separators=(",", ":")).encode()).rstrip(b"=").decode()


def token():
    now = int(time.time())
    head = b64({"alg": "HS256", "typ": "JWT"})
    body = b64({"sub": "2", "role": "USER", "iat": now, "exp": now + 7200})
    sig = base64.urlsafe_b64encode(hmac.new(SECRET.encode(), f"{head}.{body}".encode(), hashlib.sha256).digest()).rstrip(b"=").decode()
    return f"{head}.{body}.{sig}"


TOKEN = token()


def metric(name, tag=None):
    """지표의 측정값을 {통계이름: 값}으로 돌려준다. 지표가 없으면 빈 dict."""
    url = f"{BASE}/actuator/metrics/{name}" + (f"?tag={tag}" if tag else "")
    req = urllib.request.Request(url, headers={"Authorization": f"Bearer {TOKEN}"})
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            return {m["statistic"]: m["value"] for m in json.load(r)["measurements"]}
    except Exception:  # noqa: BLE001 - 지표가 아직 없거나 앱이 바쁠 때는 빈 값으로 둔다
        return {}


def val(d, key="VALUE"):
    return d.get(key, float("nan"))


COLUMNS = ["t_s", "hikari_active", "hikari_pending", "hikari_max", "tomcat_busy", "tomcat_current", "tomcat_max",
           "cpu_process", "heap_mb", "gc_pauses", "req_per_s", "req_avg_ms"]
print(",".join(COLUMNS))

start = time.monotonic()   # 벽시계(time.time)는 동기화 데몬 때문에 뒤로 점프할 수 있어 경과 시간은 단조 시계로 잰다
prev_count = prev_total = prev_gc = None
while time.monotonic() - start < DURATION:
    tick = time.monotonic()
    hk_active = metric("hikaricp.connections.active")
    hk_pending = metric("hikaricp.connections.pending")
    hk_max = metric("hikaricp.connections.max")
    tc_busy = metric("tomcat.threads.busy")
    tc_cur = metric("tomcat.threads.current")
    tc_max = metric("tomcat.threads.config.max")
    cpu = metric("process.cpu.usage")
    heap = metric("jvm.memory.used", "area:heap")
    gc = metric("jvm.gc.pause")
    http = metric("http.server.requests", f"uri:{URI}" if URI else None)

    count, total = val(http, "COUNT"), val(http, "TOTAL_TIME")
    gcs = val(gc, "COUNT")
    elapsed = tick - start
    if prev_count is None:
        rate = avg = gcd = float("nan")
    else:
        dc = count - prev_count
        rate = dc / INTERVAL
        avg = (total - prev_total) / dc * 1000 if dc > 0 else float("nan")
        gcd = gcs - prev_gc
    prev_count, prev_total, prev_gc = count, total, gcs

    row = [elapsed, val(hk_active), val(hk_pending), val(hk_max), val(tc_busy), val(tc_cur), val(tc_max),
           val(cpu), val(heap) / 1048576 if heap else float("nan"), gcd, rate, avg]
    print(",".join(f"{x:.2f}" if isinstance(x, float) else str(x) for x in row), flush=True)
    time.sleep(max(0.0, INTERVAL - (time.monotonic() - tick)))
