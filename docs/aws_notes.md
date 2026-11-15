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
- 미확인: **EC2·RDS의 인스턴스 종류·크기 제한**(서비스 제어 정책으로 걸릴 수 있음). 구성안을 세우기 전에 실제로 한 대 만들어 보거나 정책 문서(`service control policies for the Free Tier for projects`)로 확인한다.
- 서비스가 안 될 때 확인 순서: `aws freetier get-account-plan-state` → Free Tier 목록 → Paid 목록 → 미지원 목록.

## 리소스를 만들 때 지킬 것 (공식 규칙 문서에서)
- 모든 리전 리소스는 프로젝트 리전(`ap-southeast-2`)에 만든다. 교차 리전 복제, 다중 리전 키, StackSets, Lambda@Edge는 쓸 수 없다.
- 갑자기 `AccessDenied`가 나면 지출 한도(유료 플랜)나 플랜 상태를 먼저 확인한다(AWS Settings > Billing).
- 측정이 끝나면 만든 리소스를 **전부 삭제**한다(삭제 확인 목록은 배포 체크리스트에 둔다).

## 설치한 도구 (WSL)
- `uv` 0.13.8, `aws-cli` 2.40.3 (모두 `~/.local/bin`, `PATH`는 `~/.bashrc`에 추가). 설치 스크립트는 받아서 내용 확인 후 실행했고 AWS CLI는 PGP 서명 검증을 통과했다.
- Agent Toolkit: 스킬 25개(`~/.claude/skills`)와 `aws-mcp` MCP 서버 설정(`~/.claude.json`, `~/.gemini/settings.json`). 두 설정 모두 `AWS_MCP_PROXY_PROFILES=limited-group-buying`로 지정했다. 변경 전 백업은 `~/.claude.json.bak-aws`. MCP와 스킬은 **새 세션에서 활성화**된다.
- 임시 자격 증명이 만료되면(12시간) `aws login --profile limited-group-buying`을 다시 실행한다(원격이면 `--remote`).
