# 측정 환경의 시스템 시계가 튀는지 확인한다(부하 측정 전후에 실행). 벽시계가 단조시계보다 더 가거나 덜 간 양을 출력한다.
#   python3 -I load-tests/clock_check.py     (Ctrl+C로 종료, 아무 줄도 안 나오면 시계가 안정적)
# 2026-11-13: WSL에서 systemd-timesyncd(NTP, 32초 간격)와 호스트 시간 동기화가 충돌해 시계가 -2.75초/+6.1초로 번갈아 튀었고,
# 이 때문에 k6의 요청 지연(p99·최대)이 약 5~6초씩 부풀었다(docs/troubleshooting/level_1.md Case 13).
# 2026-11-19: 사용자가 `sudo systemctl disable systemd-timesyncd`로 데몬을 영구 비활성화했다. 측정 전에는 `systemctl is-active systemd-timesyncd`가 inactive인지 먼저 확인한다.
import time

last_wall = time.time()
last_mono = time.monotonic()
while True:
    time.sleep(0.05)
    wall, mono = time.time(), time.monotonic()
    step = (wall - last_wall) - (mono - last_mono)   # +는 시계가 앞으로, -는 뒤로 튐
    if abs(step) > 0.2:
        print(time.strftime("%H:%M:%S", time.gmtime(wall)) + f" 시계 점프 {step:+.2f}s", flush=True)
    last_wall, last_mono = wall, mono
