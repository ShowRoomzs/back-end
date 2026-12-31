# 66 AWS 계정 이전 · RDS 분리 · 무중단 배포 매뉴얼

Dec 24, 2026 (Dec 30 수정: 월 $60 구성으로 변경 · Dec 31 수정: Claude Code + Terraform으로 실행) · @hc

새 AWS 계정으로 옮기면서 DB를 RDS로 분리하고, 배포를 무중단으로 바꾸는 작업 순서다. **Claude Code가 이 문서를 기준으로 실행한다.** 사람이 해야 하는 일은 **[사용자]**, Claude가 하는 일은 **[Claude]** 로 표시했다. 실행 방식은 A절, 사람이 할 일 전체는 A-5에 있다. 코드 기준은 `daec6508` 이다.

**결론**

- 구조는 **EC2 한 대(t4g.medium) + RDS MySQL 8.4(db.t4g.micro)** 다. 월 **$60쯤**이고, Activate $1,000이면 약 16개월이다(2-3).
- 무중단 배포는 EC2 안에서 한다. 새 앱을 옆에 띄우고, 응답을 확인한 뒤 nginx를 새 쪽으로 돌리고, 옛 앱을 내린다. 새 앱이 안 뜨면 옛 앱이 계속 서비스한다.
- CodeDeploy는 쓰지 않는다. GitHub Actions가 SSM으로 서버의 배포 스크립트를 실행한다(2-4).
- **이전 당일에는 점검 시간이 필요하다.** 무중단이 되는 것은 이전이 끝난 뒤의 배포부터다. 점검 길이는 리허설(9절)에서 잰다.
- 코드 변경(3절)을 먼저 넣어야 한다. 이것 없이 배포하면 앱 두 개가 겹치는 동안 푸시가 두 번 가거나, 같은 수취자의 지급 전송이 겹칠 수 있다.
- EC2와 DB가 한 대씩이라 **서버가 고장 나면 복구할 때까지 멈춘다.** 정식 오픈 뒤 늘리는 방법은 부록에 있다.
- 새 계정의 리소스는 **Terraform으로 만든다.** 5~7절의 `aws` 명령은 Terraform으로 옮길 **사양**(이름 · 값 · 옵션)이다. 서버 명령은 SSH 대신 SSM으로 Claude가 실행한다(A-3).

## A. 실행 방식 — Claude Code + Terraform

### A-1. 누가 무엇을 하나

| 구분 | 하는 일 |
|---|---|
| **[Claude]** · `aws-infra` 폴더 | 옛 계정 조회(`old` 프로필), 아래 「옛 계정에서 Claude가 바꿔도 되는 것」, 새 계정 Terraform 작성 · plan · apply, S3 복사, 서버 명령(SSM), 확인 · 점검 |
| **[Claude]** · `back-end` 저장소 | 3절 코드 변경, 7-5 배포 파일, 7-7 `deploy.yml`, 12절 정리 |
| **[사용자]** | 계정 · 결제 · MFA, `terraform apply` 와 푸시 · 옛 계정 변경 승인, 비밀값 입력, 옛 계정 밖(등록업체 등)의 DNS, 옛 EC2가 SSM에 없으면 옛 EC2에서 하는 일, 브라우저 확인 · 실결제, 진행 여부 결정 |

**`old` 프로필은 옛 계정 root로 로그인한다(12-31 사용자 결정).** 권한으로는 무엇이든 할 수 있으므로 규칙으로 막는다.

- 기본은 **조회만** 한다.
- **옛 계정에서 Claude가 바꿔도 되는 것**은 아래뿐이다. 실행 전에 명령 전체를 보여 주고 승인받는다.
  - 6-2 옛 버킷 정책에 `MigrationRead` 추가(이전 뒤 제거)
  - DNS가 옛 계정 Route 53에 있을 때의 레코드 추가 · 변경(6-1 · 7-6 · 10절 9 · 11번). 변경 전 레코드를 `inventory/route53-before.json` 에 저장해 두고 되돌릴 때 쓴다
  - 옛 EC2가 SSM에 등록돼 있을 때, 4절 · 9절 · 10절 2~5번 · 되돌리기의 옛 EC2 명령(A-3 `SSM_INLINE`)
  - 10절 되돌리기의 `media` 도메인 되가져오기
- 삭제 · 종료 · IAM 사용자 · 키 · 결제 설정은 절대 하지 않는다. 12절의 옛 계정 정리는 사용자가 한다.
- 옛 EC2가 SSM에 없으면(`aws ssm describe-instance-information --profile old` 에 안 나오면) 사용자에게 알린다. 사용자가 원하면 옛 EC2 역할에 `AmazonSSMManagedInstanceCore` 를 콘솔에서 붙인다(앱에는 영향 없음 · IAM은 Claude 금지). 붙이지 않으면 옛 EC2 명령은 사용자가 SSH로 실행한다.
- 이전이 끝나면 [사용자] 가 `aws logout --profile old` 로 로그아웃한다. 옛 계정 root에 MFA가 켜져 있는지 확인한다.

### A-2. 작업 폴더 설정 [사용자]

계정 · 도구 설치 · `aws login --profile old/new` 는 받은 안내 1~3번 그대로 한다(`old` 는 root로 로그인하므로 `migration-reader` 사용자는 만들지 않는다). 4번의 두 파일은 아래 내용으로 만든다. 받은 안내와 달리 **이 문서를 기준으로 삼는 줄과 비밀 폴더 · 서버 명령 규칙**이 들어 있다.

비밀이 든 파일(운영 `.env` 원본 등)은 `aws-infra` 밖의 **`$HOME\showroomz-secrets`** 에만 둔다. Claude는 이 폴더를 읽지 않는다.

받은 안내 4번의 `.gitignore` 줄은 아래 것으로 바꿔 쓴다.

```powershell
mkdir $HOME\showroomz-secrets
".terraform/", "*.tfstate*", "*.tfvars", "tfplan", "*.env", ".ssm-params.json", "out/" | Set-Content .gitignore -Encoding ascii
```

**`CLAUDE.md`**

```markdown
# Showroomz AWS 이전

- 기준 문서: C:\Users\my\Desktop\back-end\dev\66_AWS_계정이전_RDS_무중단배포_매뉴얼.md
  구성 · 이름 · 값 · 순서는 이 문서를 따른다. 다르게 하려면 먼저 묻는다
- 단계가 끝날 때마다 progress.md 에 한 일 · 만든 리소스 · 남은 일 · 사용자에게 넘긴 일을 적는다. 새 세션은 progress.md 부터 읽는다
- old 프로필: 기존 계정 root. 조회만 한다
  예외: 매뉴얼 A-1 「옛 계정에서 Claude가 바꿔도 되는 것」만, 명령 전체를 보여 주고 내 승인 뒤
  삭제 · 종료 · IAM · 키 · 결제 설정은 하지 않는다
- new 프로필: 새 계정. 리소스 생성 · 변경은 Terraform 으로만 한다
  예외(CLI 허용): 조회, S3 복사, scripts/ssm.sh, CloudFront 도메인 이동(매뉴얼 10절)
- AWS Provider 6.23.0 이상 · Terraform 1.15 이상 · 기본 리전 ap-northeast-2 · CloudFront 용 ACM 만 us-east-1
- 순서: terraform plan -out=tfplan → 변경 요약과 예상 월 비용 설명 → 내 승인 → terraform apply tfplan
- plan 에 destroy · replace 가 하나라도 있으면 멈추고 묻는다
- NAT Gateway, Multi-AZ 등 비용이 큰 리소스는 먼저 물어본다
- DB 는 외부에 공개하지 않는다. 22번 포트를 열지 않는다. 서버 명령은 scripts/ssm.sh 로만 실행한다
- 비밀 값은 코드, Terraform, 로그, 채팅에 출력하지 않는다. set -x 를 쓰지 않는다
- ~/showroomz-secrets 는 읽지 않는다. 비밀을 다루는 일은 스크립트만 만들고 실행은 내가 한다
- 옛 EC2 명령(SSM 이 없을 때) · 옛 계정 밖 DNS · 결제 · 브라우저 확인은 내가 한다. 할 일과 명령을 정확히 적어 주고 기다린다
```

**`.claude\settings.json`**

```json
{
  "permissions": {
    "ask": [
      "Bash(aws *)",
      "Bash(terraform apply *)",
      "Bash(bash scripts/ssm.sh *)",
      "Bash(scripts/ssm.sh *)",
      "Bash(gh *)",
      "PowerShell(aws *)",
      "PowerShell(terraform apply *)",
      "PowerShell(gh *)"
    ],
    "deny": [
      "Bash(terraform destroy *)",
      "Bash(aws * delete-*)",
      "Bash(aws * terminate-*)",
      "Bash(aws iam *--profile old*)",
      "Bash(aws organizations *)",
      "Bash(aws account *)",
      "PowerShell(terraform destroy *)",
      "PowerShell(aws * delete-*)",
      "PowerShell(aws * terminate-*)",
      "PowerShell(aws iam *--profile old*)",
      "PowerShell(aws organizations *)",
      "PowerShell(aws account *)",
      "Read(./.env)",
      "Read(./**/*.env)",
      "Read(./**/*.tfvars)",
      "Read(~/showroomz-secrets/**)"
    ]
  }
}
```

GitHub 변수 등록 · 워크플로 실행을 Claude에게 맡기려면 `winget install GitHub.cli` 후 `gh auth login` 을 해 둔다. 안 하면 그 두 가지는 사용자가 GitHub 화면에서 한다.

**Terraform 규칙**(Claude가 지킨다)

- 루트 모듈은 `aws-infra/` 하나. 상태는 S3(`showroomz-tfstate-<새 계정 ID>` · 버전 관리 · 암호화 · 공개 차단)에 두고 `use_lockfile = true` 로 잠근다. 상태 버킷은 처음에만 로컬 상태로 만들고 옮긴다.
- 5~7절 명령의 이름 · 값을 그대로 쓴다. 다른 값을 쓰려면 먼저 묻는다.
- RDS · 이미지 버킷 · 고정 IP에는 `prevent_destroy`, EC2에는 `lifecycle { ignore_changes = [ami, user_data] }` 를 둔다. 없으면 우분투 이미지가 갱신될 때마다 서버를 새로 만들려 한다.
- 비밀값은 Terraform에 넣지 않는다. Secrets Manager는 **빈 보관함(`aws_secretsmanager_secret`)만** 만들고 값은 스크립트로 넣는다. RDS 관리자 비밀번호는 `manage_master_user_password = true`.
- Terraform 밖에서 바뀐 것(10절의 CloudFront 도메인 이동 등)은 곧바로 코드에 반영하고 plan이 「변경 없음」인지 확인한다.

### A-3. 서버 명령 — `scripts/ssm.sh` [Claude]

이 문서에서 **「서버에서」** 라고 적은 명령은 Claude가 아래 스크립트로 실행한다. 실행할 내용을 파일로 쓰고, `INFRA_BUCKET` 에 올린 뒤 서버가 받아 root로 실행한다. 로컬 셸의 따옴표 문제를 피하려고 이렇게 한다. 첫 사용 전에 Claude가 이 파일을 만든다.

```bash
#!/bin/bash
# 사용법: bash scripts/ssm.sh <서버에서 돌릴 스크립트 파일> [제한 초, 기본 900]
# 서버의 root 로 실행하고, 끝날 때까지 기다려 출력을 보여 준다.
# 옛 EC2: AWS_PROFILE=old IID=<옛 인스턴스 ID> SSM_INLINE=1 bash scripts/ssm.sh <파일>
#   (S3 를 거치지 않고 스크립트를 명령에 담는다 · 4KB 이하 스크립트만)
set -euo pipefail
f=${1:?스크립트 파일}; limit=${2:-900}
cd "$(dirname "$0")/.."
IID=${IID:-$(terraform output -raw instance_id)}
if [ "${SSM_INLINE:-}" = 1 ]; then
  [ "$(wc -c < "$f")" -le 4096 ] || { echo "SSM_INLINE 은 4KB 이하만" >&2; exit 1; }
  b64=$(base64 -w0 < "$f")
  printf '{"executionTimeout":["%s"],"commands":["set -e","export HOME=/root","echo %s | base64 -d > /tmp/op.sh","bash /tmp/op.sh"]}' \
    "$limit" "$b64" > .ssm-params.json
else
  INFRA=${INFRA:-$(terraform output -raw infra_bucket)}
  key="ops/$(date +%Y%m%d-%H%M%S)-$(basename "$f")"
  aws s3 cp "$f" "s3://$INFRA/$key" --only-show-errors
  printf '{"executionTimeout":["%s"],"commands":["set -e","export HOME=/root","/usr/local/bin/aws s3 cp s3://%s/%s /tmp/op.sh --only-show-errors","bash /tmp/op.sh"]}' \
    "$limit" "$INFRA" "$key" > .ssm-params.json
fi
id=$(aws ssm send-command --instance-ids "$IID" --document-name AWS-RunShellScript \
     --parameters file://.ssm-params.json --query Command.CommandId --output text)
rm -f .ssm-params.json
result() { aws ssm get-command-invocation --command-id "$id" --instance-id "$IID" --output text --query "$1"; }
status=Pending
for _ in $(seq 1 $((limit / 5 + 12))); do
  sleep 5; status=$(result Status 2>/dev/null || echo Pending)
  case $status in Pending|InProgress|Delayed) ;; *) break ;; esac
done
result StandardOutputContent; result StandardErrorContent >&2
[ "$status" = Success ] || { echo "실패: $status (명령 ID $id)" >&2; exit 1; }
```

- 출력은 앞 24,000자까지만 돌아온다. 긴 출력은 서버에서 파일로 남기고 `tail` 로 본다.
- 1시간 넘게 걸릴 수 있는 일(큰 DB 넣기)은 제한 초를 늘린다. SSM 명령은 접속이 끊겨도 서버에서 계속 돌므로 `tmux` 가 필요 없다.
- 서버 스크립트에서 비밀값을 출력하지 않는다. DB 접속은 7-3에서 만든 `my`(파일 `/root/db.cnf`)를 쓴다.

### A-4. 단계별 요청

사용자는 아래 문장을 차례로 Claude에게 보낸다. **한 단계가 끝나고 「끝난 기준」을 확인한 뒤 다음으로 간다.** 각 단계에서 Claude는 이 문서의 해당 절을 읽고, 사람이 할 일이 나오면 멈추고 알린다.

| # | 어디서 · 요청 | Claude가 하는 일 | [사용자] 가 하는 일 | 끝난 기준 |
|---|---|---|---|---|
| 1 | `back-end`: 「66 매뉴얼 3절 코드 변경을 넣어줘」 | 3-1~3-4 구현, 3-5 테스트, 브랜치 커밋 | 검토 → `main` 병합 승인 → 운영에서 며칠 지켜보기 · `super` 비밀번호 확인(0절 2) | 운영 로그에 `스케줄러 잠금 획득` |
| 2 | `aws-infra`: 「66 매뉴얼 0절 · 4절대로 옛 계정을 조사해서 inventory.md 로 정리해줘. 변경 금지」 | `deploy.zip` 공개 확인, DNS 관리처 조회, 옛 S3 · CloudFront · 청구 조회, 옛 EC2 SSM 등록 확인 · (등록돼 있으면) 4절 옛 EC2 조사 → `inventory/` | (SSM 없으면) 옛 EC2 조사 명령 실행 · 결과 저장, 운영 `.env` 원본 복사, IP 등록처 · 크레딧 확인(0절 · 4절) | `inventory.md` 에 0절 표 6항목이 다 채워짐 |
| 3 | 「inventory.md 와 매뉴얼을 비교해서 plan.md 를 써줘」 | 만들 리소스 목록 · 월 비용(2-3 기준) · 매뉴얼과 다른 점(옮길 서비스 · `sql_mode` · 시간대 등) · 결정할 것 | 결정할 것에 답하기 | 사용자가 `plan.md` 승인. **앱 시간대가 UTC가 아니면 여기서 멈춘다** |
| 4 | 「Terraform 상태 버킷, VPC, 보안 그룹을 만들어줘」(5-2) | Terraform 작성 · plan | apply 승인 | `terraform plan` 변경 없음 |
| 5 | 「RDS 를 만들어줘」(5-3) | 위와 같음 | apply 승인 | DB `available` |
| 6 | 「S3, CloudFront, ACM 을 만들어줘」(6-1~6-3) | Terraform, 인증서 검증 레코드(옛 계정 Route 53이면 직접 추가), 옛 버킷 정책에 MigrationRead 추가, 첫 `s3 sync` | 옛 계정 변경 승인, (DNS가 다른 업체면) 검증 CNAME 추가 | 새 CloudFront 주소로 이미지가 열리고 `contracts/` 는 403 |
| 7 | 「ECR · 로그 · IAM 역할 · EC2 를 만들고 서버와 DB 계정을 준비해줘」(7-1~7-3) | Terraform, `scripts/ssm.sh`, 서버 준비 · DB 계정 스크립트 실행, GeoIP 업로드 주소 발급 | (옛 EC2가 SSM에 없으면) 옛 EC2에서 GeoIP 올리기(명령은 Claude가 준다) | `my -e "SELECT VERSION(), @@time_zone"` 가 8.4 · UTC |
| 8 | 「비밀값 스크립트를 만들어줘」(7-4) | `scripts/put-app-secret.ps1` 작성 · 가짜 파일로 시험 | `.env` 원본을 비밀 폴더에 두고 스크립트를 **리허설 모드**로 실행, 암호화 키를 AWS 밖에 보관 | `showroomz/prod` 에 값이 있음(Claude는 키 이름만 확인) |
| 9 | `back-end`: 「7-5 · 7-7 배포 파일과 deploy.yml 을 infra/new-account 브랜치에 넣어줘」 / `aws-infra`: 「GitHub OIDC 배포 역할을 만들고 변수를 넣어줘」 | 파일 작성 · 푸시, Terraform, `gh variable set` | 푸시 · apply 승인, `main` 푸시 권한 제한 | 브랜치가 원격에 있음 |
| 10 | 「HTTPS 인증서와 nginx 를 설정해줘」(7-6) | 서버에서 certbot 시작 · TXT 값 안내 · 확인 뒤 nginx 설정 | DNS에 `_acme-challenge.api` TXT 추가, 인증서 메일 주소 알려주기 | `/etc/letsencrypt/live/api.showroomz.co.kr` 있음 |
| 11 | 「알람을 만들어줘」(7-8) | Terraform | SNS 구독 확인 메일 클릭, 외부 감시 서비스 등록 | 알람 `OK` |
| 12 | 「보안 그룹, S3 공개 여부, 암호화, 백업, IAM 을 점검해줘」 | 조회만 하고 보고서 작성 | 고칠 것 승인 | 보고서의 문제 0건 |
| 13 | 「리허설을 하자」(9절) | 새 서버 쪽 전부, 첫 배포 실행, 해시 비교, 로그 · 메모리 확인, 11-1 무중단 확인 | (SSM 없으면) 옛 EC2에서 덤프 · 올리기 · 해시, hosts 파일로 화면 확인 | 9절 ⑤ 목록 통과 · 무중단 실패 0 · 점검 시간 측정 |
| 14 | D-7 · D-1: 「이전 준비를 점검해줘」(8절) | 남은 일 · 시각표 정리, S3 미리 복사 | 네임서버(필요할 때) · TTL 60초 · 점검 공지 · `main` 병합 중지 | |
| 15 | D-day: 「10절 이전 당일을 한 줄씩 진행해줘」 | 10절 표의 [Claude] 행 | 10절 표의 [사용자] 행 · 10번 진행 결정 | 10절 15번까지 |
| 16 | D+14: 「12절 정리를 해줘」 | 저장소 · Terraform 정리 | 옛 계정 삭제 · 해지 | |

받은 안내의 「CodeDeploy와 GitHub Actions를 연결해줘」는 쓰지 않는다. 이 문서는 CodeDeploy 없이 GitHub Actions → SSM으로 배포한다(2-4). `cdn.example.com` 은 `media.showroomz.co.kr` 이다.

### A-5. 사용자가 할 일 체크리스트

**준비**

- [ ] 새 계정 생성 · 루트 MFA · `admin` 사용자(MFA)(받은 안내 1) · 옛 계정 root에 MFA가 켜져 있는지 확인(`old` 는 root로 로그인 · `migration-reader` 는 만들지 않는다)
- [ ] Budgets 월 $80 · 50/80/100% 알림 · 「크레딧 제외」(5-1)
- [ ] Activate 크레딧이 **새 계정에** 붙어 있는지 · 만료일(0절 6)
- [ ] 도구 설치 · 두 프로필 로그인 · A-2의 폴더 설정(선택: `gh auth login`)

**이전 전(옛 쪽 · 외부)**

- [ ] 운영 `super` 계정 비밀번호를 바꿨는지(0절 2)
- [ ] 3절 코드 변경 검토 → `main` 병합 → 며칠 지켜보기
- [ ] 옛 EC2가 SSM에 없다고 Claude가 알리면: 역할에 SSM 권한을 붙일지 결정(A-1). 안 붙이면 4절 조사 명령을 직접 실행 → `aws-infra\inventory\old-ec2.txt` 와 `nginx-old.conf` 로 저장
- [ ] 운영 `.env` 원본을 `$HOME\showroomz-secrets\prod.real.env` 로 복사(0절 3)
- [ ] 우리 서버 IP를 등록해 둔 곳 목록(스마트택배 · 포트원 · Gmail 등)(0절 5)

**인프라를 만드는 동안(Claude가 요청할 때)**

- [ ] `terraform apply` 승인 — destroy 0 · replace 없음 · 대상이 새 계정 ID인지 본다
- [ ] DNS 레코드: 옛 계정 Route 53이면 Claude가 넣는 것을 승인, 다른 업체면 직접 추가 — `media` 인증서 검증 CNAME(6-1), `_acme-challenge.api` TXT(7-6). 옛 계정 Route 53이면 네임서버 이전 여부 결정(6-1)
- [ ] Claude가 하는 옛 계정 변경 승인 — 옛 버킷 정책 `MigrationRead` 추가(6-2) 등 A-1 목록
- [ ] (옛 EC2가 SSM에 없으면) 옛 EC2에서 GeoIP 파일 올리기(7-2 · 명령은 Claude가 준다)
- [ ] `put-app-secret.ps1` 리허설 모드 실행(7-4)
- [ ] `PERSONAL_DATA_KEY` · `TOKEN_SECRET` 을 AWS 밖 두 사람 이상이 열 수 있는 곳에 보관(7-4)
- [ ] 새 고정 IP를 외부 서비스에 등록(7-2)
- [ ] GitHub `main` 푸시 권한 제한(7-7) · `gh` 가 없으면 Variables 직접 추가
- [ ] 알람 메일 구독 확인 · 외부 감시 등록(7-8)

**리허설(9절)**

- [ ] (SSM 없으면) 옛 EC2: 덤프 → Claude가 준 주소로 올리기 → 해시 값 알려주기
- [ ] hosts 파일에 새 IP를 넣고 9절 ⑤ 목록을 화면에서 확인 → **hosts 원복**

**D-7 ~ D-1**

- [ ] (필요할 때) 네임서버 변경 · `api` · `media` TTL 60초 · 점검 공지 · `main` 병합 중지

**D-day(10절 표의 [사용자] 행)**

- [ ] 옛 앱 정지 · 옛 DB 읽기 전용 · 덤프 · 올리기 · 해시(2~5번) — SSM이 있으면 Claude가 하고 사용자는 각 단계를 승인
- [ ] `put-app-secret.ps1` 실제 모드 실행(7번)
- [ ] 계속할지 결정(10번)
- [ ] CloudFront 소유 확인 TXT · `media` 레코드 변경(9번) · `api` A 레코드 변경(11번)
- [ ] 실제 소액 결제 → 취소(13번)
- [ ] `put-app-secret.ps1` 실제 모드 + 스케줄러 켜기(14번)
- [ ] 다음 날 아침 점검 시간대 주문 확인

**D+14 ~ 30(12절)**

- [ ] 마지막 덤프 보관 · 옛 계정 리소스 삭제 · 청구 0 확인 · 계정 해지
- [ ] `$HOME\showroomz-secrets` 의 파일 삭제

## 0. 시작 전에 확인할 것

코드를 보다가 이전과 별개로 급한 것 두 가지를 찾았다. **먼저 확인한다.**

1. **[Claude] `deploy.zip` 이 공개돼 있는지.** 지금 배포는 운영 `.env` 가 든 `deploy.zip` 을 `secrets.AWS_S3_BUCKET` 버킷 최상위에 올린다. 이 버킷이 이미지 버킷과 같고 CloudFront가 버킷 전체를 내보내면 누구나 받을 수 있다.
   ```bash
   curl -sI https://media.showroomz.co.kr/deploy.zip | head -1
   ```
   `403` · `404` 면 괜찮다. **`200` 이면 유출로 본다** — Claude는 다음 단계로 가지 않고 사용자에게 알린다. 사용자가 파일을 지우고 `.env` 의 키를 전부 새로 발급한다. 단, `PERSONAL_DATA_KEY` 는 그냥 바꾸면 기존 암호화 데이터를 못 읽으므로 재암호화를 따로 계획한다.
2. **[사용자] `super` / `super` 관리자 계정.** `SuperAdminInitializer` 는 서버가 뜰 때 이메일 `super` 가 없으면 비밀번호 `super` 인 ADMIN을 만든다. 운영에서 비밀번호를 바꿨는지 확인한다. 계정을 지우면 다음 기동 때 다시 생기므로 코드도 고쳐야 한다(3-4).

이전 계획에 필요한 정보도 미리 모은다. 저장소만으로는 알 수 없는 것들이다.

| # | 확인할 것 | 담당 · 어디서 | 왜 |
|---|---|---|---|
| 1 | `showroomz.co.kr` DNS를 어디서 관리하나(Route 53 · 가비아 등) | [Claude] `nslookup -type=NS showroomz.co.kr`, `old` 프로필로 Route 53 조회 | 옛 계정 Route 53이면 호스팅 영역도 옮겨야 한다(6-1) |
| 2 | `api.showroomz.co.kr` 의 HTTPS를 누가 처리하나(nginx · ALB · Cloudflare) | [Claude] 옛 계정 로드밸런서 · DNS 조회 + 4절 옛 EC2 결과(`ss -ltnp`) | 이전 당일 DNS를 바꾸는 방법과 되돌리기가 달라진다 |
| 3 | 운영 `.env` 원본 | [사용자] 옛 EC2 `/home/ubuntu/app-deploy/.env` → `$HOME\showroomz-secrets\prod.real.env` | GitHub Secret `APPLICATION_ENV` 는 다시 볼 수 없다. Claude는 이 파일을 읽지 않는다 |
| 4 | DB 크기 · S3 크기 | [사용자] DB(4절 옛 EC2) · [Claude] S3(4절) | 점검 시간 |
| 5 | 우리 서버 IP를 등록해 둔 곳(스마트택배 · 포트원 · Gmail 등) | [사용자] 각 콘솔 | 새 고정 IP로 바꿔야 한다. 이니시스는 등록이 필요 없어 보인다(`dev/완료/60_…` Q10) |
| 6 | Activate 크레딧이 붙은 계정 · 만료일 | [사용자] 결제 콘솔 → Credits | 새 계정에 붙어 있어야 의미가 있다 |

Claude는 결과를 `aws-infra/inventory.md` 에 모은다. 사용자에게 받을 것이 남았으면 그 목록을 맨 위에 둔다.

## 1. 지금과 바뀐 뒤

```mermaid
flowchart LR
    U[앱 · 웹 · 포트원 웹훅] --> IP[고정 IP]
    subgraph EC2[EC2 t4g.medium]
        IP --> N[nginx<br/>HTTPS]
        N --> B[blue 앱<br/>:8081]
        N -.배포할 때 전환.-> G[green 앱<br/>:8082]
    end
    B & G --> RDS[(RDS MySQL 8.4<br/>db.t4g.micro)]
    B & G --> S3[(S3)]
    CF[CloudFront<br/>media.showroomz.co.kr] --> S3
```

평소에는 blue와 green 중 하나만 떠 있다. 배포하는 1~2분 동안만 둘이 겹친다.

| 항목 | 지금 | 바뀐 뒤 |
|---|---|---|
| 앱 | EC2 1대 · docker compose | EC2 1대(4GB) · docker compose blue/green |
| DB | 같은 EC2의 MySQL 8.0 컨테이너 | RDS MySQL 8.4 · 자동 백업 7일 |
| 배포 | CodeDeploy가 컨테이너를 내렸다 다시 올림(**끊김**) | 새 앱을 확인한 뒤 nginx 전환 |
| 새 버전이 안 뜨면 | 수동 복구 | 옛 버전이 계속 서비스 |
| 비밀값 | GitHub Secret → `deploy.zip` → EC2 `.env` | Secrets Manager → 배포할 때 서버가 받음 |
| 로그 | EC2 `/home/ubuntu/logs/app.log`(재시작하면 덮어씀) | CloudWatch Logs |
| 서버 접속 | SSH | SSM(열린 22번 포트 없음) |

## 2. 이렇게 정한 이유

### 2-1. MySQL 8.0이 아니라 8.4

RDS의 MySQL 8.0은 2026-07-31에 표준 지원이 끝났다. 지금 8.0으로 만들면 연장 지원 요금이 vCPU당 시간당 $0.12 붙는다. 2 vCPU 한 대에 월 $175쯤으로, 전체 비용의 세 배다. 8.4로 간다.

로컬에서 확인했다(12-24). 마이그레이션 247개(V254까지)가 8.4.8에 처음부터 그대로 적용됐고, 8.0.44에서 뜬 덤프를 8.4.8에 넣은 뒤에도 앱의 Flyway · Hibernate `validate` 검사가 통과했다.

### 2-2. 앱 두 개가 겹칠 때 생기는 문제

지금 코드는 「앱은 하나」를 전제로 짜여 있다. 배포 중 겹치는 1~2분 동안 아래가 깨질 수 있어서 3절에서 고친다.

| 코드 | 앱이 둘이면 | 대응 |
|---|---|---|
| `NotificationMaintenanceService#sendDue` | 대기 푸시를 잠금 없이 읽고 보낸다 → **푸시 2번** | 한쪽만 스케줄러를 돌린다(3-1) |
| `MarketingConsentReconfirmService#notice` | 같은 사람에게 동의 재확인 통지 2번 | 위와 같음 |
| `SettlementPayoutGroupService#submit` | 수취자별 전송 순서를 **JVM 잠금**으로 지킨다. 새 앱의 어드민 지급 보류와 옛 앱의 지급 배치가 겹치면 PG 금액과 우리 기록이 어긋날 수 있다 | DB 잠금(3-2) |
| `CategoryHierarchyService` | 카테고리 캐시를 뜰 때 읽는다. 새 앱이 뜬 뒤 옛 앱에서 만든 카테고리는 새 앱이 모른다 | **배포 중에는 어드민에서 카테고리를 바꾸지 않는다** |

### 2-3. 비용(서울 리전 · 온디맨드 · 월 730시간)

| 항목 | 단가 | 월 |
|---|---|---|
| EC2 t4g.medium(2 vCPU · 4GB) | $0.0416/시 | $30.4 |
| EC2 디스크 gp3 30GB | $0.0912/GB | $2.7 |
| 고정 IP 1개 | $0.005/시 | $3.7 |
| RDS db.t4g.micro(1GB) Single-AZ | $0.025/시 | $18.3 |
| RDS 디스크 gp3 20GB | $0.131/GB | $2.6 |
| Secrets Manager · ECR · S3 · CloudFront · 로그 | 어림 | $3 |
| **합계** | | **약 $61** |

$1,000 ÷ $61 ≈ 16개월이다. 크레딧 만료일이 먼저 올 수 있으니 결제 콘솔에서 확인한다. 트래픽이 늘면 데이터 전송 요금이 더해진다.

앱 메모리는 지금과 같은 1.28GB 상한을 쓴다. 배포 중 두 개가 겹쳐도 2.56GB라 4GB 안에 들어간다.

### 2-4. CodeDeploy를 쓰지 않는 이유

CodeDeploy의 블루/그린은 서버를 두 벌 띄우고 로드밸런서로 전환하는 방식이라 EC2 한 대에서는 쓸 수 없다. 전환을 서버 안의 `deploy.sh` 가 하면 CodeDeploy에는 「스크립트 실행」만 남는데, 이것은 SSM으로 된다. SSM은 서버 접속에도 쓰고, 운영 `.env` 가 든 `deploy.zip` 을 S3에 올릴 일도 없어진다.

CodeDeploy의 배포 이력 화면이 필요하면 `appspec.yml` 의 `ApplicationStart` 에서 같은 `deploy.sh` 를 부르면 된다. 그때는 앱을 먼저 내리는 `ApplicationStop` 을 반드시 지운다. 비용은 같다(EC2 배포는 무료).

## 3. 코드 변경 — 이전 전에 먼저 배포

이 절은 옛 서버에서도 그대로 동작한다. **이전 전에 `main` 에 배포해 며칠 돌려 본다.** 앱이 하나일 때는 항상 잠금을 쥐므로 동작이 바뀌지 않는다.

### 3-1. 스케줄러는 한쪽만

DB 잠금(`GET_LOCK`)을 쥔 앱만 `@Scheduled` 를 돌린다. 옛 앱이 내려가면 잠금이 풀리고 새 앱이 다음 회차부터 이어받는다. `@Scheduled` 메서드 47개는 고치지 않는다.

```java
// global/scheduler/SchedulerLeadership.java
/**
 * 스케줄러를 돌릴 앱 하나를 정한다. 무중단 배포 동안 앱 두 개가 겹쳐도 DB 잠금을 쥔 쪽만 배치를 돌린다.
 * 잠금은 커넥션에 묶여 있어 앱이 내려가거나 죽으면 DB 가 풀고, 남은 앱이 다음 회차에 이어받는다.
 */
@Slf4j
@Component
public class SchedulerLeadership {

    private static final String LOCK = "showroomz:scheduler";

    private final DataSource dataSource;
    private final boolean enabled;
    private final boolean lockEnabled;
    private Connection connection;

    public SchedulerLeadership(DataSource dataSource,
                               @Value("${app.scheduling.enabled:true}") boolean enabled,
                               @Value("${app.scheduling.leader-lock-enabled:true}") boolean lockEnabled) {
        this.dataSource = dataSource;
        this.enabled = enabled;
        this.lockEnabled = lockEnabled;
    }

    public synchronized boolean isLeader() {
        if (!enabled || !lockEnabled) {
            return enabled;
        }
        try {
            if (connection != null) {
                if (query(connection, "SELECT IS_USED_LOCK('" + LOCK + "') = CONNECTION_ID()")) {
                    return true;
                }
                release();
            }
            return acquire();
        } catch (SQLException e) {
            log.warn("스케줄러 잠금 확인 실패 — 이번 회차는 건너뜁니다: {}", e.getMessage());
            release();
            return false;
        }
    }

    private boolean acquire() throws SQLException {
        Connection candidate = dataSource.getConnection();
        try {
            if (query(candidate, "SELECT GET_LOCK('" + LOCK + "', 0)")) {
                connection = candidate;
                keepShortIdle(candidate);
                log.info("스케줄러 잠금 획득 — 이 앱이 배치를 돌립니다");
                return true;
            }
            return false;
        } finally {
            if (connection != candidate) {
                candidate.close();
            }
        }
    }

    /** 서버가 갑자기 죽으면 DB 는 끊긴 연결을 기본 8시간 살려 둔다 — 그동안 새 서버가 잠금을 못 잡으므로 15분으로 줄인다. */
    private static void keepShortIdle(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET SESSION wait_timeout = 900");
        }
    }

    @PreDestroy
    synchronized void release() {
        if (connection == null) {
            return;
        }
        try (Connection held = connection) {
            query(held, "SELECT RELEASE_LOCK('" + LOCK + "')");
            log.info("스케줄러 잠금 반납");
        } catch (SQLException e) {
            log.warn("스케줄러 잠금 반납 실패 — 커넥션이 끊기면 DB 가 풉니다: {}", e.getMessage());
        } finally {
            connection = null;
        }
    }

    private static boolean query(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rs = statement.executeQuery(sql)) {
            return rs.next() && rs.getInt(1) == 1;
        }
    }
}
```

```java
// global/scheduler/LeaderTaskSchedulerConfig.java
/**
 * {@code @Scheduled} 전부에 {@link SchedulerLeadership} 확인을 끼운다.
 * {@code setTaskDecorator} 는 쓰지 않는다 — cron 의 다음 예약까지 감싸서, 한 번 건너뛰면 그 배치가 다시 돌지 않는다.
 */
@Configuration
public class LeaderTaskSchedulerConfig {

    @Bean
    public ThreadPoolTaskScheduler taskScheduler(ThreadPoolTaskSchedulerBuilder builder, SchedulerLeadership leadership) {
        return builder.configure(new LeaderTaskScheduler(leadership));
    }

    static class LeaderTaskScheduler extends ThreadPoolTaskScheduler {

        private final transient SchedulerLeadership leadership;

        LeaderTaskScheduler(SchedulerLeadership leadership) {
            this.leadership = leadership;
        }

        private Runnable gated(Runnable task) {
            return () -> {
                if (leadership.isLeader()) {
                    task.run();
                }
            };
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable task, Trigger trigger) {
            return super.schedule(gated(task), trigger);
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
            return super.schedule(gated(task), startTime);
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Instant startTime, Duration period) {
            return super.scheduleAtFixedRate(gated(task), startTime, period);
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Duration period) {
            return super.scheduleAtFixedRate(gated(task), period);
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Instant startTime, Duration delay) {
            return super.scheduleWithFixedDelay(gated(task), startTime, delay);
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Duration delay) {
            return super.scheduleWithFixedDelay(gated(task), delay);
        }
    }
}
```

`APP_SCHEDULING_ENABLED=false` 로 띄우면 배치가 하나도 돌지 않는다. 리허설과 이전 당일에 쓴다.

### 3-2. 지급 전송 잠금을 DB로

MySQL의 `GET_LOCK` 을 쓴다. 마이그레이션이 필요 없고, 서버가 죽으면 DB가 알아서 푼다.

```java
// domain/settlement/service/PayoutPayeeDbLock.java
@Component
public class PayoutPayeeDbLock {

    private final DataSource dataSource;
    private final boolean enabled;

    public PayoutPayeeDbLock(DataSource dataSource,
                             @Value("${settlement.payout.db-lock-enabled:true}") boolean enabled) {
        this.dataSource = dataSource;
        this.enabled = enabled;
    }

    public <T> T call(SettlementPayee payee, Long payeeRefId, long waitSeconds, Supplier<T> body, Supplier<T> onBusy) {
        if (!enabled) {
            return body.get();
        }
        String name = "payout:" + payee.name() + ":" + payeeRefId;
        try (Connection connection = dataSource.getConnection()) {
            if (!query(connection, "SELECT GET_LOCK(?, " + waitSeconds + ")", name)) {
                return onBusy.get();
            }
            try {
                return body.get();
            } finally {
                query(connection, "SELECT RELEASE_LOCK(?)", name);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("지급 수취자 잠금 실패 - " + name, e);
        }
    }

    private boolean query(Connection connection, String sql, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getInt(1) == 1;
            }
        }
    }
}
```

`SettlementPayoutGroupService#submit` 에서 JVM 잠금은 두고 안쪽 호출만 바꾼다(생성자에 `PayoutPayeeDbLock payeeDbLock` 추가).

```java
return payeeDbLock.call(head.getPayee(), head.getPayeeRefId(), PAYEE_LOCK_WAIT_SECONDS,
        () -> submitLocked(groupId, now), () -> SubmitOutcome.UNKNOWN);
```

### 3-3. 종료할 때 하던 일을 끝내기 · 설정 정리

`application.yml`:

```yaml
spring:
  lifecycle:
    timeout-per-shutdown-phase: 30s
  task:
    execution:
      mode: force                       # 아래 설명
      shutdown:
        await-termination: true
        await-termination-period: 20s
    scheduling:
      shutdown:
        await-termination: true
        await-termination-period: 60s
app:
  scheduling:
    enabled: ${APP_SCHEDULING_ENABLED:true}
```

- `mode: force` 가 필요한 이유: 이 프로젝트는 알림 · PDF용 `Executor` 빈을 직접 만들어 둬서 Spring Boot가 기본 풀을 만들지 않는다. 그래서 지금 `MailService` 의 `@Async` 는 관리되지 않는 스레드에서 돌고, **배포 중이던 메일은 사라질 수 있다.**
- 기본 풀은 동시에 8개까지 보내고 나머지는 줄을 세운다. 지금은 제한이 없다. 메일을 대량으로 보내는 기능이 있으면 `spring.task.execution.pool.core-size` 를 늘린다.
- `aws.s3.access-key` · `secret-key` 두 줄을 지운다. 코드가 쓰지 않는 값이고, 새 서버는 키 대신 IAM 역할을 쓴다.

### 3-4. 기본 관리자 계정

`SuperAdminInitializer` 의 고정 비밀번호를 없앤다. 운영에 ADMIN 계정이 이미 있으면 클래스를 지우는 것이 가장 낫다. 로컬에서 필요하면 `@Profile("local")` 을 붙인다.

### 3-5. 테스트

`@IntegrationTest` 의 `properties` 에 두 줄을 넣는다. H2에는 `GET_LOCK` 이 없다.

```java
"app.scheduling.leader-lock-enabled=false",
"settlement.payout.db-lock-enabled=false",
```

```
./gradlew test --tests '*SettlementPayoutSafetyIntegrationTest' --tests '*SettlementInicisSeamScenarioIntegrationTest' --tests '*PayoutGroupPlannerTest' --tests '*AdminBrandSanctionIntegrationTest'
```

복사본에 적용해 확인했다(12-30 · 3-4 제외). 위 테스트 55건이 통과했고, MySQL 8.4에서 앱이 떠서 스케줄러 잠금을 잡았다. 앱 전체와 별도로 스케줄러 잠금만 떼어, 한쪽만 잡는 것 · 놓으면 다른 쪽이 이어받는 것 · 건너뛴 뒤에도 cron이 살아 있는 것 · DB가 연결을 끊어도 다시 잡는 것도 확인했다.

12-31 저장소에 넣었다(`feat/add` 의 커밋 0b6574ee 에 1226 작업과 함께 들어감 · 푸시 전). 위 테스트 55건이 다시 통과했다. 3-4는 클래스를 지우지 않고 `@Profile("local")` 로 했다 — 운영 DB에 이미 있는 `super` 계정은 그대로 남으므로 0절 2의 확인은 여전히 필요하다.

## 4. 옛 계정 조사

**옛 EC2에서 실행한다** — SSM에 등록돼 있으면 [Claude] 가 `SSM_INLINE` 으로(root로 돌므로 `crontab -l` 은 `crontab -u ubuntu -l` 도 함께), 없으면 [사용자] 가 SSH로. 읽기만 하고 비밀값은 출력하지 않는 명령이다. 사용자가 실행했다면 전체 출력을 `aws-infra\inventory\old-ec2.txt` 에, `~/nginx-old.conf` 를 `aws-infra\inventory\nginx-old.conf` 에 저장하면 Claude가 읽고 판단한다.

```bash
cd /home/ubuntu/app-deploy
# DB 크기 · 설정
docker exec showroomz-db sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "
SELECT ROUND(SUM(data_length+index_length)/1024/1024) AS mb FROM information_schema.tables WHERE table_schema=\"showroomz\";
SELECT @@version, @@sql_mode, @@time_zone, @@system_time_zone, @@lower_case_table_names, @@collation_server;
SELECT MAX(CAST(version AS UNSIGNED)) AS flyway FROM showroomz.flyway_schema_history WHERE success=1;"' 2>/dev/null
# 앱 시간대 — UTC 가 나와야 한다
docker exec showroomz-backend date
# .env 에 있는 키 이름만(값은 출력하지 않는다)
grep -v '^#' .env | cut -d= -f1 | sort
# DB 접속 옵션 — serverTimezone 값을 적어 둔다
grep '^DB_URL' .env | grep -o 'serverTimezone=[^&]*'
ls -la /home/ubuntu/geoip
# 앱 · DB 말고 이 서버에서 도는 것
docker ps -a --format '{{.Names}} | {{.Image}} | {{.Status}}'
sudo ss -ltnp
crontab -l; sudo crontab -l; ls /etc/cron.d; systemctl list-timers --no-pager
sudo nginx -T > ~/nginx-old.conf 2>/dev/null; grep -E 'server_name|client_max_body_size|return|proxy_pass|gzip' ~/nginx-old.conf
```

적어 둘 것과 판단(**[Claude]** 가 결과를 보고 `inventory.md` 에 적는다):

- **앱 시간대가 UTC가 아니면 멈춘다.** 저장 시각의 기준이라 바꾸면 기한이 전부 어긋난다. Dockerfile의 바탕 이미지(Playwright)가 로스앤젤레스 시간대로 빌드돼 있어 확인이 필요하다. UTC가 아니면 7-5의 `-Duser.timezone` 을 나온 값에 맞춘다.
- `PERSONAL_DATA_KEY` 가 `.env` 에 없으면 암호화 키를 `TOKEN_SECRET` 에서 만들어 쓰고 있다는 뜻이다. 그러면 **`TOKEN_SECRET` 도 절대 바꾸면 안 된다.**

- **앱과 DB 말고 다른 컨테이너 · 크론 · 도메인(`server_name`)이 나오면** 새 서버로 옮길지 버릴지 하나씩 정한다. 이 매뉴얼은 앱과 DB만 옮긴다.
- 옛 nginx 설정이 있으면 7-5의 `nginx-showroomz.conf` 와 비교해 빠진 설정(업로드 크기 · 리디렉션 · 압축)을 넣는다. 옛 서버에 nginx가 없으면 파일이 비어 있다.
- 지난 석 달 동안 요금이 나온 서비스와 리전을 전부 적는다. EC2 · S3 · CloudFront · ECR · CodeDeploy 말고 다른 것이 있으면 그것도 옮길 대상이다. [Claude] 가 `aws ce get-cost-and-usage --profile old --granularity MONTHLY --metrics UnblendedCost --group-by Type=DIMENSION,Key=SERVICE Type=DIMENSION,Key=REGION ...` 로 조회한다(호출당 $0.01). 권한이 없으면 [사용자] 가 옛 계정 결제 콘솔 → **청구서**에서 적어 준다.
- [Claude] 같은 방법으로 리전마다 EC2 · RDS · 로드밸런서 · Lambda · Route 53 · SES · CloudWatch 알람이 있는지도 `old` 프로필로 조회한다.

**[Claude]** S3 · CloudFront 설정은 `old` 프로필로 조회해 `aws-infra/inventory/` 에 저장한다.

```bash
export AWS_PROFILE=old  # 이 블록에서만. 끝나면 new 로 돌린다
OLD_BUCKET=<옛 버킷>    # 옛 계정 버킷 목록에서 이미지 버킷을 찾는다
aws s3 ls s3://$OLD_BUCKET --recursive --summarize | tail -2
aws s3api get-bucket-cors --bucket $OLD_BUCKET > cors.json; cat cors.json
aws s3api get-bucket-policy --bucket $OLD_BUCKET --query Policy --output text
aws s3api get-bucket-lifecycle-configuration --bucket $OLD_BUCKET
aws cloudfront list-distributions --query 'DistributionList.Items[].[Id,DomainName,Aliases.Items[0]]' --output table
aws cloudfront get-distribution-config --id <배포 ID> > cf-old.json
```

## 5. 새 계정 기본 설정

> **5~7절을 읽는 법.** 아래 `aws` 명령은 Terraform으로 옮길 **사양**이다. [Claude] 는 명령을 그대로 실행하지 않고, 같은 이름 · 값 · 옵션으로 Terraform 리소스를 쓴 뒤 plan → 사용자 승인 → apply 한다(A-2). 명령에 나오는 `$ACCOUNT_ID` · `$VPC` · `$APP_SG` · `$IID` 같은 값은 Terraform 참조와 `output` 으로 대신한다. 명령에 쓰인 `~/sz.env` · CloudShell은 쓰지 않는다. 「서버에서」 명령은 A-3의 `scripts/ssm.sh` 로 실행한다.

### 5-1. 계정 [사용자]

1. 루트 계정에 MFA를 켜고, 이후에는 관리자 사용자로만 작업한다.
2. 결제 콘솔에서 Activate 크레딧이 **이 계정에** 보이는지 확인한다.
3. Budgets에서 월 $80 예산을 만들고 50% · 80% · 100% 메일 알림을 건다. 크레딧 차감 전 금액으로 보도록 「크레딧 제외」를 고른다.
4. 리전은 전부 **서울(ap-northeast-2)** 이다. CloudFront 인증서만 버지니아(us-east-1)다.

아래 이름 규칙을 Terraform `locals` 로 둔다. 뒤의 명령에 나오는 같은 이름의 변수는 이 값이다. Terraform `output` 으로 `account_id` · `media_bucket` · `infra_bucket` · `instance_id` · `eip` · `rds_endpoint` · `rds_master_secret_arn` · `cloudfront_id` · `cloudfront_domain` 을 내보낸다(A-3 · 7-3이 쓴다).

```bash
AWS_REGION=ap-northeast-2
ACCOUNT_ID=<새 계정 ID>
MEDIA_BUCKET=showroomz-media-$ACCOUNT_ID
INFRA_BUCKET=showroomz-infra-$ACCOUNT_ID
```

### 5-2. 네트워크 [Claude · Terraform]

아래 값으로 VPC를 만든다(콘솔 「VPC 등」 마법사가 만드는 것과 같은 구성).

| 항목 | 값 |
|---|---|
| 이름 · CIDR | `showroomz` · `10.0.0.0/16` |
| 가용 영역 | 2개(2a · 2c). RDS가 2개를 요구한다 |
| 퍼블릭 / 프라이빗 서브넷 | 2개 / 2개 |
| NAT 게이트웨이 | **없음**(월 $43 절약) |
| VPC 엔드포인트 | 없음 |

EC2는 퍼블릭, RDS는 프라이빗 서브넷에 둔다. 보안 그룹 2개를 만든다. `<내 IP>` 는 Claude가 `curl -s https://checkip.amazonaws.com` 으로 확인해 변수로 둔다(사용자 IP가 바뀌면 이 변수만 고친다).

```bash
cat >> ~/sz.env <<'E'
export VPC=vpc-xxxx
export PUB1=subnet-xxxx
export PRI1=subnet-xxxx PRI2=subnet-xxxx
E
. ~/sz.env
sg(){ aws ec2 create-security-group --group-name $1 --description "$2" --vpc-id $VPC --query GroupId --output text; }
APP_SG=$(sg showroomz-app "EC2"); DB_SG=$(sg showroomz-db "RDS")
echo "export APP_SG=$APP_SG DB_SG=$DB_SG" >> ~/sz.env

aws ec2 authorize-security-group-ingress --group-id $DB_SG --protocol tcp --port 3306 --source-group $APP_SG
# 공개 전까지는 내 PC 에서만 접속한다. 22번 포트는 열지 않는다
aws ec2 authorize-security-group-ingress --group-id $APP_SG --protocol tcp --port 443 --cidr <내 IP>/32
```

### 5-3. RDS [Claude · Terraform]

`aws_db_instance` 에 `manage_master_user_password = true`(비밀번호가 Terraform 상태에 남지 않는다) · `deletion_protection = true` · `prevent_destroy` · `apply_immediately = false` 를 둔다. 엔진 버전은 아래 조회로 나온 최신 8.4를 **고정 값**으로 적는다.

```bash
aws rds create-db-subnet-group --db-subnet-group-name showroomz \
  --db-subnet-group-description showroomz --subnet-ids $PRI1 $PRI2

aws rds create-db-parameter-group --db-parameter-group-name showroomz-mysql84 \
  --db-parameter-group-family mysql8.4 --description showroomz
aws rds modify-db-parameter-group --db-parameter-group-name showroomz-mysql84 --parameters \
  "ParameterName=character_set_server,ParameterValue=utf8mb4,ApplyMethod=pending-reboot" \
  "ParameterName=collation_server,ParameterValue=utf8mb4_unicode_ci,ApplyMethod=pending-reboot" \
  "ParameterName=time_zone,ParameterValue=UTC,ApplyMethod=pending-reboot" \
  "ParameterName=slow_query_log,ParameterValue=1,ApplyMethod=pending-reboot" \
  "ParameterName=long_query_time,ParameterValue=1,ApplyMethod=pending-reboot"

# 쓸 수 있는 8.4 최신 버전 확인
aws rds describe-db-engine-versions --engine mysql --query 'DBEngineVersions[?starts_with(EngineVersion,`8.4`)].EngineVersion' --output text

aws rds create-db-instance --db-instance-identifier showroomz-prod \
  --engine mysql --engine-version <위에서 나온 최신> --db-instance-class db.t4g.micro --no-multi-az \
  --storage-type gp3 --allocated-storage 20 --max-allocated-storage 100 --storage-encrypted \
  --master-username admin --manage-master-user-password \
  --db-subnet-group-name showroomz --vpc-security-group-ids $DB_SG --no-publicly-accessible \
  --db-parameter-group-name showroomz-mysql84 \
  --backup-retention-period 7 --preferred-backup-window 18:00-18:30 \
  --preferred-maintenance-window sun:18:30-sun:19:00 --no-auto-minor-version-upgrade \
  --enable-cloudwatch-logs-exports error slowquery --deletion-protection
aws rds wait db-instance-available --db-instance-identifier showroomz-prod
```

- 백업 시각은 KST 03:00, 점검은 월요일 KST 03:30이다. 04시부터 도는 정리 배치와 겹치지 않는다.
- DB가 한 대라 **버전 업그레이드나 사양 변경 때는 몇 분 끊긴다.** 원하는 때에 하려고 자동 마이너 업그레이드를 껐다. 분기에 한 번 새벽에 직접 올린다.
- **시간대는 UTC를 유지한다.** `Asia/Seoul` 로 바꾸면 DB가 채우는 시각이 9시간 어긋난다.
- 4절에서 적은 `sql_mode` 가 새 DB와 다르면 파라미터 그룹에 옛 값을 넣는다. 다르면 지금 되던 쿼리가 실패할 수 있다.
- 느려지면 `db.t4g.small`(월 +$19)로 올린다.

## 6. 도메인 · 파일

### 6-1. DNS와 인증서

**DNS 레코드** — DNS가 옛 계정 Route 53이면 [Claude] 가 `old` 프로필로 넣고 바꾼다(A-1 · 바꾸기 전 레코드 저장 · 매번 승인). 다른 업체면 [사용자] 가 넣는다 — Claude는 넣을 레코드(이름 · 종류 · 값)를 정확히 적어 준다. 어느 쪽이든 넣은 뒤 Claude가 `nslookup` 으로 확인한다. 이 문서에서 「[사용자] 가 DNS에 넣는다」는 다른 업체일 때의 말이다.

- DNS가 **옛 계정 Route 53**에 있으면 새 계정에 같은 이름의 호스팅 영역을 만들고 레코드를 전부 복사한 뒤, 등록업체에서 네임서버를 바꾼다. 네임서버 변경은 퍼지는 데 최대 이틀이 걸리므로 **이전 1주 전**에 끝낸다. 그동안 두 영역의 내용은 같아야 한다.
- 다른 곳에 있으면 옮길 필요가 없다.
- 이전 하루 전까지 `api` · `media` 레코드의 TTL을 60초로 낮춘다.

[Claude] 이미지 도메인(CloudFront)의 인증서를 Terraform(`provider = aws.us_east_1`)으로 발급하고 검증 CNAME을 output으로 보여 준다. [사용자] 가 그 CNAME을 DNS에 추가한다. 갱신에도 쓰이니 지우지 않는다. `aws_acm_certificate_validation` 은 CNAME이 들어간 뒤의 apply에서 만든다(먼저 만들면 apply가 검증을 기다리다 멈춘다). API 인증서는 서버에서 받는다(7-6).

```bash
aws acm request-certificate --domain-name media.showroomz.co.kr --validation-method DNS --region us-east-1
```

### 6-2. S3 [Claude · Terraform] · 옛 버킷 정책 [사용자]

두 버킷 모두 공개 차단 4개를 켜고, 기본 암호화(SSE-S3) · 소유권 `BucketOwnerEnforced` 로 만든다. 버킷 이름은 전 세계에서 하나뿐이라 같은 이름을 쓸 수 없다. 저장된 이미지 주소는 `https://media.showroomz.co.kr/...` 이므로 도메인만 유지하면 그대로 열린다(예외는 6-4에서 찾는다).

```bash
. ~/sz.env
for b in $MEDIA_BUCKET $INFRA_BUCKET; do
  aws s3api create-bucket --bucket $b --create-bucket-configuration LocationConstraint=$AWS_REGION
done
# cors.json 은 4절에서 저장한 파일 — 브라우저가 S3 에 직접 올리므로 꼭 필요하다
aws s3api put-bucket-cors --bucket $MEDIA_BUCKET --cors-configuration file://cors.json
```

`INFRA_BUCKET` 은 GeoIP 파일 · 배포 스크립트 · 서버 명령(`ops/`) · 이전용 덤프만 둔다. 외부에 공개하지 않는다. `ops/` 와 `migration/` 은 7일 뒤 지우는 수명 주기 규칙을 건다.

이미지 · 계약서 버킷은 버전 관리를 켠다. 파일을 잘못 지우거나 덮어써도 30일 안에는 되살릴 수 있다.

```bash
aws s3api put-bucket-versioning --bucket $MEDIA_BUCKET --versioning-configuration Status=Enabled
aws s3api put-bucket-lifecycle-configuration --bucket $MEDIA_BUCKET --lifecycle-configuration '{"Rules":[
 {"ID":"old-versions-30d","Status":"Enabled","Filter":{},
  "NoncurrentVersionExpiration":{"NoncurrentDays":30},
  "Expiration":{"ExpiredObjectDeleteMarker":true}}]}'
```

- 4절에서 옛 버킷의 수명 주기 규칙이 나왔으면 `Rules` 에 함께 넣는다. 이 명령은 규칙 전체를 바꿔 쓴다.
- 앱이 지운 파일도 30일 동안은 남는다. 더 빨리 완전히 지워야 하는 개인정보가 있으면 일수를 줄인다.

**[Claude · 옛 계정 변경 · 승인 뒤]** 옛 버킷 정책에 새 계정의 읽기를 허용한다. 먼저 지금 정책을 `inventory/old-bucket-policy.json` 에 저장하고, 기존 정책이 있으면 `Statement` 배열에 아래 하나만 추가해 `aws s3api put-bucket-policy --profile old` 로 넣는다. 넣기 전에 완성본 전체를 사용자에게 보여 준다. 12절 정리 때 이 Statement를 뺀다.

```json
{
  "Sid": "MigrationRead",
  "Effect": "Allow",
  "Principal": { "AWS": "arn:aws:iam::<새 계정 ID>:root" },
  "Action": ["s3:ListBucket", "s3:GetObject", "s3:GetObjectTagging"],
  "Resource": ["arn:aws:s3:::<옛 버킷>", "arn:aws:s3:::<옛 버킷>/*"]
}
```

[Claude] `new` 프로필로 복사한다. 여러 번 돌려도 바뀐 것만 옮긴다. 이전 당일에 한 번 더 돌린다. 오류가 나면 출력의 마지막 줄을 보고 다시 돌린다.

```bash
aws s3 sync s3://<옛 버킷> s3://$MEDIA_BUCKET --exclude "deploy.zip" --copy-props metadata-directive
```

### 6-3. CloudFront [Claude · Terraform]

Terraform으로 새 배포를 만든다. 캐시 정책 · 응답 헤더는 4절의 `cf-old.json` 과 맞춘다. 대체 도메인은 10절에서 옮긴 뒤 코드에 넣는다(A-2 Terraform 규칙).

| 항목 | 값 |
|---|---|
| 원본 | `MEDIA_BUCKET` · **OAC(원본 접근 제어)** · 버킷은 비공개 유지 |
| 대체 도메인 | **지금은 비워 둔다**(옛 배포가 쓰고 있어 등록되지 않는다) |
| 인증서 | us-east-1에 만든 `media.showroomz.co.kr` |
| HTTPS | HTTP는 HTTPS로 리디렉션 |

버킷 정책은 `uploads/*` 만 허용한다. 계약서(`contracts/`)와 정산 증빙(`settlements/`)은 서버가 발급한 임시 주소로만 열려야 한다.

```bash
aws s3api put-bucket-policy --bucket $MEDIA_BUCKET --policy '{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Principal": { "Service": "cloudfront.amazonaws.com" },
    "Action": "s3:GetObject",
    "Resource": "arn:aws:s3:::'$MEDIA_BUCKET'/uploads/*",
    "Condition": { "StringEquals": { "AWS:SourceArn": "arn:aws:cloudfront::'$ACCOUNT_ID':distribution/<새 배포 ID>" } }
  }]
}'
```

[Claude] `curl -sI https://<새 배포>.cloudfront.net/uploads/...` 로 이미지 하나가 200인지, `contracts/` 아래 파일은 403인지 본다.

> `uploads/` 에는 가입 때 받은 통장 사본 · 사업자등록증(`uploads/creator_document/` · `uploads/signup_document/`)도 들어 있다. 지금도 주소를 알면 열리는 구조다. 이번 이전 범위는 아니지만 따로 고칠 것으로 남긴다(12절).

### 6-4. 옛 주소가 DB에 남아 있는지

`media.showroomz.co.kr` 이 아닌 주소(S3 직접 주소 · `xxxx.cloudfront.net`)로 저장된 이미지는 옛 계정을 지우는 순간 깨진다. [Claude] 리허설 때 DB를 넣은 뒤 찾는다(서버에서 · `my` 는 7-3에서 만든 명령).

```bash
my -e "SET SESSION group_concat_max_len=10000000;
SELECT GROUP_CONCAT(CONCAT('SELECT ''', table_name, '.', column_name, ''' c, COUNT(*) n FROM \`', table_name,
  '\` WHERE CAST(\`', column_name, '\` AS CHAR) REGEXP ''amazonaws[.]com|cloudfront[.]net|showroomz[.]shop''') SEPARATOR ' UNION ALL ')
FROM information_schema.columns
WHERE table_schema='showroomz' AND data_type IN ('varchar','text','mediumtext','longtext','json')
  AND table_name <> 'flyway_schema_history'" > scan.sql
( echo "SELECT * FROM ("; cat scan.sql; echo ") t WHERE n > 0;" ) | my
```

아무것도 안 나오면 끝이다. 나오면 **새 마이그레이션**으로 주소를 바꾼다. `V222__domain_showroomz_shop_to_co_kr.sql` 이 같은 일을 한 예다. 기존 파일은 고치지 않는다.

## 7. 앱 — EC2 한 대에서 무중단 배포

### 7-1. 역할 · ECR · 로그 [Claude · Terraform]

아래 명령에 더해 Terraform에 넣을 것:

- 서버 역할에 `s3:PutObject` 를 `INFRA_BUCKET` 의 `migration/*` · `geoip/*` 에만 추가한다. 옛 EC2에서 파일을 올릴 1시간짜리 주소를 서버가 만든다(7-2 `upload-url`).
- Secrets Manager 빈 보관함 2개: `showroomz/prod`(앱 설정 전체 · 값은 7-4 스크립트가 넣는다) · `showroomz/prod-db-app`(앱 DB 비밀번호 · 값은 7-3 스크립트가 넣는다). 서버 역할에 `prod-db-app` 의 `secretsmanager:PutSecretValue` 를 준다(읽기는 아래 `showroomz/prod-*` 에 이미 포함).
- **임시 정책 `db-bootstrap`**: 서버 역할이 RDS 관리자 비밀(`rds_master_secret_arn`)을 읽게 한다. 7-3이 끝나면 Terraform에서 지운다.

```bash
. ~/sz.env
aws ecr create-repository --repository-name showroomz-backend --image-scanning-configuration scanOnPush=true
aws ecr put-lifecycle-policy --repository-name showroomz-backend --lifecycle-policy-text \
 '{"rules":[{"rulePriority":1,"selection":{"tagStatus":"any","countType":"imageCountMoreThan","countNumber":10},"action":{"type":"expire"}}]}'
aws logs create-log-group --log-group-name /showroomz/app
aws logs put-retention-policy --log-group-name /showroomz/app --retention-in-days 90

# 서버가 쓰는 역할 — SSM 접속 · 이미지 받기 · 비밀값 · S3 · 로그
aws iam create-role --role-name showroomz-ec2 --assume-role-policy-document \
 '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"ec2.amazonaws.com"},"Action":"sts:AssumeRole"}]}'
aws iam attach-role-policy --role-name showroomz-ec2 --policy-arn arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore
aws iam attach-role-policy --role-name showroomz-ec2 --policy-arn arn:aws:iam::aws:policy/AmazonEC2ContainerRegistryReadOnly
aws iam put-role-policy --role-name showroomz-ec2 --policy-name app --policy-document '{
 "Version":"2012-10-17","Statement":[
  {"Effect":"Allow","Action":["s3:GetObject","s3:PutObject","s3:DeleteObject"],"Resource":"arn:aws:s3:::'$MEDIA_BUCKET'/*"},
  {"Effect":"Allow","Action":"s3:GetObject","Resource":"arn:aws:s3:::'$INFRA_BUCKET'/*"},
  {"Effect":"Allow","Action":"s3:ListBucket","Resource":["arn:aws:s3:::'$MEDIA_BUCKET'","arn:aws:s3:::'$INFRA_BUCKET'"]},
  {"Effect":"Allow","Action":"secretsmanager:GetSecretValue","Resource":"arn:aws:secretsmanager:ap-northeast-2:'$ACCOUNT_ID':secret:showroomz/prod-*"},
  {"Effect":"Allow","Action":["logs:CreateLogStream","logs:PutLogEvents"],"Resource":"arn:aws:logs:ap-northeast-2:'$ACCOUNT_ID':log-group:/showroomz/app:*"}]}'
aws iam create-instance-profile --instance-profile-name showroomz-ec2
aws iam add-role-to-instance-profile --instance-profile-name showroomz-ec2 --role-name showroomz-ec2
```

`s3:ListBucket` 을 빼면 없는 파일을 확인할 때 404 대신 403이 와서 첨부 검증이 다르게 동작한다.

### 7-2. 서버 만들기 [Claude · Terraform]

`aws_instance`(아래 `run-instances` 옵션 그대로 · `user_data` 는 아래 스크립트) · `aws_eip` · `aws_eip_association` 으로 만든다. AMI는 `data "aws_ssm_parameter"` 로 읽고 `ignore_changes = [ami, user_data]` 를 둔다(A-2).

```bash
cat > userdata.sh <<'E'
#!/bin/bash
set -eux
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y docker.io docker-compose-v2 nginx certbot unzip python3-boto3 dnsutils
curl -fsSo /tmp/aws.zip https://awscli.amazonaws.com/awscli-exe-linux-aarch64.zip
unzip -q /tmp/aws.zip -d /tmp && /tmp/aws/install
# 메모리가 모자랄 때를 위한 스왑 2GB
fallocate -l 2G /swapfile; chmod 600 /swapfile; mkswap /swapfile; swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
echo 'vm.swappiness=10' > /etc/sysctl.d/99-swap.conf; sysctl --system
# 도커가 보안 업데이트로 재시작돼도 앱은 계속 돈다
echo '{"live-restore": true}' > /etc/docker/daemon.json; systemctl restart docker
rm -f /etc/nginx/sites-enabled/default
mkdir -p /opt/showroomz/geoip /opt/showroomz/logs
E

. ~/sz.env
IID=$(aws ec2 run-instances --instance-type t4g.medium --subnet-id $PUB1 --security-group-ids $APP_SG \
  --iam-instance-profile Name=showroomz-ec2 \
  --image-id resolve:ssm:/aws/service/canonical/ubuntu/server/24.04/stable/current/arm64/hvm/ebs-gp3/ami-id \
  --block-device-mappings 'DeviceName=/dev/sda1,Ebs={VolumeSize=30,VolumeType=gp3,Encrypted=true}' \
  --metadata-options HttpTokens=required,HttpPutResponseHopLimit=2 \
  --associate-public-ip-address --disable-api-termination --user-data file://userdata.sh \
  --tag-specifications 'ResourceType=instance,Tags=[{Key=Name,Value=showroomz-app}]' \
  --query 'Instances[0].InstanceId' --output text)
aws ec2 wait instance-running --instance-ids $IID
EIP=$(aws ec2 allocate-address --domain vpc --query AllocationId --output text)
aws ec2 associate-address --instance-id $IID --allocation-id $EIP
echo "export IID=$IID EIP=$EIP" >> ~/sz.env
aws ec2 describe-addresses --allocation-ids $EIP --query 'Addresses[0].PublicIp' --output text
```

- 고정 IP(output `eip`)가 우리 서버의 새 **고정 IP**다. **[사용자]** 가 0절 5번에서 찾은 곳에 등록한다.
- `HttpPutResponseHopLimit=2` 를 빼면 컨테이너 안의 앱이 IAM 역할을 읽지 못해 S3가 전부 실패한다.

서버가 SSM에 붙기까지 5분쯤 걸린다. 이후 **「서버에서」** 라고 적은 명령은 [Claude] 가 `scripts/ssm.sh` 로 root 권한으로 실행한다(A-3). 사람이 직접 들어갈 때는 `aws ssm start-session --target <instance_id>` 후 `sudo -i`(Session Manager 플러그인 필요).

[Claude] 서버를 준비한다.

```bash
# 서버에서 — 설치가 끝났는지 · 기본 파일 · 업로드 주소 명령
cloud-init status --wait; docker compose version; aws --version; free -m
cat > /opt/showroomz/server.env <<'E'
AWS_REGION=ap-northeast-2
ACCOUNT_ID=<새 계정 ID>
E
cat > /usr/local/bin/upload-url <<'E'
#!/bin/bash
# 사용법: upload-url <INFRA 버킷 안 경로>  — 옛 EC2 에서 curl -T 로 올릴 1시간짜리 주소를 출력한다
set -euo pipefail
set -a; . /opt/showroomz/server.env; set +a
python3 - "${1:?경로}" <<'P'
import os, sys, boto3
from botocore.config import Config
s3 = boto3.client("s3", region_name=os.environ["AWS_REGION"],
                  config=Config(signature_version="s3v4", s3={"addressing_style": "virtual"}))
print(s3.generate_presigned_url("put_object", ExpiresIn=3600,
      Params={"Bucket": "showroomz-infra-" + os.environ["ACCOUNT_ID"], "Key": sys.argv[1]}))
P
E
chmod +x /usr/local/bin/upload-url
upload-url geoip/GeoLite2-City.mmdb
```

옛 EC2에서 이 주소로 GeoIP 파일을 올린다 — 옛 EC2가 SSM에 있으면 [Claude](`SSM_INLINE`), 없으면 [사용자]. 이 주소는 그 파일 하나를 1시간 동안 올릴 수만 있다.

```bash
# 옛 EC2
curl -fT /home/ubuntu/geoip/GeoLite2-City.mmdb '<Claude 가 준 주소>'
```

[Claude] 서버로 받는다: `aws s3 cp s3://showroomz-infra-<새 계정 ID>/geoip/GeoLite2-City.mmdb /opt/showroomz/geoip/`(서버에서).

### 7-3. DB 계정 [Claude]

RDS는 외부에서 접속할 수 없다. 이 서버를 거쳐 들어간다. 관리자 비밀번호는 Secrets Manager의 `rds!db-…` 에 있고, 7-1의 임시 정책으로 서버만 읽는다. 아래 스크립트는 앱 계정을 만들고 비밀번호를 **아무 데도 출력하지 않고** `/root/db.cnf` 와 `showroomz/prod-db-app` 에만 둔다. 다시 돌려도 된다(비밀번호를 새로 만들어 양쪽을 맞춘다). `<…>` 는 Claude가 Terraform output으로 채운다.

```bash
# 서버에서
set -euo pipefail
set -a; . /opt/showroomz/server.env; set +a
RDS_HOST=<rds_endpoint 의 호스트 부분>
MASTER_SECRET=<rds_master_secret_arn>
umask 077
aws secretsmanager get-secret-value --secret-id "$MASTER_SECRET" --query SecretString --output text \
  | python3 -c '
import json, sys
s = json.load(sys.stdin)
pw = s["password"].replace("\\", "\\\\").replace("\"", "\\\"")   # 옵션 파일에서 # \ " 가 깨지지 않게
print("[client]\nuser=%s\npassword=\"%s\"" % (s["username"], pw))' > /root/admin.cnf
printf 'host=%s\nssl-mode=REQUIRED\n' "$RDS_HOST" >> /root/admin.cnf
APP_PW=$(openssl rand -hex 24)
docker run --rm -i -v /root/admin.cnf:/c.cnf:ro mysql:8.4 mysql --defaults-extra-file=/c.cnf <<SQL
CREATE DATABASE IF NOT EXISTS showroomz CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'showroomz_app'@'%' IDENTIFIED BY '$APP_PW';
ALTER USER 'showroomz_app'@'%' IDENTIFIED BY '$APP_PW';
GRANT ALL PRIVILEGES ON showroomz.* TO 'showroomz_app'@'%';
SQL
rm -f /root/admin.cnf
printf '[client]\nhost=%s\nuser=showroomz_app\npassword=%s\nssl-mode=REQUIRED\n' "$RDS_HOST" "$APP_PW" > /root/db.cnf
aws secretsmanager put-secret-value --secret-id showroomz/prod-db-app --secret-string "$APP_PW" --query VersionId --output text > /dev/null
cat > /usr/local/bin/my <<'E'
#!/bin/bash
# DB 에 앱 계정으로 접속한다. 사용법: my -e "SQL" 또는 my < 파일
exec docker run --rm -i -v /root/db.cnf:/db.cnf:ro mysql:8.4 mysql --defaults-extra-file=/db.cnf showroomz -N "$@"
E
chmod +x /usr/local/bin/my
my -e "SELECT VERSION(), @@time_zone"
```

- `my` 는 셸 함수가 아니라 `/usr/local/bin/my` 명령이다. SSM으로 실행하면 `.bashrc` 를 읽지 않기 때문이다.
- 이 스크립트를 다시 돌려 비밀번호가 바뀌었으면, 7-4 스크립트도 다시 실행해야 앱이 새 비밀번호를 쓴다.
- 끝나면 [Claude] 가 7-1의 임시 정책 `db-bootstrap` 을 Terraform에서 지운다.

내 PC의 DB 도구로 붙을 때는 포트 포워딩을 쓴다(Session Manager 플러그인 필요). `127.0.0.1:13306` 으로 접속한다.

```bash
aws ssm start-session --target <인스턴스 ID> --document-name AWS-StartPortForwardingSessionToRemoteHost \
  --parameters "host=<RDS 엔드포인트>,portNumber=3306,localPortNumber=13306"
```

### 7-4. 비밀값 — 스크립트는 [Claude], 실행은 [사용자]

**Claude는 비밀값을 보지 않는다.** Claude가 `aws-infra/scripts/put-app-secret.ps1` 을 만들고 가짜 `.env` 로 시험한 뒤, 사용자가 실행한다.

**[사용자]** 옛 EC2의 `/home/ubuntu/app-deploy/.env` 를 `$HOME\showroomz-secrets\prod.real.env` 로 받아 둔다(예: `scp`). 그다음 PowerShell에서:

```powershell
cd $HOME\aws-infra
$env:AWS_PROFILE = "new"
.\scripts\put-app-secret.ps1 -Mode rehearsal       # 리허설 · 외부 연동 끔
.\scripts\put-app-secret.ps1 -Mode real            # 이전 당일 7번 · 스케줄러는 꺼진 채
.\scripts\put-app-secret.ps1 -Mode real -Scheduling # 이전 당일 14번 · 스케줄러 켬
```

**스크립트가 할 일**([Claude] 가 이대로 만든다)

- 읽기: `$HOME\showroomz-secrets\prod.real.env`(고치지 않는다), `showroomz/prod-db-app`(DB 비밀번호), Terraform output(`rds_endpoint` · `media_bucket`).
- **형식은 그대로 두고** 아래 표의 키만 바꾼다. 지금과 같은 방식(docker compose `env_file`)으로 읽으므로 따옴표나 특수문자를 바꾸지 않는다. 줄 끝은 LF를 유지한다(CRLF면 값 끝에 `\r` 이 붙는다). 임시 파일은 **BOM 없는 UTF-8**로 쓴다 — PowerShell 5.1의 `Out-File -Encoding utf8` 은 BOM을 붙여 첫 키가 깨지므로 `[IO.File]::WriteAllText(경로, 내용, (New-Object Text.UTF8Encoding $false))` 를 쓴다.
- `-Mode rehearsal` 이면 아래 「리허설 동안에는 외부 연동을 끈다」의 값으로 덮어쓴다. `real` 이면 덮어쓰지 않고, `APP_SCHEDULING_ENABLED` 만 `-Scheduling` 이 있으면 `true`, 없으면 `false`.
- 검사: `TOKEN_SECRET` 이 원본과 같은지, `PERSONAL_DATA_KEY` 가 원본에 있으면 같은지(없으면 4절의 경고를 출력), `AWS_ACCESS_KEY_ID` 류가 없는지. 하나라도 어긋나면 올리지 않고 멈춘다.
- 임시 파일을 `$HOME\showroomz-secrets` 안에 쓰고 `aws secretsmanager put-secret-value --secret-id showroomz/prod --secret-string file://...` 로 올린 뒤 곧바로 지운다.
- 출력은 **키 이름과 바뀐 키 목록만**. 값은 어떤 경우에도 출력하지 않는다.
- Claude의 시험: 가짜 값으로 만든 `.env`(CRLF · BOM · 따옴표 · `=` 가 든 값 포함)를 `-Path` 인자로 넣고, 올리기 대신 결과 파일을 남기는 `-DryRun` 으로 결과를 비교한다.

바꾸는 키:

| 키 | 새 값 |
|---|---|
| `DB_URL` | `jdbc:mysql://<RDS 엔드포인트>:3306/showroomz?sslMode=REQUIRED&serverTimezone=<4절에서 적은 값 그대로>&characterEncoding=UTF-8` |
| `DB_USERNAME` · `DB_PASSWORD` | `showroomz_app` · `showroomz/prod-db-app` 의 값(7-3) |
| `AWS_S3_BUCKET` | `MEDIA_BUCKET` 값 |
| `AWS_CLOUDFRONT_DOMAIN` | `media.showroomz.co.kr`(그대로) |
| `AWS_ACCESS_KEY_ID` · `AWS_SECRET_ACCESS_KEY` · `AWS_SESSION_TOKEN` | **줄을 지운다.** 남아 있으면 IAM 역할보다 먼저 쓰여 S3가 실패한다 |
| `APP_SCHEDULING_ENABLED` | `false` 를 새로 추가한다. 이전 당일 마지막에 `true` 로 바꾼다 |
| `TOKEN_SECRET` · `PERSONAL_DATA_KEY` | **절대 바꾸지 않는다.** 로그인이 풀리고, 암호화된 주민번호를 못 읽는다 |

**리허설 동안에는 외부 연동을 끈다.** 운영 데이터 복사본으로 실제 환불 · 지급 · 푸시가 나가면 안 된다. `-Mode rehearsal` 은 아래 키를 지우고 이 값을 붙인다(옛 방식의 셸 명령 — 스크립트의 사양으로 둔다).

```bash
OFF='PORTONE_ENABLED|PORTONE_IDENTITY_ENABLED|SETTLEMENT_PAYOUT_MODE|FCM_ENABLED|DELIVERY_TRACKER_ENABLED|SETTLEMENT_LAUNCH_GATE_ENABLED|MAIL_USERNAME|MAIL_PASSWORD|APP_SCHEDULING_ENABLED'
grep -vE "^($OFF)=" prod.real.env > prod.rehearsal.env
cat >> prod.rehearsal.env <<'E'

PORTONE_ENABLED=false
PORTONE_IDENTITY_ENABLED=false
SETTLEMENT_PAYOUT_MODE=SIMULATED
FCM_ENABLED=false
DELIVERY_TRACKER_ENABLED=false
SETTLEMENT_LAUNCH_GATE_ENABLED=false
MAIL_USERNAME=disabled
MAIL_PASSWORD=disabled
APP_SCHEDULING_ENABLED=false
E
```

**[사용자] `PERSONAL_DATA_KEY` 와 `TOKEN_SECRET` 은 AWS 밖에도 보관한다**(회사 비밀번호 관리 도구 등 · 두 사람 이상이 열 수 있게). 옛 계정을 닫으면 새 계정의 Secrets Manager에만 남는데, 이 값을 잃으면 암호화된 주민번호를 다시는 읽을 수 없다. DB 백업으로도 살릴 수 없다.

`$HOME\showroomz-secrets` 의 파일은 이전이 끝난 뒤 지운다. 앞으로 **환경변수를 추가하거나 바꿀 때는 Secrets Manager의 `showroomz/prod` 만 고치고 다시 배포한다**(값을 넣는 것은 사용자, 다시 배포는 Claude가 할 수 있다). GitHub의 `APPLICATION_ENV` 는 더 이상 쓰지 않는다.

### 7-5. 저장소에 넣을 파일(이전용 브랜치) [Claude · back-end 저장소]

`back-end` 저장소에서 작업한다(`aws-infra` 세션이라면 절대 경로로). 푸시는 사용자 승인 뒤에 한다. 3절과 달리 **옛 배포를 깨므로 이전 당일까지 `main` 에 합치지 않는다.** 브랜치 이름은 `infra/new-account` 로 한다. Dockerfile은 고치지 않는다.

**`deploy/docker-compose.yml`**

```yaml
name: showroomz

x-app: &app
  image: ${IMAGE}
  env_file: [app.env]
  environment:
    JAVA_TOOL_OPTIONS: >-
      -Xms640m -Xmx640m -XX:MaxMetaspaceSize=256m -Duser.timezone=UTC
      -XX:+ExitOnOutOfMemoryError -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/logs
  volumes:
    - /opt/showroomz/geoip:/geoip:ro
    - /opt/showroomz/logs:/logs
  restart: unless-stopped
  init: true
  mem_limit: 1280m
  stop_grace_period: 180s
  logging:
    driver: awslogs
    options:
      awslogs-region: ap-northeast-2
      awslogs-group: /showroomz/app
      tag: "{{.Name}}-{{.ID}}"
      mode: non-blocking

services:
  blue:
    <<: *app
    container_name: showroomz-blue
    ports: ["127.0.0.1:8081:8080"]
  green:
    <<: *app
    container_name: showroomz-green
    ports: ["127.0.0.1:8082:8080"]
```

**`deploy/deploy.sh`**

```bash
#!/bin/bash
# 무중단 배포. 사용법: deploy.sh <이미지 태그(커밋 해시)>
# 새 앱을 옆에 띄우고 → 응답을 확인하고 → nginx 를 돌리고 → 옛 앱을 내린다.
set -euo pipefail
export PATH=/usr/local/bin:$PATH HOME=${HOME:-/root}   # SSM 으로 실행하면 HOME 이 비어 있을 수 있다
TAG=${1:?이미지 태그를 적는다}
APP_DIR=${APP_DIR:-/opt/showroomz}
UPSTREAM=${UPSTREAM:-/etc/nginx/conf.d/showroomz-upstream.conf}
WAIT_SECONDS=${WAIT_SECONDS:-300}
cd "$APP_DIR"
. ./server.env                       # AWS_REGION · ACCOUNT_ID

exec 9> deploy.lock
flock -n 9 || { echo "다른 배포가 진행 중이다"; exit 1; }

REGISTRY=$ACCOUNT_ID.dkr.ecr.$AWS_REGION.amazonaws.com
export IMAGE=$REGISTRY/showroomz-backend:$TAG

port_of() { [ "$1" = blue ] && echo 8081 || echo 8082; }
switch_to() {
  printf 'upstream showroomz_app {\n    server 127.0.0.1:%s;\n    keepalive 32;\n}\n' "$(port_of "$1")" > "$UPSTREAM"
  nginx -t -q && systemctl reload nginx
}

LIVE=$(cat live 2>/dev/null || echo none)
[ "$LIVE" = blue ] && NEXT=green || NEXT=blue
echo "현재 $LIVE → 새 버전 $NEXT ($TAG)"

# 1. 설정값과 이미지 받기
(umask 077; aws secretsmanager get-secret-value --region "$AWS_REGION" --secret-id showroomz/prod \
  --query SecretString --output text > app.env.new)
mv app.env.new app.env
aws ecr get-login-password --region "$AWS_REGION" | docker login --username AWS --password-stdin "$REGISTRY" > /dev/null
docker compose rm -sf "$NEXT"
docker compose pull -q "$NEXT"

# 2. 새 앱을 띄우고 응답할 때까지 기다린다. 실패하면 옛 앱은 그대로 두고 끝낸다
docker compose up -d --no-deps "$NEXT"
fail() {
  echo "배포 실패: $1 — $LIVE 가 계속 서비스한다"
  docker logs --tail 80 "showroomz-$NEXT" 2>&1 || true
  docker compose rm -sf "$NEXT"
  exit 1
}
end=$((SECONDS + WAIT_SECONDS))
until curl -fs -o /dev/null -m 3 "http://127.0.0.1:$(port_of "$NEXT")/"; do
  [ "$(docker inspect -f '{{.RestartCount}}' "showroomz-$NEXT")" = 0 ] || fail "새 앱이 뜨다가 죽었다"
  [ $SECONDS -lt $end ] || fail "${WAIT_SECONDS}초 안에 응답하지 않았다"
  sleep 3
done

# 3. nginx 를 새 앱으로 돌리고, 바깥과 같은 길(HTTPS)로 확인한다. 안 되면 되돌린다
if ! switch_to "$NEXT" || ! { sleep 2; curl -fsk -o /dev/null -m 5 --resolve api.showroomz.co.kr:443:127.0.0.1 https://api.showroomz.co.kr/; }; then
  [ "$LIVE" = none ] || switch_to "$LIVE"
  fail "nginx 전환 뒤 응답이 없다"
fi
echo "$NEXT" > live

# 4. 받던 요청이 끝나길 기다렸다가 옛 앱을 내린다. 이때 스케줄러가 새 앱으로 넘어간다
if [ "$LIVE" != none ]; then
  sleep 10
  docker compose stop -t 180 "$LIVE"
  docker compose rm -f "$LIVE"
fi
docker image prune -af > /dev/null
echo "배포 완료: $NEXT ($TAG)"
```

**`deploy/nginx-showroomz.conf`**

```nginx
server {
    listen 80;
    server_name api.showroomz.co.kr;
    location /.well-known/acme-challenge/ { root /var/www/html; }
    location / { return 301 https://$host$request_uri; }
}

server {
    listen 443 ssl http2;
    server_name api.showroomz.co.kr;
    ssl_certificate     /etc/letsencrypt/live/api.showroomz.co.kr/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/api.showroomz.co.kr/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;

    client_max_body_size 25m;

    location / {
        proxy_pass http://showroomz_app;
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $remote_addr;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 120s;
    }
}
```

`X-Forwarded-For` 는 요청자가 보낸 값을 버리고 실제 접속 주소로 덮어쓴다. 앱(`ClientUtils`)이 이 헤더의 첫 값을 접속 IP로 기록하므로, 덮어쓰지 않으면 요청자가 기록을 꾸밀 수 있다. 앞에 Cloudflare 같은 프록시를 둔다면 이 줄을 다시 봐야 한다.

### 7-6. HTTPS 인증서와 nginx

아직 DNS가 옛 서버를 가리키므로 첫 인증서는 DNS 확인으로 받는다. certbot은 TXT 값을 보여 주고 사람이 Enter를 누를 때까지 기다리는데, SSM에는 Enter를 누를 화면이 없다. 그래서 **값을 파일에 적고 신호 파일이 생길 때까지 기다리는 훅**으로 바꿔 실행한다.

① [Claude] certbot을 백그라운드로 시작한다. 인증서 메일 주소는 사용자에게 묻는다.

```bash
# 서버에서
cat > /usr/local/bin/acme-wait <<'E'
#!/bin/bash
# certbot DNS 확인 훅 — 넣을 TXT 값을 파일에 적고, acme-ok 파일이 생길 때까지 기다린다(최대 60분)
rm -f /opt/showroomz/acme-ok
echo "$CERTBOT_VALIDATION" > /opt/showroomz/acme-txt
for _ in $(seq 360); do [ -f /opt/showroomz/acme-ok ] && exit 0; sleep 10; done
exit 1
E
chmod +x /usr/local/bin/acme-wait
rm -f /opt/showroomz/acme-txt
systemd-run --unit=certbot-dns --collect certbot certonly --manual --preferred-challenges dns \
  -d api.showroomz.co.kr --agree-tos -m <메일> --non-interactive --manual-auth-hook /usr/local/bin/acme-wait
sleep 20; cat /opt/showroomz/acme-txt
```

② [사용자] Claude가 알려 준 값을 DNS에 넣는다: 이름 `_acme-challenge.api.showroomz.co.kr` · 종류 `TXT` · 값 `<acme-txt 내용>` · TTL 60.

③ [Claude] `nslookup -type=TXT _acme-challenge.api.showroomz.co.kr 8.8.8.8` 에 값이 보이면 서버에서 `touch /opt/showroomz/acme-ok` → 30초 뒤 `ls /etc/letsencrypt/live/api.showroomz.co.kr/` 로 확인한다. 실패면 `journalctl -u certbot-dns --no-pager | tail -30` 을 본다.

④ [Claude] nginx 설정. `back-end` 저장소의 `deploy/nginx-showroomz.conf`(7-5)를 `INFRA_BUCKET` 의 `ops/nginx-showroomz.conf` 로 올린 뒤:

```bash
# 서버에서
. /opt/showroomz/server.env
aws s3 cp s3://showroomz-infra-$ACCOUNT_ID/ops/nginx-showroomz.conf /etc/nginx/conf.d/showroomz.conf
printf 'upstream showroomz_app {\n    server 127.0.0.1:8081;\n}\n' > /etc/nginx/conf.d/showroomz-upstream.conf
nginx -t && systemctl reload nginx
```

**이 인증서는 자동 갱신되지 않고 90일 뒤 만료된다.** DNS를 바꾼 직후(10절 12번) 자동 갱신되는 방식으로 다시 받는다.

### 7-7. GitHub Actions

[Claude · Terraform] 새 계정에 GitHub 로그인 연결(OIDC)과 배포 역할을 만든다. 정책의 인스턴스 ID는 `aws_instance` 참조로 쓴다.

```bash
. ~/sz.env
aws iam create-open-id-connect-provider --url https://token.actions.githubusercontent.com --client-id-list sts.amazonaws.com
aws iam create-role --role-name showroomz-github-deploy --assume-role-policy-document '{
 "Version":"2012-10-17","Statement":[{"Effect":"Allow",
  "Principal":{"Federated":"arn:aws:iam::'$ACCOUNT_ID':oidc-provider/token.actions.githubusercontent.com"},
  "Action":"sts:AssumeRoleWithWebIdentity",
  "Condition":{"StringEquals":{"token.actions.githubusercontent.com:aud":"sts.amazonaws.com",
   "token.actions.githubusercontent.com:sub":["repo:ShowRoomzs/back-end:ref:refs/heads/main","repo:ShowRoomzs/back-end:ref:refs/heads/infra/new-account"]}}}]}'
aws iam put-role-policy --role-name showroomz-github-deploy --policy-name deploy --policy-document '{
 "Version":"2012-10-17","Statement":[
  {"Effect":"Allow","Action":["ecr:GetAuthorizationToken","ssm:GetCommandInvocation"],"Resource":"*"},
  {"Effect":"Allow","Action":["ecr:BatchCheckLayerAvailability","ecr:InitiateLayerUpload","ecr:UploadLayerPart","ecr:CompleteLayerUpload","ecr:PutImage","ecr:BatchGetImage","ecr:GetDownloadUrlForLayer"],"Resource":"arn:aws:ecr:ap-northeast-2:'$ACCOUNT_ID':repository/showroomz-backend"},
  {"Effect":"Allow","Action":"s3:PutObject","Resource":"arn:aws:s3:::'$INFRA_BUCKET'/deploy/*"},
  {"Effect":"Allow","Action":"ssm:SendCommand","Resource":["arn:aws:ec2:ap-northeast-2:'$ACCOUNT_ID':instance/'$IID'","arn:aws:ssm:ap-northeast-2::document/AWS-RunShellScript"]}]}'
```

GitHub 저장소 Actions **Variables** 에 `AWS_ACCOUNT_ID`(새 계정 ID)와 `EC2_INSTANCE_ID`(output `instance_id`)를 추가한다. [Claude] `gh` 가 로그인돼 있으면 `gh variable set AWS_ACCOUNT_ID --repo ShowRoomzs/back-end --body <값>` 로 넣고, 아니면 [사용자] 가 Settings → Secrets and variables → Actions → Variables에서 넣는다. 옛 배포가 쓰는 Secret은 이전이 끝날 때까지 건드리지 않는다.

> 이 역할은 서버에서 root 명령을 실행할 수 있다. **[사용자]** `main` 에 푸시할 수 있는 사람을 제한한다(브랜치 보호).

[Claude · back-end 저장소] `.github/workflows/deploy.yml` 을 `infra/new-account` 브랜치에서 고친다. Flyway 무결성 검사와 Discord 알림은 그대로 두고 나머지를 바꾼다.

```yaml
env:
  AWS_REGION: ap-northeast-2
  ECR_REPOSITORY: showroomz-backend

concurrency:              # 배포 두 개가 겹치지 않게
  group: deploy
  cancel-in-progress: false

jobs:
  deploy:
    services:
      mysql:
        image: mysql:8.4  # RDS 와 같은 버전
        # 나머지 그대로
    steps:
    # ... 체크아웃 · Flyway 무결성 검사 · Java 설정 그대로 ...
    # 「Make .env file」 단계는 삭제한다

    - name: Run DB Migration Test
      run: chmod +x gradlew && ./gradlew dbMigrationTest
      env:                # 테스트용 가짜 값 — 운영 비밀값은 GitHub 에 두지 않는다
        SPRING_DATASOURCE_URL: jdbc:mysql://127.0.0.1:3306/showroomz?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul&characterEncoding=UTF-8
        SPRING_DATASOURCE_USERNAME: root
        SPRING_DATASOURCE_PASSWORD: root
        DB_URL: unused
        DB_USERNAME: unused
        DB_PASSWORD: unused
        TOKEN_SECRET: ci-only-token-secret-key-must-be-long-enough-for-hs256
        AWS_S3_BUCKET: ci-bucket
        PORTONE_ENABLED: "false"
        PORTONE_IDENTITY_ENABLED: "false"
        DELIVERY_TRACKER_ENABLED: "false"
        FCM_ENABLED: "false"
        SETTLEMENT_PAYOUT_MODE: SIMULATED

    - name: Gradle 빌드
      run: ./gradlew clean build -x test

    - name: AWS 로그인
      uses: aws-actions/configure-aws-credentials@v4
      with:
        role-to-assume: arn:aws:iam::${{ vars.AWS_ACCOUNT_ID }}:role/showroomz-github-deploy
        aws-region: ${{ env.AWS_REGION }}

    # ... ECR 로그인 · QEMU · Buildx · 이미지 빌드 그대로. 태그는 커밋 해시 하나만 쓴다(latest 삭제) ...

    - name: 서버에 배포
      env:
        INSTANCE: ${{ vars.EC2_INSTANCE_ID }}
        INFRA: showroomz-infra-${{ vars.AWS_ACCOUNT_ID }}
        TAG: ${{ github.sha }}
      run: |
        set -euo pipefail
        aws s3 cp deploy/ "s3://$INFRA/deploy/$TAG/" --recursive
        jq -n --arg infra "$INFRA" --arg tag "$TAG" '{executionTimeout: ["1200"], commands: [
          "set -e",
          "/usr/local/bin/aws s3 cp s3://\($infra)/deploy/\($tag)/ /opt/showroomz/ --recursive",
          "bash /opt/showroomz/deploy.sh \($tag)"]}' > params.json
        id=$(aws ssm send-command --instance-ids "$INSTANCE" --document-name AWS-RunShellScript \
             --parameters file://params.json --query Command.CommandId --output text)
        result() { aws ssm get-command-invocation --command-id "$id" --instance-id "$INSTANCE" --output text --query "$1"; }
        status=Pending
        for _ in $(seq 1 125); do
          sleep 10
          status=$(result Status)
          case $status in Pending|InProgress|Delayed) ;; *) break ;; esac
        done
        result StandardOutputContent; result StandardErrorContent
        [ "$status" = Success ] || { echo "::error::배포 실패($status) — 위 로그를 본다. 전환 전 실패면 옛 버전이 계속 서비스한다"; exit 1; }
```

`Zip deployment files` · `AWS CodeDeploy 실행` 단계는 삭제한다. Discord 알림은 지금 성공 · 실패를 구분하지 않으니 메시지에 `${{ job.status }}` 를 넣는다.

첫 배포는 `infra/new-account` 브랜치로 워크플로를 수동 실행한다. [Claude] `gh workflow run deploy.yml --repo ShowRoomzs/back-end --ref infra/new-account` 후 `gh run watch` 로 지켜본다(`gh` 가 없으면 [사용자] 가 Actions 화면의 `Run workflow`). 그러려면 `deploy.yml` 에 `workflow_dispatch:` 가 있어야 한다. 리허설(9절)에서 DB를 넣은 뒤에 한다.

### 7-8. 알람 [Claude · Terraform]

SNS 주제에 메일을 구독시키고 CloudWatch 알람을 건다. **[사용자]** 구독 확인 메일의 링크를 누른다(누르기 전에는 알림이 오지 않는다). 받을 메일 주소는 Claude가 사용자에게 묻는다.

| 대상 | 조건 |
|---|---|
| EC2 `StatusCheckFailed` | 1 이상이 5분 |
| EC2 `CPUUtilization` | 80% 이상이 15분 |
| RDS `CPUUtilization` · `FreeStorageSpace` · `FreeableMemory` · `DatabaseConnections` | 80% · 4GB 미만 · 80MB 미만 · 40 이상 |

앱의 DB 연결은 평소 최대 10개, 배포 중 20개다.

서버가 통째로 죽으면 서버 안에서는 알릴 수 없다. **[사용자]** `https://api.showroomz.co.kr/` 를 1분마다 부르는 **외부 감시**(UptimeRobot 같은 무료 서비스)를 하나 건다. 이전 당일 DNS를 바꾼 뒤부터 의미가 있다.

## 8. 전체 순서

단계별로 Claude에게 보낼 요청은 A-4에 있다.

| 때 | 할 일 | 절 | 담당 |
|---|---|---|---|
| 먼저 | 0절 급한 것 두 가지 · 정보 수집 | 0 · 4 | Claude 조회 · 사용자 옛 EC2 |
| 1 | 코드 변경 배포(옛 서버에서 며칠 확인) | 3 | Claude 구현 · 사용자 병합 |
| 2 | 새 계정 · 네트워크 · RDS · S3 · CloudFront | 5 · 6 | 사용자 계정 · Claude Terraform |
| 3 | EC2 · 비밀값 · 배포 파일 · GitHub Actions(이전용 브랜치) | 7 | Claude · 사용자 비밀값 |
| 4 | **리허설 1회 이상** — 점검 시간과 메모리 측정 | 9 | 함께 |
| D-7 | 네임서버 변경(필요할 때만) | 6-1 | 사용자 |
| D-1 | TTL 60초 · `main` 병합 중지 · S3 미리 복사 · 점검 공지 | | 사용자 · S3 복사는 Claude |
| D-day | 이전 | 10 | 함께 |
| D+1 ~ | 무중단 배포 확인 | 11 | Claude |
| D+14 ~ 30 | 옛 계정 정리 | 12 | 사용자 옛 계정 · Claude 저장소 |

## 9. 리허설

운영을 멈추지 않고 전 과정을 한 번 해 본다. 덤프에는 개인정보가 들어 있으니 끝나면 지운다. **새 서버 명령은 [Claude]**(`scripts/ssm.sh`), **옛 EC2 명령은 SSM에 있으면 [Claude](`SSM_INLINE` · 승인 뒤), 없으면 [사용자]** 가 실행한다. 덤프 명령처럼 4KB를 넘지 않는다. Claude는 각 단계의 걸린 시간을 `progress.md` 에 적는다.

**옛 EC2 명령은 `tmux` 안에서 실행한다.** SSH 접속이 끊기면 덤프도 같이 멈출 수 있다. 새 서버 쪽은 SSM 명령이라 접속과 무관하게 돈다(A-3).

```bash
tmux new -s move          # 시작
tmux attach -t move       # 끊긴 뒤 다시 붙기
```

**① 덤프 [사용자 · 옛 EC2]** — `--single-transaction` 이라 서비스는 계속 돈다.

```bash
cd /home/ubuntu && umask 077
time docker exec showroomz-db sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" \
  --single-transaction --quick --routines --triggers --hex-blob --no-tablespaces --set-gtid-purged=OFF \
  --default-character-set=utf8mb4 showroomz' | gzip > dump.sql.gz
gunzip -c dump.sql.gz | tail -1     # 「-- Dump completed」 가 나와야 끝까지 받은 것이다
```

**② 새 계정으로 보내기** — [Claude] 서버에서 `upload-url migration/dump.sql.gz` 로 한 시간짜리 업로드 주소를 만들어 사용자에게 준다(5GB까지 · 7-2). [사용자] 옛 EC2에서 올린다.

```bash
curl -fT dump.sql.gz '<Claude 가 준 주소>'                                  # 옛 EC2 [사용자]
aws s3 cp s3://showroomz-infra-<새 계정 ID>/migration/dump.sql.gz /root/    # 서버에서 [Claude]
```

**③ 넣기 [Claude · 서버에서]** — `my` 는 7-3에서 만든 명령. 큰 DB면 `ssm.sh` 제한 초를 늘린다(A-3).

```bash
# 다시 할 때는 새 앱을 내리고 DB 를 비우고 시작한다. 운영을 연 뒤에는 절대 실행하지 않는다
set -euo pipefail
docker rm -f showroomz-blue showroomz-green 2>/dev/null || true; rm -f /opt/showroomz/live
my -e "DROP DATABASE showroomz; CREATE DATABASE showroomz CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
time gunzip -c /root/dump.sql.gz | my
```

**이 블록은 운영을 연 뒤(10절 11번 이후)에는 절대 실행하지 않는다.** Claude는 실행 전에 `cat /opt/showroomz/live` 와 10절 진행 상황을 확인하고, 이전 당일에는 사용자에게 한 번 더 묻는다.

**④ 데이터가 같은지 비교** — 양쪽을 같은 도구(`mysql:8.0`)로 뽑아 해시를 비교한다. 리허설에서는 운영이 계속 바뀌므로 다를 수 있다. **이전 당일에는 반드시 같아야 하고, 새 앱을 띄우기 전에 비교한다.**

```bash
OPT="--no-create-info --order-by-primary --skip-extended-insert --skip-comments --hex-blob --no-tablespaces --set-gtid-purged=OFF --single-transaction --default-character-set=utf8mb4"
# 옛 EC2 [사용자] — 나온 해시를 Claude 에게 알려 준다
docker exec showroomz-db sh -c "mysqldump -uroot -p\"\$MYSQL_ROOT_PASSWORD\" $OPT showroomz" 2>/dev/null | sha256sum
# 서버에서 [Claude]
docker run --rm -v /root/db.cnf:/db.cnf:ro mysql:8.0 mysqldump --defaults-extra-file=/db.cnf $OPT showroomz | sha256sum
```

**⑤ 앱 확인** — [Claude] `infra/new-account` 로 첫 배포를 한다(7-7). DNS를 바꾸지 않고 내 PC에서 새 서버를 부른다. 리허설 동안 보안 그룹은 사용자 PC IP에만 443이 열려 있으므로 Claude도 같은 PC에서 부른다.

```bash
curl -s -o /dev/null -w '%{http_code}\n' --resolve api.showroomz.co.kr:443:<새 고정 IP> https://api.showroomz.co.kr/
```

[Claude] 가 확인하는 것:

- [ ] 위 `curl` 이 200
- [ ] 로그(`aws logs tail /showroomz/app --since 30m`)에 `GeoIP Database loaded` 가 있고 `스케줄러 잠금 획득` 은 **없다**
- [ ] 6-4 옛 주소 검사
- [ ] DB의 Flyway 버전이 4절에서 적은 값과 같거나 높다

[사용자] 가 화면에서 확인하는 것 — 관리자 권한 메모장으로 `C:\Windows\System32\drivers\etc\hosts` 에 `<새 고정 IP> api.showroomz.co.kr` 를 넣는다. **끝나면 꼭 지운다.**

- [ ] 세 역할(어드민 · 파트너 · 스튜디오) 로그인, 앱 로그인
- [ ] 정산 정보처럼 **암호화된 값**이 제대로 보인다(`PERSONAL_DATA_KEY` 확인)
- [ ] 목록의 시각이 옛 화면과 같다(시간대 확인)
- [ ] 이미지 업로드 · 표시, 대화방 첨부 업로드 · 내려받기
- [ ] 계약서 PDF 내려받기(Chromium)

①~⑤에 걸린 시간을 더한 것이 점검 시간이다. 여유로 두 배를 공지한다.

**⑥ 무중단과 메모리 확인 [Claude]** — 두 번째 배포를 하면서 내 PC에서 11-1의 확인 스크립트를 돌린다. 동시에 서버에서 메모리를 본다(SSM은 끝나야 출력이 오므로 정해진 횟수만 돈다).

```bash
# 서버에서 — 5초마다 4분, 결과는 끝나고 한 번에 온다
for _ in $(seq 48); do date +%T; free -m | sed -n 2,3p; docker stats --no-stream --format '{{.Name}} {{.MemUsage}}'; sleep 5; done
```

앱 두 개가 겹칠 때 `available` 이 300MB 아래로 떨어지면 앱의 `mem_limit` 이나 힙을 줄이거나 사양을 올린다. PDF를 만드는 동안에도 한 번 본다.

## 10. 이전 당일

**시간은 토요일 → 일요일로 넘어가는 01:00 KST 이후를 권한다.** 지급 배치(영업일 10시 · 14시와 그 사이 수렴)가 없고, 04~05시 정리 · 결제 대사가 새 서버에서 돌아 바로 확인된다.

**가장 중요한 규칙: 옛 앱과 새 앱의 스케줄러가 동시에 돌면 안 된다.** DB가 서로 달라 3-1의 잠금으로도 막지 못한다. 둘 다 실제 결제 키를 가지고 있어서 환불 · 지급 · 푸시가 두 번 나갈 수 있다. 그래서 새 앱은 14번까지 스케줄러를 끈 채로 둔다.

Claude는 이 표를 한 줄씩 진행한다. [사용자] 행에 오면 할 일과 명령을 적어 주고 「끝났다」는 답을 기다린다. 각 행의 확인이 맞지 않으면 다음 행으로 가지 않는다.

| # | 담당 | 할 일 | 확인 |
|---|---|---|---|
| 1 | Claude(`gh`) 또는 사용자 | GitHub Actions `deploy.yml` 비활성화: `gh workflow disable deploy.yml --repo ShowRoomzs/back-end` | 옛 서버로 배포가 나가지 않는다 |
| 2 | 옛 EC2(SSM 있으면 Claude · 승인 뒤, 없으면 사용자) | 옛 앱 정지: `docker update --restart=no showroomz-backend && docker stop -t 90 showroomz-backend` | `docker ps` 에 없음 |
| 3 | 옛 EC2(위와 같음) | 옛 DB 쓰기 잠금: `SET GLOBAL super_read_only=ON;` | 이후 데이터가 바뀌지 않는다 |
| 4 | ①② 옛 EC2(위와 같음) · ③ Claude | 9절 ① ~ ③(새로 덤프 · 전송 · DB 비우고 넣기) | |
| 5 | 사용자 · Claude | 9절 ④ 해시 비교 | **같지 않으면 중단하고 되돌린다** |
| 6 | Claude | S3 마지막 복사(6-2 `sync`) | 오류 0건 |
| 7 | 사용자 | 실제 비밀값 적용: `.\scripts\put-app-secret.ps1 -Mode real`(7-4) | 스크립트가 검사를 통과했다고 출력 · `APP_SCHEDULING_ENABLED=false` |
| 8 | Claude · 서버에서 | 새 앱 띄우기: `bash /opt/showroomz/deploy.sh <리허설에서 쓴 커밋 해시>` | 9절 ⑤의 Claude 목록 · 사용자가 hosts로 로그인 한 번 |
| 9 | Claude · 사용자 DNS | CloudFront 도메인 이동(아래) | `media` 이미지가 열린다 |
| 10 | **사용자** | **계속할지 결정** — 여기까지는 잃는 것 없이 되돌릴 수 있다 | |
| 11 | Claude(Terraform) · 사용자 DNS | 공개: `APP_SG` 에 80 · 443을 `0.0.0.0/0` 으로 허용(apply 승인) → 사용자가 DNS `api` 의 A 레코드를 새 고정 IP로 변경 · hosts 원복 | `nslookup api.showroomz.co.kr 8.8.8.8` 이 새 IP |
| 12 | Claude · 서버에서 | 인증서를 자동 갱신 방식으로 다시 받기(아래) | `certbot renew --dry-run` 성공 |
| 13 | 사용자 | 실제 소액 결제 → 취소 1건 | 포트원 콘솔의 웹훅이 200 |
| 14 | 사용자 → Claude | 스케줄러 켜기: 사용자가 `.\scripts\put-app-secret.ps1 -Mode real -Scheduling` → Claude가 8번 명령을 다시 실행 | 로그에 `스케줄러 잠금 획득` · 배치 오류 없음 |
| 15 | Claude(승인 뒤) | `gh workflow enable deploy.yml` 을 **먼저** 하고 `infra/new-account` 를 `main` 에 병합 · 푸시(꺼진 채 푸시하면 배포가 돌지 않는다) | 자동 배포 성공 |

8번에서 앱이 뜰 때 밀린 Flyway 마이그레이션이 있으면 같이 적용된다. 14번은 무중단으로 바뀐다.

점검 중에 온 포트원 웹훅은 실패로 남는다. 새 서버에서 스케줄러가 돌면 주문 만료 배치와 05:00 결제 대사가 포트원 조회로 맞추지만, **다음 날 아침 어드민에서 점검 시간대 주문을 직접 확인한다.**

**인증서(12번)** — DNS가 새 서버를 가리킨 뒤 한다. 이 설정이 저장돼 이후 자동 갱신된다. 7-6에서 넣은 TXT는 [사용자] 가 지운다.

```bash
# 서버에서
certbot certonly --webroot -w /var/www/html -d api.showroomz.co.kr --cert-name api.showroomz.co.kr \
  --force-renewal --deploy-hook 'systemctl reload nginx'
certbot renew --dry-run
```

**CloudFront 도메인 이동(9번)** — 옛 배포를 끄지 않고 옮길 수 있다. 먼저 [사용자] 가 DNS에 소유 확인용 TXT를 넣는다(리허설 때 미리 넣어 둬도 된다). 그다음 [Claude] 가 `new` 프로필로 아래 명령을 실행한다(Terraform 예외 · A-2).

```
_media.showroomz.co.kr   TXT   "<새 배포>.cloudfront.net"
```
```bash
ETAG=$(aws cloudfront get-distribution-config --id <새 배포 ID> --query ETag --output text)
aws cloudfront update-domain-association --domain media.showroomz.co.kr \
  --target-resource DistributionId=<새 배포 ID> --if-match $ETAG
```

끝나면 [사용자] 가 DNS의 `media` 를 새 배포 주소로 바꾼다. 이 명령은 오래된 AWS CLI(예: 2.24)에는 없다. 리허설 때 `aws cloudfront update-domain-association help` 로 있는지 미리 본다(받은 안내의 2.32 이상이면 있다).

옮긴 직후 [Claude] 는 Terraform의 새 배포에 `aliases = ["media.showroomz.co.kr"]` 와 인증서(`acm_certificate_arn`)를 넣고 plan이 **변경 없음**인지 확인한다. 넣지 않으면 다음 apply가 도메인을 떼어 내 이미지가 전부 깨진다.

### 되돌리기

| 시점 | 방법 | 잃는 것 |
|---|---|---|
| 10번 전 | [Claude] 새 앱을 내린다 → [사용자] 옛 DB `SET GLOBAL super_read_only=OFF; SET GLOBAL read_only=OFF;` → `docker update --restart=always showroomz-backend && docker start showroomz-backend`. `media` 를 옮겼으면 옛 계정에서 같은 방법으로 되가져온다 | 없음 |
| 11번 뒤 | **새 앱을 먼저 내리고**, RDS를 덤프해 옛 DB로 거꾸로 옮긴 뒤 옛 앱을 켠다 | 그 시간만큼 다시 점검 |

11번 뒤에는 되돌리기보다 새 환경에서 고치는 쪽이 보통 빠르다.

## 11. 무중단 배포 운영

### 11-1. 정말 끊기지 않는지 확인

배포하는 동안 내 PC에서 돌린다. 실패가 0이어야 한다. 리허설에서는 `curl` 에 9절 ⑤의 `--resolve` 를 붙인다.

```bash
ok=0; ng=0; end=$((SECONDS+900))
while [ $SECONDS -lt $end ]; do
  code=$(curl -s -o /dev/null -m 5 -w '%{http_code}' https://api.showroomz.co.kr/)
  if [ "$code" = 200 ]; then ok=$((ok+1)); else ng=$((ng+1)); echo "$(date +%T) $code"; fi
  sleep 0.3
done; echo "성공 $ok · 실패 $ng"
```

일부러 깨진 버전도 한 번 배포해 본다(예: 기동할 때 예외를 던지는 커밋을 `infra/new-account` 에서). GitHub Actions는 실패로 끝나고 옛 버전은 계속 응답해야 한다.

### 11-2. DB를 바꿀 때 지킬 것

배포 중에는 **옛 코드와 새 코드가 같은 DB를 함께 쓴다.** 마이그레이션은 새 코드가 뜰 때 먼저 적용되므로, 옛 코드가 깨지는 변경은 두 번에 나눠 배포한다.

| 하려는 것 | 한 번에 하면 | 이렇게 한다 |
|---|---|---|
| 컬럼 추가 | NULL 허용이나 기본값이 있으면 안전 | 그대로 |
| NOT NULL 컬럼 추가(기본값 없음) | 옛 코드의 INSERT 실패 | 기본값과 함께 추가 → 다음 배포에서 기본값 제거 |
| 컬럼 · 테이블 삭제 | 옛 코드의 조회 실패 | 코드에서 먼저 제거해 배포 → **다음 배포**에서 삭제 |
| 이름 변경 | 옛 코드 전부 실패 | 새 컬럼 추가 · 양쪽 쓰기 → 옮기기 → 옛 컬럼 삭제 |
| enum에 값 추가 | 옛 코드가 새 값을 읽다 실패 | 읽는 코드를 먼저 배포 → 쓰는 코드 배포 |
| 큰 테이블 변경 | 잠금으로 API가 멈춤 | `ALGORITHM=INSTANT` 또는 `INPLACE, LOCK=NONE` 명시 |

- **오래 걸리는 마이그레이션은 배포 제한 시간을 늘린다.** `deploy.sh` 는 300초 안에 새 앱이 응답하지 않으면 내린다. 마이그레이션 중간에 내려가면 DB가 반쯤 바뀐 채 남는다. 리허설용 DB에서 시간을 재 보고, 길면 `deploy.sh` 의 `WAIT_SECONDS` 기본값을 올려 배포한다. 900초를 넘기려면 `deploy.yml` 의 `executionTimeout` 과 반복 횟수도 늘린다.
- 이전 버전으로 되돌리는 것은 **앱만**이다. 마이그레이션은 되돌아가지 않는다. 위 규칙을 지키면 옛 코드가 새 DB에서도 돌기 때문에 문제가 없다.

### 11-3. 배포 시각

스케줄러는 옛 앱이 꺼질 때 새 앱으로 넘어간다. 넘어가는 동안(보통 몇 초, 돌던 배치가 있으면 끝날 때까지) 시작 시각이 된 배치는 그 회차를 건너뛴다. 하루 한두 번 도는 배치가 걸리지 않게 아래 시각을 피한다(KST).

- 영업일 **09:50 ~ 10:15** · **13:50 ~ 15:00**(정산 지급 · 이니시스 마감)
- 매일 00:00 ~ 00:10(약관 시행 · 정지 해제) · 04:00 ~ 05:15(정리 · 결제 대사)

10시 지급 배치를 놓치면 14시 회차가 대신 처리한다. **매일 10시 알림(구매확정 D-1 등)은 놓치면 그날 회차가 빠진다.**

배포 중에는 어드민에서 카테고리를 만들거나 바꾸지 않는다(2-2). 이미 바꿨는데 새 앱에서 안 보이면 한 번 더 배포하면 된다.

### 11-4. 자주 쓰는 명령

```bash
# 로그(내 PC · new 프로필) — Claude 는 --follow 대신 --since 로 끊어서 본다
aws logs tail /showroomz/app --since 30m --follow
# ── 아래는 서버에서(Claude 는 scripts/ssm.sh) ──
cat /opt/showroomz/live; docker ps                       # 지금 서비스 중인 쪽
docker logs --tail 200 -f showroomz-$(cat /opt/showroomz/live)
bash /opt/showroomz/deploy.sh <커밋 해시>                 # 이전 버전으로 되돌리기 · 비밀값 바꾼 뒤 다시 띄우기
```

되돌리기도 같은 무중단 절차를 탄다. ECR에 최근 이미지 10개가 남아 있다.

| 증상 | 먼저 볼 것 |
|---|---|
| 「새 앱이 뜨다가 죽었다」 | 함께 출력된 로그의 Flyway · Hibernate `validate` 오류 · 빠진 환경변수 |
| 「응답하지 않았다」 | `my -e "SELECT 1"`(DB 연결) · 메모리(`free -m`) |
| S3 `AccessDenied` | 비밀값에 옛 `AWS_ACCESS_KEY_ID` 가 남아 있음 · 서버의 `HttpPutResponseHopLimit` 이 2인지 |
| GitHub Actions가 `Undeliverable` · 시간 초과 | 서버가 SSM에 연결돼 있는지(Systems Manager → Fleet Manager) |
| 배치가 안 돈다 | 로그에 `스케줄러 잠금 획득` 이 있는지 · `APP_SCHEDULING_ENABLED` |

### 11-5. 서버가 고장 났을 때

DB와 파일은 서버 밖에 있어 서버만 새로 만들면 된다. **리허설 때 한 번 해 보고 시간을 적어 둔다.**

[Claude] 가 아래 순서로 한다. 2번의 apply는 사용자 승인이 필요하다.

1. EC2를 재부팅해 본다(`aws ec2 reboot-instances`). 앱은 자동으로 다시 뜬다.
2. 안 되면 Terraform으로 서버만 새로 만든다: `terraform plan -replace=aws_instance.app -out=tfplan` → 승인 → apply. 고정 IP · 배포 역할 정책 · 서버 역할은 Terraform 참조라 함께 따라온다. (`disable_api_termination` 을 먼저 `false` 로 바꾸는 apply가 필요하다.)
3. 7-2의 서버 준비(`server.env` · `upload-url` · GeoIP는 `INFRA_BUCKET` 에 있다), 7-3의 `my` 를 다시 만든다. 7-3은 비밀번호를 새로 만들므로 7-1의 임시 정책이 다시 필요하고, 끝나면 [사용자] 가 7-4 스크립트를 다시 실행한다. 비밀번호를 바꾸고 싶지 않으면 `/root/db.cnf` 만 `showroomz/prod-db-app` 값으로 다시 쓴다.
4. 배포 파일을 받는다: `aws s3 cp s3://showroomz-infra-<새 계정 ID>/deploy/<커밋 해시>/ /opt/showroomz/ --recursive`
5. 인증서를 받는다: `certbot certonly --standalone -d api.showroomz.co.kr --non-interactive --agree-tos -m <메일> --pre-hook 'systemctl stop nginx' --post-hook 'systemctl start nginx'`. 그다음 7-6 ④의 nginx 설정을 넣고 10절의 인증서 명령으로 자동 갱신 방식으로 바꾼다.
6. `bash /opt/showroomz/deploy.sh <커밋 해시>` → GitHub 변수 `EC2_INSTANCE_ID` 를 새 ID로 바꾼다(`gh variable set`).

DB가 고장 나면 RDS가 보통 자동으로 다시 뜬다. 데이터가 망가졌으면 콘솔의 「특정 시점으로 복원」으로 새 DB를 만들고 `DB_URL` 을 바꿔 배포한다.

## 12. 이전 뒤 정리

**2주 이상 문제가 없으면** 옛 계정을 정리한다. 그 전까지 옛 EC2는 앱을 멈춘 채로 둔다.

1. [사용자] 옛 EC2 `/home/ubuntu/logs` 를 묶어 `INFRA_BUCKET` 에 보관한다(Claude가 `upload-url migration/old-logs.tar.gz` 로 주소를 준다. 수명 주기에 지워지지 않게 Claude가 `archive/` 로 옮긴다).
2. [사용자] 마지막 DB 덤프를 암호화해 AWS 밖에 보관한다. [Claude] `migration/` 아래와 서버의 `/root/dump.sql.gz` 를 전부 지운다.
3. [Claude] 옛 버킷 삭제 전에 6-4 검사를 한 번 더 한다.
4. [Claude(`gh`) 또는 사용자] GitHub Secret `APPLICATION_ENV` · `AWS_ROLE_ARN` · `AWS_S3_BUCKET` 을 지운다(`gh secret delete`).
5. [Claude · Terraform] **`infra/new-account` 브랜치의 배포 권한을 뺀다.** 남겨 두면 이 브랜치에 푸시할 수 있는 사람이 운영 서버에서 root 명령을 실행할 수 있다. 배포 역할의 신뢰 정책을 아래와 같이 바꾸고(Terraform) 브랜치도 지운다.
   ```bash
   . ~/sz.env
   aws iam update-assume-role-policy --role-name showroomz-github-deploy --policy-document '{
    "Version":"2012-10-17","Statement":[{"Effect":"Allow",
     "Principal":{"Federated":"arn:aws:iam::'$ACCOUNT_ID':oidc-provider/token.actions.githubusercontent.com"},
     "Action":"sts:AssumeRoleWithWebIdentity",
     "Condition":{"StringEquals":{"token.actions.githubusercontent.com:aud":"sts.amazonaws.com",
      "token.actions.githubusercontent.com:sub":"repo:ShowRoomzs/back-end:ref:refs/heads/main"}}}]}'
   ```
6. [Claude · back-end 저장소] `appspec.yml` · `scripts/` · 루트의 `docker-compose.yml` 을 지우고, `CLAUDE.md` · `README.md` 의 배포 설명을 고친다. `application.yml` CORS의 옛 IP(`54.180.85.237`)도 뺀다.
7. [사용자] 7-4의 암호화 키를 AWS 밖에 보관했는지 다시 확인한다. 그다음 옛 계정의 EC2 · EIP · 스냅샷 · 버킷 · IAM 키를 지우고, 청구가 0인 것을 확인한 뒤 계정을 닫는다. `aws logout --profile old` 로 root 로그인을 끊고, `$HOME\showroomz-secrets` 의 파일도 지운다.
8. [Claude] RDS 스냅샷 복원을 한 번 해 본다(Terraform 밖의 임시 DB로 만들고 확인 뒤 사용자가 지운다 · 비용은 몇 시간에 $0.1 안쪽). 해 보지 않은 백업은 백업이 아니다.

이번에 하지 않고 남기는 것: 통장 사본 · 사업자등록증을 공개 경로에서 빼기(6-3).

## 부록. 오픈 전후에 할 일

**오픈 전**

- CloudWatch 에이전트로 서버의 메모리 · 디스크 알람을 단다. EC2 기본 지표에는 둘 다 없다. 그 전까지는 `free -m` · `df -h` 로 본다.
- 서버 보안 업데이트와 재부팅 날짜를 정한다(월 1회 새벽 · 1~2분 끊김).

**오픈 뒤에 늘리는 방법**

급한 것부터 하나씩 올린다. 월 비용은 2-3 단가 기준이다.

| 순서 | 할 일 | 더 드는 돈(월) | 얻는 것 |
|---|---|---|---|
| 1 | RDS 사양 `db.t4g.small` → `medium` | +$19 → +$56 | DB 성능. 바꿀 때 몇 분 끊긴다 |
| 2 | RDS 이중화(`modify-db-instance --multi-az`) | DB 요금의 한 배 | DB 고장 때 자동 전환 · 점검 때 끊김이 짧아진다 |
| 3 | 로드밸런서(ALB) + 앱 서버 2대 이상 | +$50 이상 | 서버 한 대가 죽어도 서비스 유지 |

3단계로 갈 때는 ECS Fargate가 낫다. 처음에 짰던 월 $370짜리 구성(ALB · ECS · Multi-AZ)의 명령과 작업 정의가 커밋 `daec6508` 의 이 문서에 그대로 있다: `git show daec6508:dev/66_AWS_계정이전_RDS_무중단배포_매뉴얼.md`. 이번 구성과 달라지는 것은 두 가지다.

- **RDS · S3 · CloudFront · 이미지 저장소는 그대로 쓴다.** 앱 서버만 바뀐다.
- 앱이 항상 2대 이상이면 카테고리 캐시(2-2)와 택배 추적 장애 기록(`IntegrationHealthRegistry`)이 서버마다 달라진다. 옛 문서 3-2의 캐시 갱신 코드를 함께 넣는다. 스케줄러와 지급 잠금은 이번에 넣은 코드(3-1 · 3-2)로 그대로 된다.

## 13. 확인한 것과 못 한 것

**확인했다**(로컬)

- 마이그레이션: V254까지 247개가 MySQL 8.0.44 · 8.4.8에서 통과(12-24), V256까지 249개가 8.4.8에서 통과(12-30)
- 9절의 덤프 → 복원 → 해시 비교: 8.0.44와 8.4.8의 해시가 같음. 복원본에 앱 계정 · `sslMode=REQUIRED` 로 접속해 앱 기동까지 통과(12-24). 데이터는 마이그레이션이 넣는 기초 데이터와 시험용 행뿐이라 **운영 데이터의 양과 시간은 리허설에서 재야 한다**
- 7-7의 CI용 가짜 환경변수만으로 `dbMigrationTest` 통과(`.env` 없이 · 12-24)
- 3절 코드(3-4 제외 · 범위는 3-5에 적음), 6-4 주소 검사
- `deploy.sh`: Docker · AWS를 흉내 낸 명령으로 첫 배포 · 정상 전환 · 기동 실패 · 시간 초과 · nginx 설정 오류 · 전환 뒤 무응답 · 비밀값 조회 실패 · 동시 배포를 돌렸다. 실패하는 경우 모두 옛 앱이 남고 nginx도 옛 앱을 가리켰다(12-30)
- nginx 설정: Windows판 1.28로 전환을 3번 하며 요청 215건을 보냈다. 처리 중이던 4초짜리 요청은 모두 정상으로 끝났고, **새 연결 2건이 끊겼다.** Windows판은 연결을 받는 방식이 Linux와 달라 실제 서버에서 다시 재야 한다 — 9절 ⑥에서 실패가 0인지 꼭 본다
- 새로 쓴 AWS 명령의 인자 형식(실제 호출은 하지 않음), 셸 · YAML · JSON 문법

**확인하지 못했다** — 리허설에서 본다

- 실제 AWS에서의 실행 전부. 옛 계정도 들여다보지 않았고, 저장소의 배포 파일만 보고 썼다
- 12-31에 넣은 Claude Code 실행 방식(A절)의 `scripts/ssm.sh`, `upload-url`, 7-3 DB 계정 스크립트, 7-6 certbot 훅은 문법만 보고 실행해 보지 않았다. 처음 쓸 때 Claude가 결과를 확인하고, 고친 점은 이 문서에 반영한다
- 받은 안내의 `aws login`(CLI 2.32) 자격 증명으로 Terraform AWS Provider가 바로 인증되는지 — 안 되면 `aws configure export-credentials --profile new --format powershell` 로 환경변수를 넣고 실행한다
- 진짜 Docker에서의 `deploy.sh` · `docker-compose.yml` 과 고친 `deploy.yml` 의 실행
- t4g.medium에서 앱 두 개와 Chromium이 겹칠 때의 메모리, db.t4g.micro의 속도
- 앱이 뜨는 데 걸리는 시간. 300초에 가까우면 `WAIT_SECONDS` 를 늘린다
- Windows의 MySQL로 시험했기 때문에 테이블 이름 대소문자 구분(리눅스 · RDS 기본값)은 다르다. CI의 `mysql:8.4` 와 9절 ⑤가 이 부분을 확인한다

참고한 AWS 문서:

- [RDS MySQL 버전과 지원 종료일](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/MySQL.Concepts.VersionMgmt.html)
- [CloudFront 대체 도메인을 다른 배포로 옮기기](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/alternate-domain-names-move-options.html)
- 단가: AWS Price List API 서울 리전(2026-12-24 조회)
