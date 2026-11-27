#!/usr/bin/env python3
"""AWS(무료 플랜) 약한 DB에서 offset 대 cursor 스크롤 세션 비교를 자동으로 만들고, 재고, 지운다.

구성: 앱 EC2 1대 + 부하 발생기 EC2 1대 + RDS MySQL 8.4 db.t3.micro, 모두 같은 가용 영역, 인터넷에 열린 포트 없음(SSM으로만 접속).
사용: python3 -I load-tests/aws/bench.py <up|run|down|status|all> [--keep]
  up      리소스를 만들고 준비 상태까지 기다린다(약 15분)
  run     시드(20만 건) 후 offset→cursor→offset→cursor 측정, 결과를 load-tests/results/aws_*.json·txt에 저장
  down    만든 리소스를 모두 지우고 남은 것이 없는지 확인
  all     up → run → down(실패해도 down을 시도). --keep이면 down을 건너뜀
전제: `aws login --profile limited-group-buying`으로 로그인한 상태, jar·k6·스크립트는 아래 경로 규칙으로 찾는다.
환경변수: GB_JAR(기본 build/libs/*-SNAPSHOT.jar), GB_K6(k6 실행 파일), RATES(기본 5,10,20,30), SECS(기본 40), APP_TYPE(기본 c7i-flex.large, 거부되면 t3.small)
비용: 시간당 약 $0.2(앱·부하 발생기 EC2 + RDS micro + 공인 IPv4). 끝나면 반드시 down(all은 자동).
비밀번호: 무작위로 만들어 ~/.gb-aws-state/db_password(권한 600)에만 두고 화면·로그에 찍지 않는다. 마지막에 DB와 함께 삭제한다.
"""
import json, os, secrets, subprocess, sys, tempfile, time, glob, textwrap

PROFILE, REGION, AZ = "limited-group-buying", "ap-southeast-2", "ap-southeast-2a"
STATE_DIR = os.path.expanduser("~/.gb-aws-state")
STATE_FILE = os.path.join(STATE_DIR, "state.json")
PW_FILE = os.path.join(STATE_DIR, "db_password")
JWT_FILE = os.path.join(STATE_DIR, "jwt_secret")
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RESULTS = os.path.join(ROOT, "load-tests", "results")
RATES = os.environ.get("RATES", "5,10,20,30")
SECS = int(os.environ.get("SECS", "40"))
MODES = ["offset", "cursor", "offset", "cursor"]
ENV = dict(os.environ, PATH=os.path.expanduser("~/.local/bin") + ":" + os.environ["PATH"])


def log(msg):
    print(time.strftime("%H:%M:%S"), msg, flush=True)


def aws(*args, check=True, text_out=False):
    cmd = ["aws", *args, "--profile", PROFILE, "--region", REGION] + (["--output", "text"] if text_out else ["--output", "json"])
    p = subprocess.run(cmd, capture_output=True, text=True, env=ENV)
    if p.returncode != 0:
        if check:
            raise RuntimeError(f"aws {' '.join(args[:3])} 실패: {p.stderr.strip()[:400]}")
        return None
    if text_out:
        return p.stdout.strip()
    return json.loads(p.stdout) if p.stdout.strip() else {}


def load_state():
    return json.load(open(STATE_FILE)) if os.path.exists(STATE_FILE) else {}


def save_state(st):
    os.makedirs(STATE_DIR, mode=0o700, exist_ok=True)
    json.dump(st, open(STATE_FILE, "w"), indent=1)


def password():
    os.makedirs(STATE_DIR, mode=0o700, exist_ok=True)
    if not os.path.exists(PW_FILE):
        fd = os.open(PW_FILE, os.O_WRONLY | os.O_CREAT, 0o600)
        with os.fdopen(fd, "w") as f:
            f.write(secrets.token_hex(12))
    return open(PW_FILE).read().strip()


# ---------- SSM으로 서버에서 명령 실행 ----------
def ssm_run(instance, commands, timeout=600, quiet=False):
    """commands(문자열 목록)를 실행하고 (상태, 표준출력)을 돌려준다. 비밀번호가 들어 있을 수 있어 명령 본문은 출력하지 않는다."""
    fd, path = tempfile.mkstemp(suffix=".json")
    with os.fdopen(fd, "w") as f:
        json.dump({"commands": commands, "executionTimeout": [str(timeout)]}, f)
    os.chmod(path, 0o600)
    try:
        cid = aws("ssm", "send-command", "--instance-ids", instance, "--document-name", "AWS-RunShellScript",
                  "--parameters", f"file://{path}", "--timeout-seconds", str(max(timeout, 60)),
                  "--query", "Command.CommandId", text_out=True)
    finally:
        os.unlink(path)
    deadline = time.time() + timeout + 120
    time.sleep(2)
    while time.time() < deadline:
        r = aws("ssm", "get-command-invocation", "--command-id", cid, "--instance-id", instance, check=False)
        if r and r.get("Status") not in ("Pending", "InProgress", "Delayed"):
            out = r.get("StandardOutputContent", "")
            if r["Status"] != "Success" and not quiet:
                log(f"  SSM 상태 {r['Status']}: {r.get('StandardErrorContent', '')[:300]}")
            return r["Status"], out
        time.sleep(4)
    raise RuntimeError("SSM 명령 시간 초과")


def jwt_secret():
    """측정용 서버의 JWT 비밀키. 앱·k6·지표 수집기가 같은 값을 쓴다. 화면·로그에 찍지 않는다."""
    os.makedirs(STATE_DIR, mode=0o700, exist_ok=True)
    if not os.path.exists(JWT_FILE):
        fd = os.open(JWT_FILE, os.O_WRONLY | os.O_CREAT, 0o600)
        with os.fdopen(fd, "w") as f:
            f.write(secrets.token_hex(32))
    return open(JWT_FILE).read().strip()


# ---------- 만들기 ----------
def find_artifacts():
    jar = os.environ.get("GB_JAR") or next(iter(sorted(glob.glob(os.path.join(ROOT, "build", "libs", "*-SNAPSHOT.jar")))), None)
    k6 = os.environ.get("GB_K6")
    if not jar or not os.path.exists(jar):
        raise SystemExit("jar를 찾지 못했다: ./gradlew bootJar -x test 후 다시 실행하거나 GB_JAR을 지정")
    if not k6 or not os.path.exists(k6):
        raise SystemExit("k6 실행 파일(리눅스 x86_64)을 GB_K6로 지정: docker create grafana/k6 후 docker cp <id>:/usr/bin/k6 <경로>")
    return jar, k6


def ensure_sg(st, name, desc, vpc, ingress_from=None, port=None):
    if name in st.get("sg", {}):
        return
    gid = aws("ec2", "create-security-group", "--group-name", name, "--description", desc, "--vpc-id", vpc,
              "--tag-specifications", f"ResourceType=security-group,Tags=[{{Key=Name,Value={name}}}]")["GroupId"]
    if ingress_from:
        aws("ec2", "authorize-security-group-ingress", "--group-id", gid, "--protocol", "tcp", "--port", str(port),
            "--source-group", st["sg"][ingress_from])
    st.setdefault("sg", {})[name] = gid
    save_state(st)
    log(f"  보안 그룹 {name} {gid}")


def up():
    st = load_state()
    ident = aws("sts", "get-caller-identity")
    acct = ident["Account"]
    log(f"계정 {acct}, 신원 {ident['Arn'].split('/')[1]}")
    jar, k6 = find_artifacts()
    bucket = f"gb-bench-{acct}-{REGION}"
    st.update(bucket=bucket)
    pw = password()

    vpc = aws("ec2", "describe-vpcs", "--filters", "Name=isDefault,Values=true")["Vpcs"][0]["VpcId"]
    subnet = aws("ec2", "describe-subnets", "--filters", f"Name=vpc-id,Values={vpc}", f"Name=availability-zone,Values={AZ}")["Subnets"][0]["SubnetId"]
    st.update(vpc=vpc, subnet=subnet)
    log("1/6 보안 그룹")
    ensure_sg(st, "gb-bench-load", "load generator", vpc)
    ensure_sg(st, "gb-bench-app", "app server", vpc, "gb-bench-load", 8080)
    ensure_sg(st, "gb-bench-db", "database", vpc, "gb-bench-app", 3306)

    log("2/6 IAM 역할(SSM 접속 + 이 버킷 읽기 전용)")
    if not st.get("iam"):
        trust = json.dumps({"Version": "2012-10-17", "Statement": [{"Effect": "Allow", "Principal": {"Service": "ec2.amazonaws.com"}, "Action": "sts:AssumeRole"}]})
        aws("iam", "create-role", "--role-name", "gb-bench-role", "--assume-role-policy-document", trust)
        aws("iam", "attach-role-policy", "--role-name", "gb-bench-role", "--policy-arn", "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore")
        pol = json.dumps({"Version": "2012-10-17", "Statement": [{"Effect": "Allow", "Action": "s3:GetObject", "Resource": f"arn:aws:s3:::{bucket}/*"}]})
        aws("iam", "put-role-policy", "--role-name", "gb-bench-role", "--policy-name", "read-bench-bucket", "--policy-document", pol)
        aws("iam", "create-instance-profile", "--instance-profile-name", "gb-bench-role")
        aws("iam", "add-role-to-instance-profile", "--instance-profile-name", "gb-bench-role", "--role-name", "gb-bench-role")
        st["iam"] = True
        save_state(st)
        time.sleep(15)   # 역할이 전파되길 기다린다

    log("3/6 S3 버킷과 산출물 업로드 (jar, k6, 스크립트, 시드)")
    if not st.get("bucket_created"):
        aws("s3api", "create-bucket", "--bucket", bucket, "--create-bucket-configuration", f"LocationConstraint={REGION}")
        aws("s3api", "put-public-access-block", "--bucket", bucket, "--public-access-block-configuration",
            "BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true")
        st["bucket_created"] = True
        save_state(st)
    for src, key in [(jar, "app/app.jar"), (k6, "tools/k6"),
                     (os.path.join(ROOT, "load-tests", "scroll_sessions.js"), "scripts/scroll_sessions.js"),
                     (os.path.join(ROOT, "load-tests", "sample_metrics.py"), "scripts/sample_metrics.py"),
                     (os.path.join(ROOT, "load-tests", "seed_list.sql"), "seed/seed_list.sql")]:
        aws("s3", "cp", src, f"s3://{bucket}/{key}", "--only-show-errors", text_out=True)
    log("  업로드 완료")

    log("4/6 RDS MySQL 8.4 db.t3.micro 만들기 (약 10분)")
    if not st.get("rds"):
        opts = aws("rds", "describe-orderable-db-instance-options", "--engine", "mysql", "--db-instance-class", "db.t3.micro",
                   "--query", "OrderableDBInstanceOptions[].EngineVersion", check=False) or []
        v84 = sorted({v for v in opts if v.startswith("8.4.")}, key=lambda v: [int(x) for x in v.split(".")])
        ver = v84[-1] if v84 else "8.4.13"
        log(f"  엔진 버전 {ver}")
        aws("rds", "create-db-instance", "--db-instance-identifier", "gb-bench-db", "--db-instance-class", "db.t3.micro",
            "--engine", "mysql", "--engine-version", ver, "--allocated-storage", "20", "--storage-type", "gp3",
            "--master-username", "admin", "--master-user-password", pw, "--db-name", "groupbuying",
            "--vpc-security-group-ids", st["sg"]["gb-bench-db"], "--availability-zone", AZ, "--no-publicly-accessible",
            "--backup-retention-period", "0", "--no-multi-az", "--no-deletion-protection", "--monitoring-interval", "0",
            "--no-enable-performance-insights", "--no-auto-minor-version-upgrade")
        st["rds"] = "gb-bench-db"
        save_state(st)

    log("5/6 EC2 만들기 (앱, 부하 발생기)")
    ami = aws("ssm", "get-parameter", "--name", "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64",
              "--query", "Parameter.Value", text_out=True)
    retry = "for i in $(seq 1 30); do {cmd} && break; sleep 10; done"
    ud_app = textwrap.dedent(f"""\
        #!/bin/bash
        exec > /var/log/gb-setup.log 2>&1
        dnf install -y java-21-amazon-corretto-headless mariadb1011
        mkdir -p /opt/gb
        {retry.format(cmd=f"aws s3 cp s3://{bucket}/app/app.jar /opt/gb/app.jar --region {REGION}")}
        {retry.format(cmd=f"aws s3 cp s3://{bucket}/seed/seed_list.sql /opt/gb/seed_list.sql --region {REGION}")}
        {retry.format(cmd=f"aws s3 cp s3://{bucket}/scripts/sample_metrics.py /opt/gb/sample_metrics.py --region {REGION}")}
        touch /opt/gb/ready
        """)
    ud_load = textwrap.dedent(f"""\
        #!/bin/bash
        exec > /var/log/gb-setup.log 2>&1
        mkdir -p /opt/load
        {retry.format(cmd=f"aws s3 cp s3://{bucket}/tools/k6 /opt/load/k6 --region {REGION}")}
        {retry.format(cmd=f"aws s3 cp s3://{bucket}/scripts/scroll_sessions.js /opt/load/scroll_sessions.js --region {REGION}")}
        chmod +x /opt/load/k6
        touch /opt/load/ready
        """)

    def launch(name, itype, ud, sg):
        for attempt in range(8):
            try:
                return aws("ec2", "run-instances", "--image-id", ami, "--instance-type", itype, "--count", "1",
                           "--iam-instance-profile", "Name=gb-bench-role", "--metadata-options", "HttpTokens=required,HttpEndpoint=enabled",
                           "--network-interfaces", f"DeviceIndex=0,SubnetId={subnet},AssociatePublicIpAddress=true,Groups={sg}",
                           "--user-data", ud, "--tag-specifications",
                           f"ResourceType=instance,Tags=[{{Key=Name,Value={name}}}]", f"ResourceType=volume,Tags=[{{Key=Name,Value={name}}}]")
            except RuntimeError as e:
                if "Invalid IAM Instance Profile" in str(e) or "iamInstanceProfile" in str(e):
                    log("  IAM 인스턴스 프로파일 전파 대기")
                    time.sleep(10)
                    continue
                log(f"  {itype} 생성 실패: {str(e)[:220]}")
                return None
        return None

    if not st.get("app"):
        r = None
        for itype in [os.environ.get("APP_TYPE", "c7i-flex.large"), "t3.small"]:
            r = launch("gb-bench-app", itype, ud_app, st["sg"]["gb-bench-app"])
            if r:
                st["app_type"] = itype
                break
            log(f"  {itype} 거부됨, 다음 유형 시도")
        if not r:
            raise RuntimeError("앱 인스턴스를 만들지 못했다")
        st["app"] = r["Instances"][0]["InstanceId"]; st["app_ip"] = r["Instances"][0]["PrivateIpAddress"]
        save_state(st)
    if not st.get("load"):
        r = launch("gb-bench-load", "t3.small", ud_load, st["sg"]["gb-bench-load"])
        if not r:
            raise RuntimeError("부하 발생기를 만들지 못했다")
        st["load"] = r["Instances"][0]["InstanceId"]; save_state(st)
    log(f"  앱 {st['app']} ({st['app_type']}, {st['app_ip']}), 부하 발생기 {st['load']}")

    log("6/6 RDS와 서버 준비 대기")
    aws("rds", "wait", "db-instance-available", "--db-instance-identifier", "gb-bench-db", text_out=True)
    st["db_host"] = aws("rds", "describe-db-instances", "--db-instance-identifier", "gb-bench-db")["DBInstances"][0]["Endpoint"]["Address"]
    save_state(st)
    for name, inst, ready in [("앱", st["app"], "/opt/gb/ready"), ("부하 발생기", st["load"], "/opt/load/ready")]:
        for _ in range(60):
            info = aws("ssm", "describe-instance-information", "--filters", f"Key=InstanceIds,Values={inst}", check=False)
            if info and info.get("InstanceInformationList"):
                status, out = ssm_run(inst, [f"test -f {ready} && echo READY || echo WAIT"], timeout=60, quiet=True)
                if "READY" in out:
                    break
            time.sleep(15)
        else:
            raise RuntimeError(f"{name} 준비 시간 초과(/var/log/gb-setup.log 확인)")
        log(f"  {name} 준비 완료")
    log("up 완료. DB 엔드포인트와 서버는 준비됨(비밀번호는 출력하지 않음)")


# ---------- 측정 ----------
APP_SETUP = """\
set -e
cat > /etc/gb.env <<EOF
MYSQL_HOST={host}
MYSQL_PORT=3306
DB_USERNAME=admin
DB_PASSWORD={pw}
JWT_SECRET={jwt}
ORDER_EXPIRATION_ENABLED=false
EOF
chmod 600 /etc/gb.env
cat > /etc/systemd/system/gb-app.service <<'EOF'
[Unit]
Description=gb app
After=network.target
[Service]
User=ec2-user
WorkingDirectory=/opt/gb
EnvironmentFile=/etc/gb.env
ExecStart=/usr/bin/java -Xms512m -Xmx1g -jar /opt/gb/app.jar
Restart=no
[Install]
WantedBy=multi-user.target
EOF
chown ec2-user /opt/gb/app.jar
systemctl daemon-reload
"""

WAIT_UP = ("for i in $(seq 1 120); do c=$(curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/v1/none); "
           "case $c in 401|404) echo up_after_${i}x2s; exit 0;; esac; sleep 2; done; echo APP_NOT_UP; exit 1")


def run():
    st = load_state()
    if not st.get("db_host"):
        raise SystemExit("먼저 up을 실행하세요")
    pw = password()
    jwt = jwt_secret()
    app, load, host = st["app"], st["load"], st["db_host"]
    os.makedirs(RESULTS, exist_ok=True)
    mysql = f"MYSQL_PWD='{pw}' mysql -h {host} -P 3306 -u admin groupbuying"

    log("앱 서비스 설정과 첫 기동(Flyway가 스키마를 만듦)")
    ssm_run(app, APP_SETUP.format(host=host, pw=pw, jwt=jwt).splitlines(), timeout=120)
    ssm_run(app, ["systemctl restart gb-app", WAIT_UP], timeout=300)

    log("시드 20만 건 (db.t3.micro에서 몇 분 걸릴 수 있음)")
    t0 = time.time()
    status, out = ssm_run(app, [f"(echo 'SET @rows=200000;'; cat /opt/gb/seed_list.sql) | {mysql}",
                                f"{mysql} -N -e 'ANALYZE TABLE group_buying' >/dev/null",
                                f"{mysql} -N -e 'SELECT status, COUNT(*) FROM group_buying GROUP BY status'"], timeout=3000)
    log(f"  시드 {int(time.time() - t0)}초: " + " ".join(out.split()))

    summary = []
    for n, mode in enumerate(MODES, 1):
        label = f"{mode}{(n + 1) // 2}"
        log(f"== {label} ({mode}) 측정")
        ssm_run(app, ["systemctl restart gb-app", WAIT_UP], timeout=300)
        base = f"http://{st['app_ip']}:8080"
        k6 = f"cd /opt/load && JWT_SECRET={jwt} " + "BASE_URL=%s MODE=%s RATES=%s SECONDS=%s RESULT_FILE=/tmp/%s.json ./k6 run --quiet scroll_sessions.js 2>&1"
        ssm_run(load, [k6 % (base, mode, "2", "15", "warm") + " > /dev/null"], timeout=300)           # 예열
        total = len(RATES.split(",")) * (SECS + 15) + 30
        uri = "/api/v1/groupbuyings/feed" if mode == "cursor" else "/api/v1/groupbuyings"
        rows = "mysql -N -e \"SHOW GLOBAL STATUS LIKE 'Innodb_rows_read'\" | awk '{print $2}'"
        rows_cmd = f"MYSQL_PWD='{pw}' mysql -h {host} -P 3306 -u admin -N -e \"SHOW GLOBAL STATUS LIKE 'Innodb_rows_read'\" | awk '{{print $2}}'"
        _, r0 = ssm_run(app, [rows_cmd], timeout=120)
        ssm_run(app, [f"JWT_SECRET={jwt} URI={uri} setsid nohup python3 /opt/gb/sample_metrics.py http://localhost:8080 {total} 2 > /tmp/m_{label}.csv 2>&1 < /dev/null &"], timeout=60)
        start = time.time()
        status, out = ssm_run(load, [(k6 % (base, mode, RATES, SECS, label)) + " | sed -n '/RESULT/,$p'"], timeout=total + 600)
        end = time.time()
        time.sleep(max(0, total - (end - start)) + 4)   # 수집기가 끝나도록
        _, r1 = ssm_run(app, [rows_cmd], timeout=120)
        summ = textwrap.dedent("""\
            python3 - <<'PY'
            import csv
            rows=[r for r in csv.DictReader(open('/tmp/m_%s.csv')) if r['hikari_pending'] not in ('nan','')]
            f=lambda k:[float(r[k]) for r in rows if r[k] not in ('nan','')]
            print('hikari_pending 최대 %%.0f, hikari_active 최대 %%.0f, tomcat_busy 최대 %%.0f, cpu_process 최대 %%.0f%%%%, 평균 %%.0f%%%%'%%(max(f('hikari_pending')),max(f('hikari_active')),max(f('tomcat_busy')),max(f('cpu_process'))*100,sum(f('cpu_process'))/len(f('cpu_process'))*100))
            PY
            """ % label)
        _, app_summary = ssm_run(app, summ.splitlines(), timeout=60)
        delta = int(r1.strip() or 0) - int(r0.strip() or 0)
        text = f"[{label}] {out.strip()}\n[{label}] Innodb_rows_read 증가={delta}\n[{label}] 앱 지표: {app_summary.strip()}\n"
        print(text, flush=True)
        summary.append(text)
        st.setdefault("windows", {})[label] = [start, end]
        save_state(st)
    stamp = time.strftime("%Y%m%d_%H%M")
    path = os.path.join(RESULTS, f"aws_scroll_{stamp}.txt")
    open(path, "w").write(f"앱 유형 {st.get('app_type')}, 부하 발생기 t3.small, RDS MySQL 8.4 db.t3.micro, RATES={RATES}, SECONDS={SECS}\n" + "".join(summary))
    log(f"결과 저장: {path}")
    cloudwatch(st)


def cloudwatch(st):
    """측정 구간의 RDS CPU·크레딧(1분), 앱 서버 CPU를 읽는다."""
    wins = st.get("windows", {})
    if not wins:
        return
    t_start = min(w[0] for w in wins.values()) - 120
    t_end = max(w[1] for w in wins.values()) + 120
    iso = lambda t: time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(t))
    time.sleep(70)   # 마지막 1분 지표가 반영되길 기다린다
    def metric(ns, name, dim_name, dim_val, stat, period):
        r = aws("cloudwatch", "get-metric-statistics", "--namespace", ns, "--metric-name", name,
                "--dimensions", f"Name={dim_name},Value={dim_val}", "--start-time", iso(t_start), "--end-time", iso(t_end + 60),
                "--period", str(period), "--statistics", stat, check=False)
        return sorted([(d["Timestamp"], round(d[stat], 1)) for d in (r or {}).get("Datapoints", [])])
    cpu = metric("AWS/RDS", "CPUUtilization", "DBInstanceIdentifier", "gb-bench-db", "Maximum", 60)
    cred = metric("AWS/RDS", "CPUCreditBalance", "DBInstanceIdentifier", "gb-bench-db", "Minimum", 300)
    sur = metric("AWS/RDS", "CPUSurplusCreditBalance", "DBInstanceIdentifier", "gb-bench-db", "Maximum", 300)
    out = {"rds_cpu_max_per_min": cpu, "rds_credit_min_5min": cred, "rds_surplus_max_5min": sur, "windows_epoch": wins}
    path = os.path.join(RESULTS, f"aws_scroll_cloudwatch_{time.strftime('%Y%m%d_%H%M')}.json")
    json.dump(out, open(path, "w"), indent=1)
    log(f"CloudWatch 저장: {path} (RDS CPU 최대 {max([c for _, c in cpu], default=0)}%, 크레딧 최소 {min([c for _, c in cred], default=0)}, 초과 크레딧 최대 {max([c for _, c in sur], default=0)})")


# ---------- 지우기 ----------
def discover(st):
    """상태 파일에 없는 리소스를 이름으로 찾아 채운다(중간에 실패했거나 상태 파일을 잃었을 때)."""
    ec2 = aws("ec2", "describe-instances", "--filters", "Name=tag:Name,Values=gb-bench-*", check=False) or {}
    for r in ec2.get("Reservations", []):
        for i in r["Instances"]:
            if i["State"]["Name"] == "terminated":
                continue
            name = next((t["Value"] for t in i.get("Tags", []) if t["Key"] == "Name"), "")
            st["app" if name.endswith("app") else "load"] = i["InstanceId"]
    rds = aws("rds", "describe-db-instances", check=False) or {}
    if any(d["DBInstanceIdentifier"] == "gb-bench-db" for d in rds.get("DBInstances", [])):
        st["rds"] = "gb-bench-db"
    sgs = aws("ec2", "describe-security-groups", "--filters", "Name=group-name,Values=gb-bench-*", check=False) or {}
    for g in sgs.get("SecurityGroups", []):
        st.setdefault("sg", {})[g["GroupName"]] = g["GroupId"]
    roles = aws("iam", "list-roles", check=False) or {}
    if any(r["RoleName"] == "gb-bench-role" for r in roles.get("Roles", [])):
        st["iam"] = True
    ident = aws("sts", "get-caller-identity", check=False) or {}
    if ident.get("Account"):
        b = f"gb-bench-{ident['Account']}-{REGION}"
        buckets = aws("s3api", "list-buckets", check=False) or {}
        if any(x["Name"] == b for x in buckets.get("Buckets", [])):
            st["bucket"], st["bucket_created"] = b, True
    return st


def down():
    st = discover(load_state())
    log("리소스 삭제 시작")
    ids = [st.get(k) for k in ("app", "load") if st.get(k)]
    if ids:
        aws("ec2", "terminate-instances", "--instance-ids", *ids, check=False)
    if st.get("rds"):
        aws("rds", "delete-db-instance", "--db-instance-identifier", "gb-bench-db", "--skip-final-snapshot", "--delete-automated-backups", check=False)
    if ids:
        aws("ec2", "wait", "instance-terminated", "--instance-ids", *ids, check=False, text_out=True)
        log("  EC2 종료됨")
    if st.get("rds"):
        aws("rds", "wait", "db-instance-deleted", "--db-instance-identifier", "gb-bench-db", check=False, text_out=True)
        log("  RDS 삭제됨")
    bucket = st.get("bucket")
    if bucket and st.get("bucket_created"):
        aws("s3", "rm", f"s3://{bucket}", "--recursive", "--only-show-errors", check=False, text_out=True)
        aws("s3api", "delete-bucket", "--bucket", bucket, check=False)
        log("  S3 버킷 삭제")
    for name in ("gb-bench-db", "gb-bench-app", "gb-bench-load"):
        gid = st.get("sg", {}).get(name)
        for _ in range(12):
            if not gid or aws("ec2", "delete-security-group", "--group-id", gid, check=False) is not None:
                break
            time.sleep(10)
    log("  보안 그룹 삭제")
    if st.get("iam"):
        aws("iam", "remove-role-from-instance-profile", "--instance-profile-name", "gb-bench-role", "--role-name", "gb-bench-role", check=False)
        aws("iam", "delete-instance-profile", "--instance-profile-name", "gb-bench-role", check=False)
        aws("iam", "detach-role-policy", "--role-name", "gb-bench-role", "--policy-arn", "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore", check=False)
        aws("iam", "delete-role-policy", "--role-name", "gb-bench-role", "--policy-name", "read-bench-bucket", check=False)
        aws("iam", "delete-role", "--role-name", "gb-bench-role", check=False)
        log("  IAM 삭제")
    leftovers = status(quiet=True)
    for secret_file in (PW_FILE, JWT_FILE):
        if os.path.exists(secret_file):
            os.unlink(secret_file)
    if os.path.exists(STATE_FILE):
        os.unlink(STATE_FILE)
    log("삭제 확인: " + ("남은 gb-bench 리소스 없음" if not leftovers else f"남은 것 있음! {leftovers}"))
    return not leftovers


def status(quiet=False):
    left = []
    ec2 = aws("ec2", "describe-instances", "--filters", "Name=tag:Name,Values=gb-bench-*", check=False) or {}
    left += [i["InstanceId"] for r in ec2.get("Reservations", []) for i in r["Instances"] if i["State"]["Name"] not in ("terminated",)]
    rds = aws("rds", "describe-db-instances", check=False) or {}
    left += [d["DBInstanceIdentifier"] for d in rds.get("DBInstances", []) if d["DBInstanceIdentifier"].startswith("gb-bench")]
    sgs = aws("ec2", "describe-security-groups", "--filters", "Name=group-name,Values=gb-bench-*", check=False) or {}
    left += [g["GroupName"] for g in sgs.get("SecurityGroups", [])]
    roles = aws("iam", "list-roles", check=False) or {}
    left += [r["RoleName"] for r in roles.get("Roles", []) if r["RoleName"].startswith("gb-bench")]
    buckets = aws("s3api", "list-buckets", check=False) or {}
    left += [b["Name"] for b in buckets.get("Buckets", []) if b["Name"].startswith("gb-bench")]
    if not quiet:
        log("남은 gb-bench 리소스: " + (", ".join(left) if left else "없음"))
    return left


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else ""
    keep = "--keep" in sys.argv
    if cmd == "up":
        up()
    elif cmd == "run":
        run()
    elif cmd == "down":
        down()
    elif cmd == "status":
        status()
    elif cmd == "all":
        try:
            up()
            run()
        finally:
            if keep:
                log("--keep: 리소스를 남겨 둠. 끝나면 down을 실행할 것(비용 발생 중)")
            else:
                down()
    else:
        print(__doc__)
