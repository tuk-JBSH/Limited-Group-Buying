# 리눅스와 AWS 서버 기초 (이 프로젝트의 배포에서 쓴 것만)

배포 대상은 Amazon Linux 2023 EC2 한 대이고, 접속은 SSH가 아니라 SSM이다. 아래는 그 서버를 만들고 다루면서 필요했던 것을 순서대로 정리한 것이다. 명령은 `load-tests/aws/cd_env.py`, `.github/workflows/deploy.yml`에 실제로 쓰인 것이다.

## 1. 디렉토리 관례
| 경로 | 무엇을 두나 | 이 프로젝트 |
|---|---|---|
| `/etc` | **설정 파일** | `/etc/gb.env`(환경 변수 파일), `/etc/systemd/system/gb-app.service`(서비스 정의) |
| `/opt` | 직접 설치한 앱 | `/opt/gb/app.jar` |
| `/var/log` | 로그 | `/var/log/gb-setup.log`(첫 부팅 스크립트 로그) |
| `/home/ec2-user` | 사용자 홈 | 쓰지 않음 |
| `/tmp` | 임시 파일 | 쓰지 않음 |
- 설정은 `/etc`, 직접 설치한 프로그램은 `/opt`라는 관례를 따르면 다른 사람이 서버를 열었을 때 어디를 볼지 안다.
- `/etc` 같은 시스템 경로에 쓰려면 root 권한이 필요하다. SSM의 `AWS-RunShellScript`는 root로 실행되므로 `sudo` 없이 쓸 수 있다.

## 2. 권한 읽기: `ls -l`
```
-rw-r--r--. 1 ec2-user root 70616244 ... app.jar
```
- 첫 글자 `-`는 파일(디렉토리는 `d`). 이어서 **소유자 / 그룹 / 그 외** 세 덩어리의 읽기(r)·쓰기(w)·실행(x).
- `rw-r--r--`은 소유자는 읽고 쓰기, 그룹과 그 외는 읽기만. 숫자로는 `644`(r=4, w=2, x=1의 합).
- **`chmod 600 /etc/gb.env`:** 소유자만 읽고 쓰기. 비밀번호가 든 환경 파일을 다른 사용자가 못 읽게 한다.
- `chown ec2-user app.jar`: 파일 소유자를 바꾼다. 서비스가 `User=ec2-user`로 실행되므로 JAR를 읽을 수 있어야 한다.
- **환경 파일에 비밀번호를 그대로 적어도 되나:** 파일 권한을 600으로 두고, 서버에 들어올 수 있는 사람이 IAM 권한을 가진 사람뿐이라면 이 규모에서는 허용 가능한 방식이다. 한계도 있다. SSM 명령 기록에 값이 남을 수 있어서, 이 프로젝트는 측정·검증용 임시 비밀번호만 쓰고 끝나면 DB와 함께 지웠다. 운영에서는 Secrets Manager 같은 비밀 저장소를 쓴다.

## 3. 환경 파일 만들기: heredoc
```bash
cat > /etc/gb.env <<EOF
MYSQL_HOST=...
EOF
```
- `<<EOF ... EOF`는 그 사이 줄을 표준 입력으로 넘긴다. `cat > 파일`로 파일에 쓴다.
- 시작 표시에 따옴표를 붙여 `<<'EOF'`로 쓰면 안의 `$변수`를 지금 풀지 않고 글자 그대로 둔다. 서버에서 나중에 풀려야 하는 변수를 넘길 때 쓴다(`deploy.yml`).
- 환경 파일은 `KEY=VALUE` 한 줄씩이고, systemd가 `EnvironmentFile=`로 읽어 서비스 프로세스의 환경 변수로 준다. 앱의 `${MYSQL_HOST}` 같은 설정이 이 값으로 채워진다.

## 4. systemd 서비스
```ini
[Unit]
Description=gb app
After=network.target          # 네트워크가 올라온 뒤에 시작
[Service]
User=ec2-user                  # 이 사용자로 실행
WorkingDirectory=/opt/gb
EnvironmentFile=/etc/gb.env    # 환경 변수 파일
ExecStart=/usr/bin/java -Xms256m -Xmx512m -jar /opt/gb/app.jar
Restart=on-failure             # 비정상 종료 시 5초 뒤 다시 시작
RestartSec=5
[Install]
WantedBy=multi-user.target     # 부팅 시 자동 시작 대상
```
(설명용 주석을 붙였다. 실제 유닛 파일에서는 주석을 값 줄 끝에 쓰지 말고 별도 줄에 쓴다.)

| 명령 | 뜻 |
|---|---|
| `systemctl daemon-reload` | 유닛 파일을 고친 뒤 다시 읽는다 |
| `systemctl enable --now gb-app` | 부팅 시 자동 시작 등록 + 지금 시작 |
| `systemctl restart gb-app` | 재시작(배포 때 사용) |
| `systemctl is-active gb-app` | `active`/`failed` 등 상태 한 단어 |
| `journalctl -u gb-app --no-pager` | 서비스 로그 보기 |
- **`Restart=on-failure`의 부작용:** 깨진 JAR를 올리면 서비스가 시작–실패를 반복한다(롤백 시험 때 로그에서 확인). 그래서 배포 스크립트의 헬스체크가 필요하다.

## 5. 자주 쓴 확인 명령
| 하려는 일 | 명령 |
|---|---|
| 앱이 응답하는지 | `curl -s -o /dev/null -w '%{http_code}' localhost:8080/actuator/health` (200이면 정상) |
| 파일 시각·크기 | `ls -l --time-style=full-iso /opt/gb/` |
| 파일이 같은지 | `sha256sum 파일1 파일2` |
| 시각(UTC) | `date -u +%FT%TZ` (서버는 UTC, 한국은 +9시간) |
| 패키지 설치(Amazon Linux 2023) | `dnf install -y java-21-amazon-corretto-headless` |
| 패키지 이름 찾기 | `dnf search 키워드` |
- **첫 부팅 스크립트(user-data):** 인스턴스가 처음 뜰 때 한 번 root로 실행되는 스크립트. Java 설치와 JAR 받기를 여기서 하고, 끝나면 표시 파일(`/opt/gb/ready`)을 만든다. 로그는 `/var/log/gb-setup.log`.

## 6. 서버에 "키 없이" 들어가는 원리 (SSM)
- SSH는 서버가 22번 포트를 열고 사용자가 키 파일로 인증한다. 이 프로젝트의 서버는 **인바운드 포트가 하나도 없다.**
- 서버에는 **SSM 에이전트**가 떠 있고, 에이전트가 **서버 쪽에서 AWS로 먼저 연결**한다(아웃바운드). 그래서 포트를 열 필요가 없다.
- 에이전트가 AWS에 인증하는 수단이 **인스턴스 역할**(IAM 역할을 인스턴스에 붙인 것, 인스턴스 프로파일)이다. 역할에 `AmazonSSMManagedInstanceCore` 정책이 있어야 서버가 SSM에 나타난다.
- 사용자(또는 GitHub Actions)는 **자신의 IAM 권한으로** `aws ssm send-command`를 호출한다. 서버에 직접 접속하는 키는 어디에도 없다.
- 서버가 SSM 목록에 안 보이면: 역할이 안 붙었거나, 에이전트가 아직 안 떴거나(부팅 직후), 아웃바운드가 막혔거나(보안 그룹·네트워크).

## 7. IAM 개념 정리
| 개념 | 한 줄 | 이 프로젝트 |
|---|---|---|
| **사용자(User)** | 장기 자격증명(액세스 키)을 가진 신원 | `gb-cd-developer`(배포 키용, 검증 후 삭제) |
| **역할(Role)** | 임시 자격증명을 빌려 쓰는 신원. 누가 쓸 수 있는지(신뢰 정책)와 무엇을 할 수 있는지(권한 정책)로 구성 | EC2용 `gb-cd-ec2-role` |
| **인스턴스 프로파일** | 역할을 EC2에 붙이는 껍데기 | 역할과 같은 이름으로 생성 |
| **정책(Policy)** | JSON으로 쓴 허용·거부 규칙 | 최소 권한 인라인 정책 `gb-cd-deploy` |
| **액세스 키** | 키 ID(`AKIA…`)와 비밀 키 한 쌍. **비밀 키는 만들 때 한 번만 보임** | GitHub Secrets에 등록, 이후 삭제 |
| **SCP** | 조직이 계정 전체에 거는 상한. **명시적 거부는 어떤 권한으로도 못 뚫음** | OIDC 공급자 조회·다른 리전 조회가 막힘 |
- 사람은 **임시 자격증명**(`aws login`, 12시간)으로 CLI를 쓴다. 장기 키를 만들지 않아서 유출 위험이 작다.
- 이 계정(무료 플랜)에서 콘솔에 "사용자 그룹" 메뉴가 안 보인 이유: IAM 고급 기능이 계정 업그레이드 뒤에 켜지고 권한은 AWS가 관리하기 때문이다(`aws_notes.md`).
- 정책 읽는 요령: `Effect`(허용/거부), `Action`(무엇을), `Resource`(어디에), `Condition`(어떤 경우만). 이 프로젝트의 SSM 권한은 `Condition`의 태그(`ssm:resourceTag/Name`)로 대상을 한 인스턴스 그룹으로 좁혔다.

## 8. 네트워크 기초 (이 프로젝트의 구성)
- **보안 그룹**은 서버 단위 방화벽이다. DB 보안 그룹은 "앱 보안 그룹에서 오는 3306"만 허용한다. 출처를 IP가 아니라 **다른 보안 그룹**으로 지정하면, 서버가 바뀌어도 규칙이 유효하다.
- DB는 공개 접근 없이(`--no-publicly-accessible`) 같은 VPC 안에서만 접속한다.
- 공인 IPv4 주소는 시간당 요금이 붙으므로, 쓰지 않는 서버는 지운다.
