#!/usr/bin/env python3
"""CD(자동 배포) 검증용 배포 대상을 만들고 지운다. 부하 측정용 bench.py와 리소스 이름(gb-cd-*)·상태 파일이 분리돼 있다.

구성: S3 버킷(JAR 보관) + 보안 그룹 2개 + EC2 t3.micro 1대(systemd 서비스 gb-app) + RDS MySQL 8.4 db.t3.micro. 인터넷에 열린 포트 없음(SSM으로만 접속).
사용: python3 -I load-tests/aws/cd_env.py <up|status|down>
  up      리소스를 만들고 앱이 /actuator/health 200을 줄 때까지 기다린다(약 12분). 먼저 ./gradlew bootJar -x test 로 build/libs의 jar를 만들어 둘 것
  down    만든 리소스를 모두 지우고 남은 것이 없는지 확인
전제: `aws login --profile limited-group-buying`으로 로그인한 상태.
배포 약속(CD가 따르는 규칙): JAR는 s3://<버킷>/app/app.jar, 서버에서는 /opt/gb/app.jar, 재시작은 `systemctl restart gb-app`.
비밀번호·JWT 비밀키는 무작위로 만들어 ~/.gb-aws-state-cd/ 아래(권한 600)에만 두고 화면·로그에 찍지 않는다.
"""
import glob, json, os, secrets, sys, textwrap, time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bench as b  # 같은 헬퍼(aws, ssm_run, ensure_sg 등)를 쓰되, 상태 파일 경로만 CD 전용으로 바꾼다

b.STATE_DIR = os.path.expanduser("~/.gb-aws-state-cd")
b.STATE_FILE = os.path.join(b.STATE_DIR, "state.json")
b.PW_FILE = os.path.join(b.STATE_DIR, "db_password")
JWT_FILE = os.path.join(b.STATE_DIR, "jwt_secret")
aws, log, ssm_run = b.aws, b.log, b.ssm_run
REGION, AZ = b.REGION, b.AZ
ROLE, DB, APP_NAME = "gb-cd-ec2-role", "gb-cd-db", "gb-cd-app"


def jwt_secret():
    os.makedirs(b.STATE_DIR, mode=0o700, exist_ok=True)
    if not os.path.exists(JWT_FILE):
        fd = os.open(JWT_FILE, os.O_WRONLY | os.O_CREAT, 0o600)
        with os.fdopen(fd, "w") as f:
            f.write(secrets.token_hex(32))
    return open(JWT_FILE).read().strip()


def bucket_name():
    return f"gb-cd-{aws('sts', 'get-caller-identity')['Account']}-{REGION}"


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
ExecStart=/usr/bin/java -Xms256m -Xmx512m -jar /opt/gb/app.jar
Restart=on-failure
RestartSec=5
[Install]
WantedBy=multi-user.target
EOF
chown ec2-user /opt/gb/app.jar
systemctl daemon-reload
systemctl enable --now gb-app
"""

WAIT_UP = ("for i in $(seq 1 90); do c=$(curl -s -o /dev/null -w '%{http_code}' localhost:8080/actuator/health); "
           "[ \"$c\" = 200 ] && echo up_after_${i}x2s && exit 0; sleep 2; done; echo APP_NOT_UP; exit 1")


def up():
    st = b.load_state()
    ident = aws("sts", "get-caller-identity")
    log(f"계정 {ident['Account']}, 신원 {ident['Arn'].split('/')[1]}")
    jar = os.environ.get("GB_JAR") or next(iter(sorted(glob.glob(os.path.join(b.ROOT, "build", "libs", "*-SNAPSHOT.jar")))), None)
    if not jar:
        raise SystemExit("jar가 없다: ./gradlew bootJar -x test 후 다시 실행")
    bucket = bucket_name()
    st["bucket"] = bucket
    pw, jwt = b.password(), jwt_secret()

    vpc = aws("ec2", "describe-vpcs", "--filters", "Name=isDefault,Values=true")["Vpcs"][0]["VpcId"]
    subnet = aws("ec2", "describe-subnets", "--filters", f"Name=vpc-id,Values={vpc}", f"Name=availability-zone,Values={AZ}")["Subnets"][0]["SubnetId"]
    log("1/5 보안 그룹")
    b.ensure_sg(st, APP_NAME, "cd app server", vpc)
    b.ensure_sg(st, DB, "cd database", vpc, APP_NAME, 3306)

    log("2/5 IAM 역할(SSM 접속 + 이 버킷 읽기 전용)")
    if not st.get("iam"):
        trust = json.dumps({"Version": "2012-10-17", "Statement": [{"Effect": "Allow", "Principal": {"Service": "ec2.amazonaws.com"}, "Action": "sts:AssumeRole"}]})
        aws("iam", "create-role", "--role-name", ROLE, "--assume-role-policy-document", trust)
        aws("iam", "attach-role-policy", "--role-name", ROLE, "--policy-arn", "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore")
        pol = json.dumps({"Version": "2012-10-17", "Statement": [{"Effect": "Allow", "Action": "s3:GetObject", "Resource": f"arn:aws:s3:::{bucket}/*"}]})
        aws("iam", "put-role-policy", "--role-name", ROLE, "--policy-name", "read-cd-bucket", "--policy-document", pol)
        aws("iam", "create-instance-profile", "--instance-profile-name", ROLE)
        aws("iam", "add-role-to-instance-profile", "--instance-profile-name", ROLE, "--role-name", ROLE)
        st["iam"] = True
        b.save_state(st)

    log("3/5 S3 버킷과 첫 JAR 업로드")
    if not st.get("bucket_created"):
        aws("s3api", "create-bucket", "--bucket", bucket, "--create-bucket-configuration", f"LocationConstraint={REGION}")
        aws("s3api", "put-public-access-block", "--bucket", bucket, "--public-access-block-configuration",
            "BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true")
        st["bucket_created"] = True
        b.save_state(st)
    aws("s3", "cp", jar, f"s3://{bucket}/app/app.jar", "--only-show-errors", text_out=True)

    log("4/5 RDS MySQL 8.4 db.t3.micro 만들기 (약 10분)")
    if not st.get("rds"):
        opts = aws("rds", "describe-orderable-db-instance-options", "--engine", "mysql", "--db-instance-class", "db.t3.micro",
                   "--query", "OrderableDBInstanceOptions[].EngineVersion", check=False) or []
        v84 = sorted({v for v in opts if v.startswith("8.4.")}, key=lambda v: [int(x) for x in v.split(".")])
        ver = v84[-1] if v84 else "8.4.13"
        aws("rds", "create-db-instance", "--db-instance-identifier", DB, "--db-instance-class", "db.t3.micro",
            "--engine", "mysql", "--engine-version", ver, "--allocated-storage", "20", "--storage-type", "gp3",
            "--master-username", "admin", "--master-user-password", pw, "--db-name", "groupbuying",
            "--vpc-security-group-ids", st["sg"][DB], "--availability-zone", AZ, "--no-publicly-accessible",
            "--backup-retention-period", "0", "--no-multi-az", "--no-deletion-protection", "--monitoring-interval", "0",
            "--no-enable-performance-insights", "--no-auto-minor-version-upgrade")
        st["rds"] = DB
        b.save_state(st)

    log("5/5 EC2 t3.micro 만들기")
    if not st.get("app"):
        ami = aws("ssm", "get-parameter", "--name", "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64",
                  "--query", "Parameter.Value", text_out=True)
        retry = "for i in $(seq 1 30); do {cmd} && break; sleep 10; done"
        ud = textwrap.dedent(f"""\
            #!/bin/bash
            exec > /var/log/gb-setup.log 2>&1
            dnf install -y java-21-amazon-corretto-headless
            mkdir -p /opt/gb
            {retry.format(cmd=f"aws s3 cp s3://{bucket}/app/app.jar /opt/gb/app.jar --region {REGION}")}
            touch /opt/gb/ready
            """)
        for attempt in range(8):
            try:
                r = aws("ec2", "run-instances", "--image-id", ami, "--instance-type", "t3.micro", "--count", "1",
                        "--iam-instance-profile", f"Name={ROLE}", "--metadata-options", "HttpTokens=required,HttpEndpoint=enabled",
                        "--network-interfaces", f"DeviceIndex=0,SubnetId={subnet},AssociatePublicIpAddress=true,Groups={st['sg'][APP_NAME]}",
                        "--user-data", ud, "--tag-specifications",
                        f"ResourceType=instance,Tags=[{{Key=Name,Value={APP_NAME}}}]", f"ResourceType=volume,Tags=[{{Key=Name,Value={APP_NAME}}}]")
                break
            except RuntimeError as e:
                if "Invalid IAM Instance Profile" in str(e) or "iamInstanceProfile" in str(e):
                    log("  IAM 인스턴스 프로파일 전파 대기")
                    time.sleep(10)
                    continue
                raise
        else:
            raise RuntimeError("EC2를 만들지 못했다")
        st["app"] = r["Instances"][0]["InstanceId"]
        b.save_state(st)
    log(f"  EC2 {st['app']}")

    log("RDS와 서버 준비 대기")
    aws("rds", "wait", "db-instance-available", "--db-instance-identifier", DB, text_out=True)
    st["db_host"] = aws("rds", "describe-db-instances", "--db-instance-identifier", DB)["DBInstances"][0]["Endpoint"]["Address"]
    b.save_state(st)
    for _ in range(60):
        info = aws("ssm", "describe-instance-information", "--filters", f"Key=InstanceIds,Values={st['app']}", check=False)
        if info and info.get("InstanceInformationList"):
            _, out = ssm_run(st["app"], ["test -f /opt/gb/ready && echo READY || echo WAIT"], timeout=60, quiet=True)
            if "READY" in out:
                break
        time.sleep(15)
    else:
        raise RuntimeError("서버 준비 시간 초과(/var/log/gb-setup.log 확인)")
    log("  서버 준비 완료. 환경 파일과 systemd 유닛을 쓰고 서비스를 시작한다(비밀값은 출력하지 않음)")
    ssm_run(st["app"], APP_SETUP.format(host=st["db_host"], pw=pw, jwt=jwt).splitlines(), timeout=120)
    status, out = ssm_run(st["app"], [WAIT_UP], timeout=240)
    log(f"  헬스체크: {out.strip()} ({status})")
    log(f"up 완료. 인스턴스 {st['app']}, 버킷 {bucket}")


def discover(st):
    ec2 = aws("ec2", "describe-instances", "--filters", f"Name=tag:Name,Values={APP_NAME}", check=False) or {}
    for r in ec2.get("Reservations", []):
        for i in r["Instances"]:
            if i["State"]["Name"] != "terminated":
                st["app"] = i["InstanceId"]
    rds = aws("rds", "describe-db-instances", check=False) or {}
    if any(d["DBInstanceIdentifier"] == DB for d in rds.get("DBInstances", [])):
        st["rds"] = DB
    sgs = aws("ec2", "describe-security-groups", "--filters", "Name=group-name,Values=gb-cd-*", check=False) or {}
    for g in sgs.get("SecurityGroups", []):
        st.setdefault("sg", {})[g["GroupName"]] = g["GroupId"]
    if any(r["RoleName"] == ROLE for r in (aws("iam", "list-roles", check=False) or {}).get("Roles", [])):
        st["iam"] = True
    bn = bucket_name()
    if any(x["Name"] == bn for x in (aws("s3api", "list-buckets", check=False) or {}).get("Buckets", [])):
        st["bucket"], st["bucket_created"] = bn, True
    return st


def down():
    st = discover(b.load_state())
    log("리소스 삭제 시작")
    if st.get("app"):
        aws("ec2", "terminate-instances", "--instance-ids", st["app"], check=False)
    if st.get("rds"):
        aws("rds", "delete-db-instance", "--db-instance-identifier", DB, "--skip-final-snapshot", "--delete-automated-backups", check=False)
    if st.get("app"):
        aws("ec2", "wait", "instance-terminated", "--instance-ids", st["app"], check=False, text_out=True)
        log("  EC2 종료됨")
    if st.get("rds"):
        aws("rds", "wait", "db-instance-deleted", "--db-instance-identifier", DB, check=False, text_out=True)
        log("  RDS 삭제됨")
    if st.get("bucket") and st.get("bucket_created"):
        aws("s3", "rm", f"s3://{st['bucket']}", "--recursive", "--only-show-errors", check=False, text_out=True)
        aws("s3api", "delete-bucket", "--bucket", st["bucket"], check=False)
        log("  S3 버킷 삭제")
    for name in (DB, APP_NAME):
        gid = st.get("sg", {}).get(name)
        for _ in range(12):
            if not gid or aws("ec2", "delete-security-group", "--group-id", gid, check=False) is not None:
                break
            time.sleep(10)
    log("  보안 그룹 삭제")
    if st.get("iam"):
        aws("iam", "remove-role-from-instance-profile", "--instance-profile-name", ROLE, "--role-name", ROLE, check=False)
        aws("iam", "delete-instance-profile", "--instance-profile-name", ROLE, check=False)
        aws("iam", "detach-role-policy", "--role-name", ROLE, "--policy-arn", "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore", check=False)
        aws("iam", "delete-role-policy", "--role-name", ROLE, "--policy-name", "read-cd-bucket", check=False)
        aws("iam", "delete-role", "--role-name", ROLE, check=False)
        log("  IAM 삭제")
    left = status(quiet=True)
    for f in (b.PW_FILE, JWT_FILE, b.STATE_FILE):
        if os.path.exists(f):
            os.unlink(f)
    log("삭제 확인: " + ("남은 gb-cd 리소스 없음" if not left else f"남은 것 있음! {left}"))
    return not left


def status(quiet=False):
    left = []
    ec2 = aws("ec2", "describe-instances", "--filters", f"Name=tag:Name,Values={APP_NAME}", check=False) or {}
    left += [i["InstanceId"] for r in ec2.get("Reservations", []) for i in r["Instances"] if i["State"]["Name"] != "terminated"]
    left += [d["DBInstanceIdentifier"] for d in (aws("rds", "describe-db-instances", check=False) or {}).get("DBInstances", []) if d["DBInstanceIdentifier"] == DB]
    left += [g["GroupName"] for g in (aws("ec2", "describe-security-groups", "--filters", "Name=group-name,Values=gb-cd-*", check=False) or {}).get("SecurityGroups", [])]
    left += [r["RoleName"] for r in (aws("iam", "list-roles", check=False) or {}).get("Roles", []) if r["RoleName"] == ROLE]
    left += [x["Name"] for x in (aws("s3api", "list-buckets", check=False) or {}).get("Buckets", []) if x["Name"].startswith("gb-cd-")]
    if not quiet:
        log("남은 gb-cd 리소스: " + (", ".join(left) if left else "없음"))
    return left


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else ""
    if cmd == "up":
        up()
    elif cmd == "down":
        down()
    elif cmd == "status":
        status()
    else:
        print(__doc__)
