# AWS 계정·배포 메모 (2026-11-15 확인)

AWS 배포와 2대 측정을 시작하기 전에 확인한 계정 상태와 제약. 출처는 `aws` CLI 출력과 AWS 공식 문서이며, 확인하지 못한 것은 "미확인"으로 표시한다.

## 계정 상태 (CLI로 확인)
| 항목 | 값 |
|---|---|
| 플랜 | 무료 플랜(FREE, ACTIVE) — 무료 플랜 중에는 요금이 부과되지 않는다(청구 화면 문구) |
| 남은 크레딧 | $100 (가입 직후 화면 기준, 가입 안내의 추가 크레딧 조건은 미확인) |
| 만료일 | 2027-05-15 |
| 리전 | `ap-southeast-2`(시드니). 연락처 주소로 정해지고 **다른 리전에는 리소스를 만들 수 없다** |
| 로그인 신원 | 루트가 아니라 AWS가 관리하는 `AccountFullAccessRole`(assumed-role) |
| 자격 증명 | `aws login` 브라우저 로그인, 임시(12시간, 90일까지 갱신), **액세스 키 없음** |
| CLI 프로필 | `limited-group-buying` (`--profile limited-group-buying`) |

## 결정
- **IAM 사용자·그룹은 만들지 않는다.** 이 "새 AWS 경험"은 IAM 권한을 AWS가 관리(SCP·RCP)하고, IAM 그룹 같은 고급 기능은 계정 업그레이드 뒤에 켜진다. 임시 자격 증명 + 관리형 역할로 루트 사용과 장기 키 유출 위험이 모두 없다. 팀원이 필요하면 AWS Settings에서 초대한다.
- **무료 플랜을 유지한다(업그레이드하지 않는다).** 업그레이드하면 과금 보호가 사라진다. 되돌릴 수 있는지는 미확인.
- 프로젝트 `CLAUDE.md`에는 AWS 규칙 문서를 넣지 않는다(도움 수준을 매번 묻는 규칙 등이 이 프로젝트의 학습 방식과 맞지 않음). 아래 제약만 이 메모에 둔다.

## 무료 플랜에서 쓸 수 있는 서비스 (공식 문서의 Free Tier 목록)
- 포함: Amazon EC2, Amazon RDS, Amazon Aurora, Amazon ElastiCache(Redis 후보), Elastic Load Balancing, Amazon VPC, Systems Manager, Secrets Manager, CloudWatch, S3, ECR, IAM.
- 유료 플랜에서만: Kinesis, MSK(Kafka), MemoryDB, Redshift 등.
- 확인함(2026-11-15): EC2는 `t3.small`까지 생성됨, RDS는 **`db.t3.micro`/`db.t4g.micro`만** 선택 가능(`db.t3.small`은 거부), RDS MySQL 8.0은 표준 지원 종료로 연장 지원이 필요해 **8.4 계열**을 사용.
- 서비스가 안 될 때 확인 순서: `aws freetier get-account-plan-state` → Free Tier 목록 → Paid 목록 → 미지원 목록.

## 리소스를 만들 때 지킬 것 (공식 규칙 문서에서)
- 모든 리전 리소스는 프로젝트 리전(`ap-southeast-2`)에 만든다. 교차 리전 복제, 다중 리전 키, StackSets, Lambda@Edge는 쓸 수 없다.
- 갑자기 `AccessDenied`가 나면 지출 한도(유료 플랜)나 플랜 상태를 먼저 확인한다(AWS Settings > Billing).
- 측정이 끝나면 만든 리소스를 **전부 삭제**한다(삭제 확인 목록은 배포 체크리스트에 둔다).

## 설치한 도구 (WSL)
- `uv` 0.13.8, `aws-cli` 2.40.3 (모두 `~/.local/bin`, `PATH`는 `~/.bashrc`에 추가). 설치 스크립트는 받아서 내용 확인 후 실행했고 AWS CLI는 PGP 서명 검증을 통과했다.
- Agent Toolkit: 스킬 25개(`~/.claude/skills`)와 `aws-mcp` MCP 서버 설정(`~/.claude.json`, `~/.gemini/settings.json`). 두 설정 모두 `AWS_MCP_PROXY_PROFILES=limited-group-buying`로 지정했다. 변경 전 백업은 `~/.claude.json.bak-aws`. MCP와 스킬은 **새 세션에서 활성화**된다.
- 임시 자격 증명이 만료되면(12시간) `aws login --profile limited-group-buying`을 다시 실행한다(원격이면 `--remote`).

## 후속 메모 (2026-11-17)
- 이번 측정의 ALB 헬스체크는 `/api/v1/none`의 401·404를 성공으로 처리했다. 이 방식은 DB 연결이 끊겨도 앱이 떠 있으면 정상으로 보인다. Actuator를 붙였으므로 다음에는 헬스체크를 `/actuator/health`(성공 코드 200)로 바꾼다.
- 300/s 이상의 병목은 이번에 풀·스레드·DB를 구분하지 못했다. 다음 측정에서는 `load-tests/sample_metrics.py`로 앱 서버의 `hikari_pending`, `tomcat_busy`를 같이 기록한다(`docs/study/monitoring.md`).

## 측정 원자료: 앱 1대 직접 (2026-11-15, 정리 전 임시 기록)
환경: 앱 EC2 `t3.small`(Java 21, `-Xms512m -Xmx1g`, 풀 10·Tomcat 200 기본값) 1대 + RDS MySQL 8.4.13 `db.t3.micro`(20GiB gp3, 단일 AZ) + 부하 발생기 EC2 `t3.small`(k6 v2.3.0). 모두 `ap-southeast-2a`, 사설 IP로 직접 접속. 공동구매 20만 건(`seed_list.sql`, ENDED 90%·ONGOING 4%·UPCOMING 3%·SOLD_OUT 3%), 만료 배치 끔, 목록 요청만(`list_rate.js`), 단계마다 30초. 앱·DB 모두 UTC(시드와 앱의 시간대가 같음을 확인).

| 실행 | TTL | 시각(UTC) | 증거 |
|---|---|---|---|
| base1 | 0 | 약 10:05–10:11 | 포화 시 DB CPU 96–99.8%(정황), 설정 값은 측정 당시 프로세스 환경에서 직접 확인하지 못함 |
| cache1 | 5000 | 10:17:09~10:20:49 | 프로세스 환경 `GROUPBUYING_LIST_COUNT_TTL_MS=5000`(재시작 10:16:14) |
| cache2 | 5000 | 10:22:29~10:27:20 | 위와 같음(재시작 없음) |
| base2 | 0 | 10:30:37~10:33:53 | 사용자가 재시작 후 프로세스 환경에서 `=0` 확인 |

중앙값 / p95 / p99 (ms), 누락(`dropped`):
| 도착률 | base1 | base2 | cache1 | cache2 |
|---|---|---|---|---|
| 10/s | 47/87/114 (0) | 52/116/231 (0) | 12/62/85 (0) | 7/60/103 (0) |
| 20/s | 112/447/636 (0) | 87/284/399 (0) | 11/78/176 (0) | 7/25/83 (0) |
| 30/s | — | 281/648/921 (0) | — | — |
| 40/s | 2456/4679/4994 (103) | 2189/3675/3908 (85) | 9/32/106 (0) | 7/61/189 (0) |
| 60/s | 6294/15963/19483 (466) | 5752/13859/15978 (394) | 8/25/82 (0) | 6/15/87 (0) |
| 100/s | 11151/17118/22239 (1762) | — | 7/125/330 (0) | 7/28/130 (0) |
| 140/s | 11376/17196/18579 (2977) | — | 6/76/186 (0) | 6/49/400 (14) |
| 200/s | — | — | — | 6/52/149 (0) |
| 300/s | — | — | — | 11/431/952 (183) |

- 기준은 30/s에서 이미 느려지고(중앙값 약 5배) 40/s에서 포화한다. 캐시는 200/s까지 안정이고 300/s에서 처음 누락이 생긴다.
- 포화 도착률: 기준 30–40/s, 캐시 200–300/s → 약 5–10배(구간 값이라 비율도 범위).
- 기준 포화 때 DB CPU 96–99.8%, 캐시 140–300/s에서 DB CPU 최대 35%·앱 서버 5분 평균 27% 이하. 300/s의 병목은 미확인(후보: 커넥션 풀 10, Tomcat 스레드, GC, k6 VU 400).
- DB 초과 크레딧(unlimited 모드)은 기준 측정 후 약 2.4, 앱 서버·부하 발생기는 0.
- 한계: 각 조건 1–2회, 로컬(Case 15)과 DB 사양이 달라 절대값 비교 불가, base1은 60/s 예열이 DB를 먼저 포화시켰을 수 있음(이후 예열을 10–20/s로 낮춤).

## 만든 리소스 목록 (`ap-southeast-2`) — **2026-11-15 전부 삭제 완료**
삭제 후 확인: EC2 3대 terminated, RDS·RDS 스냅샷 0, ALB·대상 그룹 0, AMI·EBS 스냅샷·볼륨 0, 탄력적 IP·NAT 0, S3 버킷 0, `gb-*` 보안 그룹·IAM 역할 0(기본 보안 그룹 `default`만 남음). 측정 환경을 다시 만들려면 아래 표와 `Case 16`의 구성을 따른다.
| 종류 | 이름 / ID |
|---|---|
| EC2 | `gb-app-a` `i-057ad78a8190e889e`(172.31.7.166), `gb-app-b` `i-0361f0998c6bfb347`(172.31.11.240), 부하 발생기 `i-0a7c56cc147d8991b`(172.31.11.168, 이름 태그를 `gb-load-1`로 고칠 것) |
| 디스크(EBS) | 위 3대의 루트 볼륨 |
| AMI / 스냅샷 | `gb-app-img` `ami-090109977e4b17cf7` / `snap-0bf0bd27c98ec020a` (**`/etc/gb.env`에 DB 비밀번호 포함**, 반드시 삭제) |
| RDS | `gb-db` (MySQL 8.4.13, `db.t3.micro`, 자동 백업 끔, 최종 스냅샷 만들지 않기) |
| ALB / 대상 그룹 / 리스너 | `gb-alb`(내부) / `gb-tg` / HTTP 80 |
| S3 | `gb-deploy-092620891937-ap-southeast-2-an` (`app/`, `tools/k6`, `scripts/`, `seed/` 객체를 지운 뒤 버킷 삭제) |
| 보안 그룹 | `gb-load`, `gb-alb`, `gb-app`, `gb-db` (참조 관계 때문에 `gb-db` → `gb-app` → `gb-alb` → `gb-load` 순서로 삭제) |
| IAM | 역할 `gb-ec2-role`(+ 인라인 정책 `Read-Object-On-Bucket`, 인스턴스 프로파일) |
| 삭제 순서 | ALB·리스너·대상 그룹 → EC2 3대 종료 → RDS 삭제 → AMI 등록 해제 + 스냅샷 삭제 → S3 비우고 삭제 → 보안 그룹 → IAM 역할 |

## 측정 원자료: ALB 경유와 앱 2대 (2026-11-15, UTC)
| 실행 | 시각 | 중앙값/p95/p99 ms (누락) |
|---|---|---|
| ALB + 앱 A만 | 11:43:17~11:45:53 | 200/s 16/182/302 (10) · 300/s 18/183/330 (28) · 400/s 386/1901/2497 (1067) · 500/s 864/1813/2292 (2556) |
| ALB + 앱 A·B | 11:47:41~11:50:53 | 200/s 10/110/599 (67) · 300/s 21/497/876 (146) · 400/s 228/968/1713 (246) · 500/s 517/3073/4430 (3372) · 600/s 614/2901/3540 (5908) |
| 캐시 불일치 | 11:53:33 시작 | 삽입 t=10.0초, 앱 A 10.7초에 180002, 앱 B 13.4초에 180002(약 2.7초 어긋남) |
- 모두 TTL 5000, 서버 재시작 후 20초 안에 기동(`401`), 예열 50/s 20초. 시험으로 넣은 행 2건(`round` 900001·900002)은 삭제하고 20만 건 분포(ENDED 18만·ONGOING 8천·UPCOMING 6천·SOLD_OUT 6천)를 확인함.
- 지표(CloudWatch): DB CPU 1분 최대 200/s 45% → 300–400/s 76% → 500–600/s 91%, DB CPU 크레딧 잔액 0(초과 크레딧 모드, 초과분 약 6), 앱 A·B CPU 5분 평균 29%·32%, 부하 발생기 14%, ALB 평균 응답 500–600/s 구간 약 0.4–1.0초.

## 자동화 도구 `load-tests/aws/bench.py` (2026-11-19)
- `python3 -I load-tests/aws/bench.py <up|run|down|status|all>`: 보안 그룹, IAM 역할(SSM 접속 + 전용 버킷 읽기), S3, RDS MySQL 8.4 `db.t3.micro`, 앱·부하 발생기 EC2를 만들고(약 6분), 시드와 offset→cursor→offset→cursor 측정, CloudWatch 수집, 삭제와 계정 조회 확인까지 자동으로 한다. 이름은 모두 `gb-bench-*`다. `all`은 실패해도 삭제를 시도한다(`--keep`이면 건너뜀).
- 앱은 `c7i-flex.large`를 먼저 시도하고 거부되면 `t3.small`로 만든다(이번에는 `c7i-flex.large`가 허용됐다). RDS는 `db.t3.micro`뿐이다.
- 비밀번호는 무작위로 만들어 `~/.gb-aws-state/db_password`(권한 600)에만 두고 출력하지 않으며, 삭제 때 함께 지운다. SSM 명령 기록에는 남을 수 있어 측정용 임시 비밀번호로만 쓴다.
- 전제: `aws login --profile limited-group-buying` 로그인(12시간 유효), jar(`GB_JAR`)와 k6(`GB_K6`, 리눅스 x86_64) 경로.
- 한 번 실행 비용은 약 $0.3(약 1.5시간). 이번 실행(Case 18)은 삭제 후 계정 전체 조회로 EC2·RDS·스냅샷·볼륨·버킷·보안 그룹·IAM·탄력적 IP가 모두 0임을 확인했다.


## 수동 배포(CD) 구성과 검증 (2026-11-19)
`main`의 코드를 서버에 올리는 흐름을 GitHub Actions 수동 실행(`.github/workflows/deploy.yml`, `workflow_dispatch`)으로 만들고 AWS에서 검증했다.

### 흐름
1. JAR 빌드(`./gradlew bootJar -x test`, 같은 커밋은 `ci.yml`이 `main`에서 이미 테스트).
2. IAM 사용자 키로 AWS 로그인(`aws-actions/configure-aws-credentials`), JAR를 `s3://<버킷>/app/app.jar`에 업로드.
3. SSM `send-command`로 서버에서 새 JAR를 받아 `app.jar.prev`로 백업 후 교체, `systemctl restart gb-app`, `/actuator/health`가 200이 될 때까지 최대 90초 확인.
4. 헬스체크가 실패하면 직전 JAR로 되돌려 다시 시작하고 워크플로를 실패로 끝낸다. SSM 명령은 비동기라 `get-command-invocation`을 5초마다 읽어 최종 상태를 확인한다(최대 5분).

### 배포 대상 `load-tests/aws/cd_env.py up|status|down`
- 이름이 `gb-cd-*`인 S3 버킷(JAR 보관), 보안 그룹 2개, IAM 역할(SSM 접속 + 이 버킷 읽기), RDS MySQL 8.4 `db.t3.micro`, EC2 `t3.micro` 1대(systemd 서비스 `gb-app`, 환경 파일 `/etc/gb.env`). 인터넷에 열린 포트는 없고 SSM으로만 접속한다. 부하 측정용 `bench.py`와 이름·상태 파일(`~/.gb-aws-state-cd`)이 분리돼 있다.
- 이번 실행에서 `up`은 약 6분 만에 끝났고(19:19:56 시작, 19:26:03 헬스체크 통과), 마지막에 `down`이 남은 `gb-cd` 리소스 0을 확인했다.

### 인증 방식: OIDC 대신 IAM 사용자 키
- 원래 계획은 GitHub OIDC로 키 없이 IAM 역할을 위임받는 것이었다. 그러나 이 계정(무료 플랜)에서는 `iam:GetOpenIDConnectProvider`가 서비스 제어 정책(SCP)의 명시적 거부로 막혀 있었고, 콘솔에서 공급자를 추가하려 하자 "고급 기능을 활성화하세요(유료 플랜 필요)"가 나왔다. 유료 플랜은 과금 보호가 사라져 올리지 않았다.
- 대신 배포 전용 IAM 사용자의 액세스 키를 GitHub Secrets(`AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`)에 두었다. 권한은 최소로 제한했다.
  - `s3:PutObject`: 이 버킷의 `app/*`만
  - `ssm:SendCommand`: `Name=gb-cd-app` 태그가 붙은 인스턴스와 `AWS-RunShellScript` 문서만(인스턴스 ID를 박지 않아 서버를 다시 만들어도 정책이 유효)
  - `ssm:GetCommandInvocation`: 결과 조회(이 API는 리소스를 지정할 수 없어 `*`)
- 한계: 장기 키라서 유출 위험이 OIDC보다 크다. 운영에서는 OIDC(또는 사내 SSO 기반 역할)를 권장하고, 이 키는 검증이 끝난 뒤 삭제했다.

### 검증 결과
| 항목 | 결과 |
|---|---|
| 첫 배포(Actions 실행) | 성공. 워크플로 총 2분 24초, 서버 스크립트 `deploy ok after 20s`, 최종 상태 `Success` |
| 서버 확인(읽기 전용) | `app.jar`가 새 시각으로 교체, `app.jar.prev`가 이전 파일로 존재, `gb-app` 재시작(`active`), `/actuator/health`가 `UP` |
| 롤백 시험 | 4KB 무작위 파일(깨진 JAR)을 S3에 올리고 `deploy.yml`의 서버 스크립트를 SSM으로 실행: `health check failed, rolling back`, SSM 상태 `Failed`(워크플로라면 실패 처리), 서버는 원래 JAR로 복구되어 `active`, 헬스체크 200. 서비스 로그에 `Invalid or corrupt jarfile` 후 정상 기동 확인 |

시험에서 발견한 빈틈 2가지는 이후 `deploy.yml`에서 고쳤다(PR #37). 다만 **고친 뒤의 스크립트는 실행 시험을 하지 않았다**(시험용 리소스를 이미 삭제했고, 문법만 `bash -n`으로 확인).
- 롤백 직후 헬스체크가 없어 복구 성공 여부를 스크립트가 확인하지 않았다 → 롤백 뒤에도 같은 헬스체크를 돌리고 `rollback ok` / `rollback ALSO failed`를 남기도록 했다.
- 롤백이 `mv`로 되돌려 `app.jar.prev`가 사라졌다 → `cp`로 바꿔 유지한다.

### 한계
- 수동 실행(`workflow_dispatch`)이다. `main` 병합 시 자동 배포가 아니다(서버가 꺼져 있을 때 매번 실패하지 않게 하려는 선택).
- 단일 서버라 교체하는 동안 짧게 서비스가 끊긴다(무중단 배포 아님).
- DB 마이그레이션(Flyway)은 앱 기동 때 실행되므로, 호환되지 않는 변경은 롤백으로 되돌릴 수 없다.

### 정리 절차(실행함)
`cd_env.py down`(EC2·RDS·S3·보안 그룹·IAM 역할) → IAM 사용자의 인라인 정책, 액세스 키, 사용자 삭제 → GitHub Secrets 2개와 Variable 삭제. 삭제 뒤 EC2·RDS·버킷 조회가 모두 비어 있음을 확인했다.
