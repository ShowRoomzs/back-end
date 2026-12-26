# 66 AWS 계정 이전 · RDS 분리 · 무중단 배포 매뉴얼

Dec 24, 2026 · @hc

새 AWS 계정으로 옮기면서 DB를 RDS로 분리하고, 배포를 무중단으로 바꾸는 작업 순서다. 위에서 아래로 따라 하면 된다. 코드 기준은 `feat/add` `05d4fa6d`(12-24)이다.

**결론**

- 구조는 **ALB + ECS Fargate + RDS MySQL 8.4(Multi-AZ)** 로 간다. EC2 · docker compose · CodeDeploy는 없앤다.
- 앱은 같은 이미지를 두 역할로 띄운다. **web 2대**(API)와 **worker 1대**(스케줄러)다. 스케줄러와 정산 지급이 「서버는 한 대」를 전제로 짜여 있어서, web만 2대로 늘리고 스케줄러는 한 대로 묶는다.
- **이전 당일에는 점검 시간이 필요하다.** 무중단이 되는 것은 이전이 끝난 뒤의 배포부터다. 점검 길이는 리허설(9절)에서 잰다.
- 코드 변경 5건(3절)을 먼저 넣어야 한다. 이것 없이 web을 2대로 늘리면 푸시가 두 번 가고, 같은 수취자의 지급 전송이 겹칠 수 있다.
- 월 비용은 약 $370이다. Activate $1,000이면 **3개월이 조금 안 된다**(2-3).

## 0. 시작 전에 확인할 것

코드를 보다가 이전과 별개로 급한 것 두 가지를 찾았다. **먼저 확인한다.**

1. **`deploy.zip` 이 공개돼 있는지.** 지금 배포는 운영 `.env` 가 든 `deploy.zip` 을 `secrets.AWS_S3_BUCKET` 버킷 최상위에 올린다. 이 버킷이 이미지 버킷과 같고 CloudFront가 버킷 전체를 내보내면 누구나 받을 수 있다.
   ```bash
   curl -sI https://media.showroomz.co.kr/deploy.zip | head -1
   ```
   `403` · `404` 면 괜찮다. **`200` 이면 유출로 본다** — 파일을 지우고 `.env` 의 키를 전부 새로 발급한다. 단, `PERSONAL_DATA_KEY` 는 그냥 바꾸면 기존 암호화 데이터를 못 읽으므로 재암호화를 따로 계획한다.
2. **`super` / `super` 관리자 계정.** `SuperAdminInitializer` 는 서버가 뜰 때 이메일 `super` 가 없으면 비밀번호 `super` 인 ADMIN을 만든다. 운영에서 비밀번호를 바꿨는지 확인한다. 계정을 지우면 다음 기동 때 다시 생기므로 코드도 고쳐야 한다(3-5).

이전 계획에 필요한 정보도 미리 모은다. 저장소만으로는 알 수 없는 것들이다.

| # | 확인할 것 | 어디서 | 왜 |
|---|---|---|---|
| 1 | `showroomz.co.kr` DNS를 어디서 관리하나(Route 53 · 가비아 등) | 도메인 등록업체 · 옛 계정 Route 53 | 옛 계정 Route 53이면 호스팅 영역도 옮겨야 한다(6-1) |
| 2 | `api.showroomz.co.kr` 의 HTTPS를 누가 처리하나(nginx · ALB · Cloudflare) | 옛 EC2 `sudo ss -ltnp`, 옛 계정 로드밸런서 | 점검 화면과 되돌리기 방법이 달라진다 |
| 3 | 운영 `.env` 원본 | 옛 EC2 `/home/ubuntu/app-deploy/.env` | GitHub Secret `APPLICATION_ENV` 는 다시 볼 수 없다 |
| 4 | DB 크기 · S3 크기 | 4절 명령 | 점검 시간 |
| 5 | 우리 서버 IP를 등록해 둔 곳(스마트택배 · 포트원 · Gmail 등) | 각 콘솔 | 새 고정 IP로 바꿔야 한다. 이니시스는 등록이 필요 없어 보인다(`dev/완료/60_…` Q10) |
| 6 | Activate 크레딧이 붙은 계정 · 만료일 | 결제 콘솔 → Credits | 새 계정에 붙어 있어야 의미가 있다 |

## 1. 지금과 바뀐 뒤

```mermaid
flowchart LR
    U[앱 · 웹 · 포트원 웹훅] --> ALB[ALB<br/>HTTPS]
    ALB --> W1[web 1<br/>스케줄러 끔]
    ALB --> W2[web 2<br/>스케줄러 끔]
    W1 & W2 & WK[worker 1대<br/>스케줄러 켬] --> RDS[(RDS MySQL 8.4<br/>Multi-AZ)]
    W1 & W2 & WK --> NAT[NAT<br/>고정 IP] --> EXT[포트원 · 이니시스 · FCM · Gmail]
    W1 & W2 & WK --> S3[(S3)]
    CF[CloudFront<br/>media.showroomz.co.kr] --> S3
```

| 항목 | 지금 | 바뀐 뒤 |
|---|---|---|
| 앱 | EC2 1대 · docker compose | ECS Fargate(ARM64) web 2 + worker 1 |
| DB | 같은 EC2의 MySQL 8.0 컨테이너 | RDS MySQL 8.4 · 자동 백업 14일 |
| 배포 | CodeDeploy가 컨테이너를 내렸다 다시 올림(**끊김**) | ECS가 새 web을 띄우고 확인한 뒤 옛 web을 내림 |
| 실패하면 | 수동 복구 | 자동으로 이전 버전 복귀 |
| 비밀값 | GitHub Secret → `deploy.zip` → EC2 `.env` | Secrets Manager |
| 로그 | EC2 `/home/ubuntu/logs/app.log` | CloudWatch Logs |

## 2. 이렇게 정한 이유

### 2-1. MySQL 8.0이 아니라 8.4

RDS의 MySQL 8.0은 2026-07-31에 표준 지원이 끝났다. 지금 8.0으로 만들면 연장 지원 요금이 vCPU당 시간당 $0.12 붙는다. 2 vCPU 한 대에 월 $175쯤이다. 8.4로 간다.

로컬에서 확인했다(12-24). 마이그레이션 247개(V254까지)가 8.4.8에 처음부터 그대로 적용됐고, 8.0.44에서 뜬 덤프를 8.4.8에 넣은 뒤에도 앱의 Flyway · Hibernate `validate` 검사가 통과했다.

### 2-2. 스케줄러를 한 대로 묶는 이유

`@Scheduled` 메서드가 47개다. 대부분은 행 잠금이나 조건부 UPDATE로 중복을 막지만, 아래는 서버가 2대면 깨진다.

| 코드 | 2대가 되면 | 대응 |
|---|---|---|
| `NotificationMaintenanceService#sendDue` | 대기 푸시를 잠금 없이 읽고 보낸다 → **푸시 2번** | worker 1대 |
| `MarketingConsentReconfirmService#notice` | 같은 사람에게 동의 재확인 통지 2번 | worker 1대 |
| `SettlementPayoutGroupService#submit` | 수취자별 전송 순서를 **JVM 잠금**으로 지킨다. 어드민의 지급 보류(web)와 지급 배치(worker)가 겹치면 PG 금액과 우리 기록이 어긋날 수 있다 | DB 잠금(3-3) |
| `CategoryHierarchyService` | 카테고리 캐시가 서버마다 따로다. 한 대에서 만든 카테고리를 다른 대는 「없음」으로 답한다 | 1분마다 갱신(3-2) |
| `IntegrationHealthRegistry` | 택배 추적 장애 기록이 메모리에 있다. worker만 알고 web(어드민 홈)은 항상 「정상」으로 보인다 | 알려진 제한 · 이전 뒤 DB로 옮긴다(12절) |

47개에 분산 잠금(ShedLock)을 붙이는 방법도 있다. 하지만 고칠 곳이 많고, 지금은 스레드 하나가 차례로 돌리던 정산 배치들이 서버 사이에서 겹칠 수 있다. worker를 한 대로 두면 지금 동작이 그대로 유지된다.

대신 **배포하는 동안 worker는 몇 분 멈춘다**(옛 worker를 완전히 내린 뒤 새로 띄운다). 지금 배포도 똑같이 멈추므로 나빠지는 것은 아니다. API는 멈추지 않는다.

### 2-3. 비용(서울 리전 · 온디맨드 · 월 730시간)

| 항목 | 단가 | 월 |
|---|---|---|
| Fargate ARM 1 vCPU · 4GB × 3 | $0.03725/vCPU시 · $0.00409/GB시 | $117 |
| RDS db.t4g.medium Multi-AZ | $0.203/시 | $148 |
| RDS gp3 50GB Multi-AZ | $0.262/GB | $13 |
| NAT Gateway 1개 | $0.059/시 + $0.059/GB | $43 + 전송량 |
| ALB | $0.0225/시 + LCU | $16 + 사용량 |
| 공인 IP · 로그 · 비밀값 · S3 · CloudFront | 어림 | $30 안팎 |
| **합계** | | **약 $370** |

$1,000 ÷ $370 ≈ 2.7개월이다. 그 뒤에는 카드로 청구된다. 오래 쓰고 싶으면 정식 오픈 전까지 RDS만 Single-AZ로 둔다. 월 $80이 줄고, 나중에 `modify-db-instance --multi-az` 로 바꿀 수 있다. 5-1에서 예산 알림을 꼭 건다.

## 3. 코드 변경 — 이전 전에 먼저 배포

이 절은 옛 서버에서도 그대로 동작한다. **이전 전에 `main` 에 배포해 며칠 돌려 본다.** 기본값이 지금과 같아서(스케줄러 켜짐) 서버 한 대에서는 동작이 바뀌지 않는다.

### 3-1. 스케줄러 스위치

`ShowroomzApplication` 에서 `@EnableScheduling` 과 import를 지우고 새 파일을 만든다.

```java
// global/config/SchedulingConfig.java
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
```

`SanctionAutoReleaseScheduler` 는 기동할 때도 한 번 돈다. web 2대가 동시에 뜨면 겹치므로 막는다.

```java
@Value("${app.scheduling.enabled:true}")
private boolean schedulingEnabled;

@EventListener(ApplicationReadyEvent.class)
public void onStartup() {
    if (!schedulingEnabled) {
        return;
    }
    tick();
}
```

`TermsEffectuationScheduler` 의 기동 보정은 멱등이라 그대로 둔다.

### 3-2. 서버별 캐시 갱신

스케줄러를 끈 web에서도 돌아야 하므로 `@Scheduled` 를 쓰지 않는다.

```java
// global/config/LocalCacheRefresher.java
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.local-cache-refresh", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LocalCacheRefresher {

    private final CategoryHierarchyService categoryHierarchyService;
    private final BusinessHolidayLoader businessHolidayLoader;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("local-cache").daemon().factory());

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        executor.scheduleWithFixedDelay(this::refresh, 60, 60, TimeUnit.SECONDS);
    }

    void refresh() {
        try {
            categoryHierarchyService.refreshCategoryHierarchy();
            businessHolidayLoader.refresh();
        } catch (RuntimeException e) {
            log.warn("로컬 캐시 갱신 실패 — 직전 값을 유지합니다: {}", e.getMessage());
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
```

### 3-3. 지급 전송 잠금을 DB로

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

### 3-4. 종료할 때 하던 일을 끝내기 · 설정 정리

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
- `aws.s3.access-key` · `secret-key` 두 줄을 지운다. 코드가 쓰지 않는 값이고, 새 환경은 키 대신 IAM 역할을 쓴다.

### 3-5. 기본 관리자 계정

`SuperAdminInitializer` 의 고정 비밀번호를 없앤다. 운영에 ADMIN 계정이 이미 있으면 클래스를 지우는 것이 가장 낫다. 로컬에서 필요하면 `@Profile("local")` 을 붙인다.

### 3-6. 테스트

`@IntegrationTest` 의 `properties` 에 두 줄을 넣는다. H2에는 `GET_LOCK` 이 없다.

```java
"app.local-cache-refresh.enabled=false",
"settlement.payout.db-lock-enabled=false",
```

```
./gradlew test --tests '*SettlementPayoutSafetyIntegrationTest' --tests '*SettlementInicisSeamScenarioIntegrationTest' --tests '*PayoutGroupPlannerTest' --tests '*AdminBrandSanctionIntegrationTest'
```

3-1 ~ 3-4 · 3-6은 복사본에 적용해 돌려 봤다(12-24). 위 테스트 55건이 통과했고, MySQL 8.4에서 스케줄러가 꺼지는 것과 다른 연결이 같은 수취자 잠금을 못 잡는 것을 확인했다. **저장소에는 아직 넣지 않았다.**

## 4. 옛 계정 조사

옛 EC2에서 실행한다. 읽기만 한다.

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
```

적어 둘 것과 판단:

- **앱 시간대가 UTC가 아니면 멈춘다.** 저장 시각의 기준이라 바꾸면 기한이 전부 어긋난다. Dockerfile의 바탕 이미지(Playwright)가 로스앤젤레스 시간대로 빌드돼 있어 확인이 필요하다. UTC가 아니면 7-3의 `-Duser.timezone` 을 나온 값에 맞춘다.
- `PERSONAL_DATA_KEY` 가 `.env` 에 없으면 암호화 키를 `TOKEN_SECRET` 에서 만들어 쓰고 있다는 뜻이다. 그러면 **`TOKEN_SECRET` 도 절대 바꾸면 안 된다.**

S3 · CloudFront 설정은 옛 계정 CloudShell에서 저장한다.

```bash
OLD_BUCKET=<옛 버킷>
aws s3 ls s3://$OLD_BUCKET --recursive --summarize | tail -2
aws s3api get-bucket-cors --bucket $OLD_BUCKET > cors.json; cat cors.json
aws s3api get-bucket-policy --bucket $OLD_BUCKET --query Policy --output text
aws s3api get-bucket-lifecycle-configuration --bucket $OLD_BUCKET
aws cloudfront list-distributions --query 'DistributionList.Items[].[Id,DomainName,Aliases.Items[0]]' --output table
aws cloudfront get-distribution-config --id <배포 ID> > cf-old.json
```

## 5. 새 계정 기본 설정

### 5-1. 계정

1. 루트 계정에 MFA를 켜고, 이후에는 관리자 사용자로만 작업한다.
2. 결제 콘솔에서 Activate 크레딧이 **이 계정에** 보이는지 확인한다.
3. Budgets에서 월 $400 예산을 만들고 50% · 80% · 100% 메일 알림을 건다. 크레딧 차감 전 금액으로 보도록 「크레딧 제외」를 고른다.
4. 리전은 전부 **서울(ap-northeast-2)** 이다. CloudFront 인증서만 버지니아(us-east-1)다.

이후 명령은 새 계정의 **CloudShell**에서 실행한다. CloudShell이 끊겨도 값을 잃지 않게 파일에 모아 둔다.

```bash
cat > ~/sz.env <<'E'
export AWS_REGION=ap-northeast-2
export ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
export MEDIA_BUCKET=showroomz-media-$ACCOUNT_ID
export INFRA_BUCKET=showroomz-infra-$ACCOUNT_ID
E
. ~/sz.env; echo $ACCOUNT_ID
```

### 5-2. 네트워크

VPC 콘솔 → **VPC 생성 → 「VPC 등」** 마법사가 가장 빠르다.

| 항목 | 값 |
|---|---|
| 이름 · CIDR | `showroomz` · `10.0.0.0/16` |
| 가용 영역 | 2개(2a · 2c) |
| 퍼블릭 / 프라이빗 서브넷 | 2개 / 2개 |
| NAT 게이트웨이 | 1개 AZ |
| VPC 엔드포인트 | S3 게이트웨이(무료 · NAT 비용 절감) |

만들어진 값을 `sz.env` 에 추가한다. NAT의 공인 IP가 우리 서버의 새 **고정 IP**다. 0절 5번에서 찾은 곳에 등록한다.

```bash
cat >> ~/sz.env <<'E'
export VPC=vpc-xxxx
export PUB1=subnet-xxxx PUB2=subnet-xxxx
export PRI1=subnet-xxxx PRI2=subnet-xxxx
E
. ~/sz.env
aws ec2 describe-nat-gateways --filter Name=vpc-id,Values=$VPC \
  --query 'NatGateways[].NatGatewayAddresses[].PublicIp' --output text
```

보안 그룹 4개를 만든다.

```bash
sg(){ aws ec2 create-security-group --group-name $1 --description "$2" --vpc-id $VPC --query GroupId --output text; }
ALB_SG=$(sg showroomz-alb "ALB"); APP_SG=$(sg showroomz-app "ECS tasks")
DB_SG=$(sg showroomz-db "RDS");   BASTION_SG=$(sg showroomz-bastion "DB work host")
echo "export ALB_SG=$ALB_SG APP_SG=$APP_SG DB_SG=$DB_SG BASTION_SG=$BASTION_SG" >> ~/sz.env

aws ec2 authorize-security-group-ingress --group-id $APP_SG --protocol tcp --port 8080 --source-group $ALB_SG
aws ec2 authorize-security-group-ingress --group-id $DB_SG --protocol tcp --port 3306 --source-group $APP_SG
aws ec2 authorize-security-group-ingress --group-id $DB_SG --protocol tcp --port 3306 --source-group $BASTION_SG
# 공개 전까지는 내 PC 에서만 접속한다
aws ec2 authorize-security-group-ingress --group-id $ALB_SG --protocol tcp --port 443 --cidr <내 IP>/32
```

### 5-3. RDS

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
  --engine mysql --engine-version <위에서 나온 최신> --db-instance-class db.t4g.medium --multi-az \
  --storage-type gp3 --allocated-storage 50 --max-allocated-storage 200 --storage-encrypted \
  --master-username admin --manage-master-user-password \
  --db-subnet-group-name showroomz --vpc-security-group-ids $DB_SG --no-publicly-accessible \
  --db-parameter-group-name showroomz-mysql84 \
  --backup-retention-period 14 --preferred-backup-window 18:00-18:30 \
  --preferred-maintenance-window sun:18:30-sun:19:00 \
  --enable-cloudwatch-logs-exports error slowquery --deletion-protection
aws rds wait db-instance-available --db-instance-identifier showroomz-prod
```

- 백업 시각은 KST 03:00, 점검은 월요일 KST 03:30이다. 04시부터 도는 정리 배치와 겹치지 않는다.
- **시간대는 UTC를 유지한다.** `Asia/Seoul` 로 바꾸면 DB가 채우는 시각이 9시간 어긋난다.
- 4절에서 적은 `sql_mode` 가 새 DB와 다르면 파라미터 그룹에 옛 값을 넣는다. 다르면 지금 되던 쿼리가 실패할 수 있다.

### 5-4. DB 작업용 서버(bastion)

RDS는 외부에서 접속할 수 없다. 작업용 EC2를 두고 SSM으로 들어간다(열린 포트 없음).

```bash
aws iam create-role --role-name showroomz-bastion --assume-role-policy-document \
 '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"ec2.amazonaws.com"},"Action":"sts:AssumeRole"}]}'
aws iam attach-role-policy --role-name showroomz-bastion --policy-arn arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore
aws iam create-instance-profile --instance-profile-name showroomz-bastion
aws iam add-role-to-instance-profile --instance-profile-name showroomz-bastion --role-name showroomz-bastion
sleep 10
aws ec2 run-instances --instance-type t4g.small --subnet-id $PRI1 --security-group-ids $BASTION_SG \
  --iam-instance-profile Name=showroomz-bastion \
  --image-id resolve:ssm:/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-arm64 \
  --block-device-mappings 'DeviceName=/dev/xvda,Ebs={VolumeSize=50,VolumeType=gp3,Encrypted=true}' \
  --user-data $'#!/bin/bash\ndnf install -y docker\nsystemctl enable --now docker' \
  --tag-specifications 'ResourceType=instance,Tags=[{Key=Name,Value=showroomz-bastion}]' \
  --query 'Instances[0].InstanceId' --output text
```

접속은 `aws ssm start-session --target <인스턴스 ID>` 다. 들어가서 앱 전용 DB와 계정을 만든다. 관리자 비밀번호는 Secrets Manager의 `rds!db-…` 에 있다.

```bash
sudo -i
export RDS=<RDS 엔드포인트>
docker run --rm -it mysql:8.4 mysql -h $RDS -u admin -p --ssl-mode=REQUIRED
```
```sql
CREATE DATABASE showroomz CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'showroomz_app'@'%' IDENTIFIED BY '<긴 임의 비밀번호>';
GRANT ALL PRIVILEGES ON showroomz.* TO 'showroomz_app'@'%';
```

이전이 끝나면 bastion은 **중지**해 두고 필요할 때만 켠다. 내 PC의 DB 도구로 붙을 때는 포트 포워딩을 쓴다(Session Manager 플러그인 필요).

```bash
aws ssm start-session --target <인스턴스 ID> --document-name AWS-StartPortForwardingSessionToRemoteHost \
  --parameters "host=<RDS 엔드포인트>,portNumber=3306,localPortNumber=13306"
```

## 6. 도메인 · 파일

### 6-1. DNS와 인증서

- DNS가 **옛 계정 Route 53**에 있으면 새 계정에 같은 이름의 호스팅 영역을 만들고 레코드를 전부 복사한 뒤, 등록업체에서 네임서버를 바꾼다. 네임서버 변경은 퍼지는 데 최대 이틀이 걸리므로 **이전 1주 전**에 끝낸다. 그동안 두 영역의 내용은 같아야 한다.
- 다른 곳에 있으면 옮길 필요가 없다.
- 이전 하루 전까지 `api` · `media` 레코드의 TTL을 60초로 낮춘다.

인증서는 계정 사이에 옮길 수 없다. 새로 발급하고, 출력된 CNAME을 DNS에 추가한다. 갱신에도 쓰이니 지우지 않는다.

```bash
aws acm request-certificate --domain-name api.showroomz.co.kr --validation-method DNS
aws acm request-certificate --domain-name media.showroomz.co.kr --validation-method DNS --region us-east-1
```

### 6-2. S3

버킷 이름은 전 세계에서 하나뿐이라 같은 이름을 쓸 수 없다. 저장된 이미지 주소는 `https://media.showroomz.co.kr/...` 이므로 도메인만 유지하면 그대로 열린다(예외는 6-4에서 찾는다).

```bash
. ~/sz.env
for b in $MEDIA_BUCKET $INFRA_BUCKET; do
  aws s3api create-bucket --bucket $b --create-bucket-configuration LocationConstraint=$AWS_REGION
done
# cors.json 은 4절에서 저장한 파일 — 브라우저가 S3 에 직접 올리므로 꼭 필요하다
aws s3api put-bucket-cors --bucket $MEDIA_BUCKET --cors-configuration file://cors.json
```

`INFRA_BUCKET` 은 GeoIP 파일과 이전용 덤프만 둔다. 외부에 공개하지 않는다.

옛 버킷 정책에 새 계정의 읽기를 허용한다(옛 계정에서 · 기존 정책이 있으면 Statement만 추가).

```json
{
  "Sid": "MigrationRead",
  "Effect": "Allow",
  "Principal": { "AWS": "arn:aws:iam::<새 계정 ID>:root" },
  "Action": ["s3:ListBucket", "s3:GetObject", "s3:GetObjectTagging"],
  "Resource": ["arn:aws:s3:::<옛 버킷>", "arn:aws:s3:::<옛 버킷>/*"]
}
```

새 계정에서 복사한다. 여러 번 돌려도 바뀐 것만 옮긴다. 이전 당일에 한 번 더 돌린다.

```bash
aws s3 sync s3://<옛 버킷> s3://$MEDIA_BUCKET --exclude "deploy.zip" --copy-props metadata-directive
```

### 6-3. CloudFront

콘솔에서 새 배포를 만든다. 캐시 정책 · 응답 헤더는 4절의 `cf-old.json` 과 맞춘다.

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

`https://<새 배포>.cloudfront.net/uploads/...` 로 이미지 하나를 열어 본다. `contracts/` 아래 파일은 403이어야 한다.

> `uploads/` 에는 가입 때 받은 통장 사본 · 사업자등록증(`uploads/creator_document/` · `uploads/signup_document/`)도 들어 있다. 지금도 주소를 알면 열리는 구조다. 이번 이전 범위는 아니지만 따로 고칠 것으로 남긴다(12절).

### 6-4. 옛 주소가 DB에 남아 있는지

`media.showroomz.co.kr` 이 아닌 주소(S3 직접 주소 · `xxxx.cloudfront.net`)로 저장된 이미지는 옛 계정을 지우는 순간 깨진다. 리허설 DB에서 찾는다(bastion).

```bash
cat > ~/db.cnf <<'E'
[client]
host=<RDS 엔드포인트>
user=showroomz_app
password=<비밀번호>
ssl-mode=REQUIRED
E
chmod 600 ~/db.cnf
my(){ docker run --rm -i -v ~/db.cnf:/db.cnf:ro mysql:8.4 mysql --defaults-extra-file=/db.cnf showroomz -N "$@"; }

my -e "SET SESSION group_concat_max_len=10000000;
SELECT GROUP_CONCAT(CONCAT('SELECT ''', table_name, '.', column_name, ''' c, COUNT(*) n FROM \`', table_name,
  '\` WHERE CAST(\`', column_name, '\` AS CHAR) REGEXP ''amazonaws[.]com|cloudfront[.]net|showroomz[.]shop''') SEPARATOR ' UNION ALL ')
FROM information_schema.columns
WHERE table_schema='showroomz' AND data_type IN ('varchar','text','mediumtext','longtext','json')
  AND table_name <> 'flyway_schema_history'" > scan.sql
( echo "SELECT * FROM ("; cat scan.sql; echo ") t WHERE n > 0;" ) | my
```

아무것도 안 나오면 끝이다. 나오면 **새 마이그레이션**으로 주소를 바꾼다. `V222__domain_showroomz_shop_to_co_kr.sql` 이 같은 일을 한 예다. 기존 파일은 고치지 않는다.

## 7. 앱 — ECS

### 7-1. 비밀값

옛 EC2의 `.env` 를 CloudShell에 올려(작업 → 파일 업로드, 이름 `prod.env`) JSON으로 바꾼다.

```bash
cat > env2secret.py <<'E'
import json, sys
SKIP = {"AWS_ACCESS_KEY_ID", "AWS_SECRET_ACCESS_KEY", "AWS_SESSION_TOKEN", "AWS_ACCOUNT_ID",
        "AWS_REGION", "ECR_REPO_NAME", "IMAGE_NAME"}
out, empty = {}, []
for line in open(sys.argv[1], encoding="utf-8-sig"):
    line = line.strip()
    if not line or line.startswith("#") or "=" not in line:
        continue
    key, value = (part.strip() for part in line.split("=", 1))
    if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
        value = value[1:-1]
    if key in SKIP:
        continue
    if value:
        out[key] = value
    else:
        empty.append(key)
json.dump(out, open("secret.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
print("담은 키:", ", ".join(sorted(out)))
print("값이 비어 뺀 키:", ", ".join(empty) or "없음")
E
python3 env2secret.py prod.env
```

`secret.json` 에서 아래 값을 새 환경에 맞게 고친다. **나머지는 그대로 둔다.**

| 키 | 새 값 |
|---|---|
| `DB_URL` | `jdbc:mysql://<RDS 엔드포인트>:3306/showroomz?sslMode=REQUIRED&serverTimezone=<4절에서 적은 값 그대로>&characterEncoding=UTF-8` |
| `DB_USERNAME` · `DB_PASSWORD` | `showroomz_app` · 5-4에서 정한 비밀번호 |
| `AWS_S3_BUCKET` | `MEDIA_BUCKET` 값 |
| `AWS_CLOUDFRONT_DOMAIN` | `media.showroomz.co.kr`(그대로) |
| `TOKEN_SECRET` · `PERSONAL_DATA_KEY` | **절대 바꾸지 않는다.** 로그인이 풀리고, 암호화된 주민번호를 못 읽는다 |

**리허설 동안에는 외부 연동을 끈다.** 운영 데이터 복사본으로 실제 환불 · 지급 · 푸시가 나가면 안 된다. 원래 값은 `secret.real.json` 으로 보관했다가 이전 당일에 넣는다.

```bash
cp secret.json secret.real.json
python3 - <<'E'
import json
s = json.load(open("secret.json"))
s.update(PORTONE_ENABLED="false", PORTONE_IDENTITY_ENABLED="false", SETTLEMENT_PAYOUT_MODE="SIMULATED",
         FCM_ENABLED="false", DELIVERY_TRACKER_ENABLED="false", SETTLEMENT_LAUNCH_GATE_ENABLED="false",
         MAIL_USERNAME="disabled", MAIL_PASSWORD="disabled")
json.dump(s, open("secret.rehearsal.json", "w"), ensure_ascii=False)
E
aws secretsmanager create-secret --name showroomz/prod --secret-string file://secret.rehearsal.json
```

두 파일의 **키 목록은 같아야 한다.** `secret.real.json` 에 없는 키(`FCM_ENABLED` 등)는 운영값으로 추가한다. ECS는 목록에 적힌 키가 비밀값에 없으면 컨테이너를 띄우지 못한다.

끝나면 `prod.env` 는 지우고, `secret.real.json` 은 이전이 끝난 뒤 지운다.

### 7-2. 역할 · ECR · 클러스터

```bash
. ~/sz.env
SECRET_ARN=$(aws secretsmanager describe-secret --secret-id showroomz/prod --query ARN --output text)
echo "export SECRET_ARN=$SECRET_ARN" >> ~/sz.env
TRUST='{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"ecs-tasks.amazonaws.com"},"Action":"sts:AssumeRole"}]}'

# 컨테이너를 띄우는 역할 — 이미지 · 로그 · 비밀값
aws iam create-role --role-name showroomz-ecs-execution --assume-role-policy-document "$TRUST"
aws iam attach-role-policy --role-name showroomz-ecs-execution \
  --policy-arn arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy
aws iam put-role-policy --role-name showroomz-ecs-execution --policy-name secrets --policy-document \
 '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Action":"secretsmanager:GetSecretValue","Resource":"'$SECRET_ARN'"}]}'

# 앱이 쓰는 역할 — S3 · ECS Exec
aws iam create-role --role-name showroomz-ecs-task --assume-role-policy-document "$TRUST"
aws iam put-role-policy --role-name showroomz-ecs-task --policy-name app --policy-document '{
 "Version":"2012-10-17","Statement":[
  {"Effect":"Allow","Action":["s3:GetObject","s3:PutObject","s3:DeleteObject"],"Resource":"arn:aws:s3:::'$MEDIA_BUCKET'/*"},
  {"Effect":"Allow","Action":"s3:ListBucket","Resource":"arn:aws:s3:::'$MEDIA_BUCKET'"},
  {"Effect":"Allow","Action":["ssmmessages:CreateControlChannel","ssmmessages:CreateDataChannel","ssmmessages:OpenControlChannel","ssmmessages:OpenDataChannel"],"Resource":"*"}]}'

aws ecr create-repository --repository-name showroomz-backend --image-scanning-configuration scanOnPush=true
aws ecr put-lifecycle-policy --repository-name showroomz-backend --lifecycle-policy-text \
 '{"rules":[{"rulePriority":1,"selection":{"tagStatus":"any","countType":"imageCountMoreThan","countNumber":30},"action":{"type":"expire"}}]}'
aws logs create-log-group --log-group-name /ecs/showroomz
aws logs put-retention-policy --log-group-name /ecs/showroomz --retention-in-days 90
aws iam create-service-linked-role --aws-service-name ecs.amazonaws.com 2>/dev/null
aws ecs create-cluster --cluster-name showroomz --settings name=containerInsights,value=enabled
```

`s3:ListBucket` 을 빼면 없는 파일을 확인할 때 404 대신 403이 와서 첨부 검증이 다르게 동작한다.

GeoIP 파일은 옛 EC2 `/home/ubuntu/geoip/GeoLite2-City.mmdb` 를 받아 `s3://$INFRA_BUCKET/geoip/GeoLite2-City.mmdb` 에 올린다.

### 7-3. 저장소에 넣을 파일(이전용 브랜치)

3절과 달리 **옛 배포를 깨므로 이전 당일까지 `main` 에 합치지 않는다.** 브랜치 이름은 `infra/new-account` 로 한다.

**`deploy/ecs/task-definition.json`** — web과 worker가 같이 쓴다.

```json
{
  "family": "showroomz-__ROLE__",
  "requiresCompatibilities": ["FARGATE"],
  "networkMode": "awsvpc",
  "cpu": "1024",
  "memory": "4096",
  "runtimePlatform": { "cpuArchitecture": "ARM64", "operatingSystemFamily": "LINUX" },
  "executionRoleArn": "arn:aws:iam::__ACCOUNT_ID__:role/showroomz-ecs-execution",
  "taskRoleArn": "arn:aws:iam::__ACCOUNT_ID__:role/showroomz-ecs-task",
  "containerDefinitions": [
    {
      "name": "app",
      "image": "__IMAGE__",
      "essential": true,
      "portMappings": [{ "containerPort": 8080, "protocol": "tcp" }],
      "stopTimeout": 120,
      "linuxParameters": { "initProcessEnabled": true },
      "environment": [
        { "name": "APP_SCHEDULING_ENABLED", "value": "__SCHEDULING__" },
        { "name": "JAVA_TOOL_OPTIONS", "value": "-Xms1g -Xmx2g -XX:MaxMetaspaceSize=384m -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC" }
      ],
      "secrets": [],
      "healthCheck": {
        "command": ["CMD-SHELL", "wget -qO- http://localhost:8080/ > /dev/null || exit 1"],
        "interval": 15, "timeout": 5, "retries": 4, "startPeriod": 300
      },
      "logConfiguration": {
        "logDriver": "awslogs",
        "options": {
          "awslogs-group": "/ecs/showroomz",
          "awslogs-region": "ap-northeast-2",
          "awslogs-stream-prefix": "__ROLE__"
        }
      }
    }
  ]
}
```

`secrets` 는 비밀값의 키 목록으로 채운다. 값은 들어가지 않으므로 커밋해도 된다.

```bash
jq --arg arn "$SECRET_ARN" --slurpfile s secret.rehearsal.json \
  '.containerDefinitions[0].secrets = ($s[0] | keys | map({name: ., valueFrom: ($arn + ":" + . + "::")}))' \
  task-definition.json > out.json && mv out.json task-definition.json
```

> 앞으로 **환경변수를 추가할 때는 Secrets Manager와 이 파일의 `secrets` 두 곳에 넣는다.** GitHub의 `APPLICATION_ENV` 는 더 이상 쓰지 않는다.

**`Dockerfile`** — `COPY ${JAR_FILE} app.jar` 아래에 한 줄 추가한다. ENTRYPOINT는 그대로 둔다(자바가 종료 신호를 직접 받는다).

```dockerfile
COPY GeoLite2-City.mmdb /geoip/GeoLite2-City.mmdb
```

### 7-4. GitHub Actions

새 계정에 GitHub 로그인 연결(OIDC)과 배포 역할을 만든다.

```bash
aws iam create-open-id-connect-provider --url https://token.actions.githubusercontent.com --client-id-list sts.amazonaws.com
aws iam create-role --role-name showroomz-github-deploy --assume-role-policy-document '{
 "Version":"2012-10-17","Statement":[{"Effect":"Allow",
  "Principal":{"Federated":"arn:aws:iam::'$ACCOUNT_ID':oidc-provider/token.actions.githubusercontent.com"},
  "Action":"sts:AssumeRoleWithWebIdentity",
  "Condition":{"StringEquals":{"token.actions.githubusercontent.com:aud":"sts.amazonaws.com",
   "token.actions.githubusercontent.com:sub":["repo:ShowRoomzs/back-end:ref:refs/heads/main","repo:ShowRoomzs/back-end:ref:refs/heads/infra/new-account"]}}}]}'
aws iam put-role-policy --role-name showroomz-github-deploy --policy-name deploy --policy-document '{
 "Version":"2012-10-17","Statement":[
  {"Effect":"Allow","Action":["ecr:GetAuthorizationToken","ecs:RegisterTaskDefinition","ecs:DescribeTaskDefinition"],"Resource":"*"},
  {"Effect":"Allow","Action":["ecr:BatchCheckLayerAvailability","ecr:InitiateLayerUpload","ecr:UploadLayerPart","ecr:CompleteLayerUpload","ecr:PutImage","ecr:BatchGetImage","ecr:GetDownloadUrlForLayer"],"Resource":"arn:aws:ecr:ap-northeast-2:'$ACCOUNT_ID':repository/showroomz-backend"},
  {"Effect":"Allow","Action":["ecs:UpdateService","ecs:DescribeServices"],"Resource":"arn:aws:ecs:ap-northeast-2:'$ACCOUNT_ID':service/showroomz/*"},
  {"Effect":"Allow","Action":"iam:PassRole","Resource":["arn:aws:iam::'$ACCOUNT_ID':role/showroomz-ecs-execution","arn:aws:iam::'$ACCOUNT_ID':role/showroomz-ecs-task"]},
  {"Effect":"Allow","Action":"s3:GetObject","Resource":"arn:aws:s3:::'$INFRA_BUCKET'/geoip/*"}]}'
```

GitHub 저장소 → Settings → Secrets and variables → Actions → **Variables** 에 `AWS_ACCOUNT_ID`(새 계정 ID)를 추가한다. 옛 배포가 쓰는 Secret은 이전이 끝날 때까지 건드리지 않는다.

`.github/workflows/deploy.yml` 을 고친다. Flyway 무결성 검사와 Discord 알림은 그대로 두고 나머지를 바꾼다.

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

    - name: GeoIP 파일
      run: aws s3 cp s3://showroomz-infra-${{ vars.AWS_ACCOUNT_ID }}/geoip/GeoLite2-City.mmdb .

    # ... ECR 로그인 · QEMU · Buildx 그대로. 이미지 태그는 커밋 해시 하나만 쓴다(latest 삭제) ...

    - name: ECS 배포
      env:
        IMAGE: ${{ steps.login-ecr.outputs.registry }}/${{ env.ECR_REPOSITORY }}:${{ github.sha }}
        ACCOUNT_ID: ${{ vars.AWS_ACCOUNT_ID }}
      run: |
        set -euo pipefail
        deploy() {
          role=$1; scheduling=$2; service=showroomz-$role
          sed -e "s#__ROLE__#$role#g" -e "s#__SCHEDULING__#$scheduling#g" \
              -e "s#__IMAGE__#$IMAGE#g" -e "s#__ACCOUNT_ID__#$ACCOUNT_ID#g" \
              deploy/ecs/task-definition.json > td-$role.json
          arn=$(aws ecs register-task-definition --cli-input-json file://td-$role.json \
                --query taskDefinition.taskDefinitionArn --output text)
          aws ecs update-service --cluster showroomz --service $service --task-definition $arn > /dev/null
          echo "$service → $arn"
          aws ecs wait services-stable --cluster showroomz --services $service \
            || aws ecs wait services-stable --cluster showroomz --services $service
          # 실패하면 ECS 가 이전 버전으로 되돌린다 — 그때도 stable 이므로 버전을 직접 비교한다
          live=$(aws ecs describe-services --cluster showroomz --services $service \
                 --query 'services[0].taskDefinition' --output text)
          [ "$live" = "$arn" ] || { echo "::error::$service 배포 실패 — 이전 버전으로 복귀함: $live"; exit 1; }
        }
        deploy web false      # web 이 실패하면 worker 는 건드리지 않는다
        deploy worker true
```

`Zip deployment files` · `AWS CodeDeploy 실행` 단계는 삭제한다. Discord 알림은 지금 성공 · 실패를 구분하지 않으니 메시지에 `${{ job.status }}` 를 넣는다.

### 7-5. 로드밸런서와 서비스

```bash
. ~/sz.env
ALB=$(aws elbv2 create-load-balancer --name showroomz --subnets $PUB1 $PUB2 --security-groups $ALB_SG \
  --query 'LoadBalancers[0].LoadBalancerArn' --output text)
TG=$(aws elbv2 create-target-group --name showroomz-web --protocol HTTP --port 8080 --vpc-id $VPC --target-type ip \
  --health-check-path / --health-check-interval-seconds 10 --healthy-threshold-count 3 --unhealthy-threshold-count 3 \
  --query 'TargetGroups[0].TargetGroupArn' --output text)
aws elbv2 modify-target-group-attributes --target-group-arn $TG \
  --attributes Key=deregistration_delay.timeout_seconds,Value=30
aws elbv2 create-listener --load-balancer-arn $ALB --protocol HTTPS --port 443 \
  --certificates CertificateArn=<api 인증서 ARN> --ssl-policy ELBSecurityPolicy-TLS13-1-2-2021-06 \
  --default-actions Type=forward,TargetGroupArn=$TG
aws elbv2 create-listener --load-balancer-arn $ALB --protocol HTTP --port 80 --default-actions \
  'Type=redirect,RedirectConfig={Protocol=HTTPS,Port=443,StatusCode=HTTP_301}'
echo "export ALB=$ALB TG=$TG" >> ~/sz.env
```

서비스를 만들려면 이미지와 작업 정의가 먼저 있어야 한다. 첫 이미지는 GitHub Actions에서 `infra/new-account` 브랜치로 `workflow_dispatch` 를 실행해 만든다. 서비스가 아직 없어 마지막 「ECS 배포」 단계는 **실패하는 것이 정상**이다. 이미지와 web 작업 정의까지는 등록된다. worker 작업 정의는 7-3에서 만든 파일로 CloudShell에서 한 번 등록한다.

```bash
sed -e "s#__ROLE__#worker#g" -e "s#__SCHEDULING__#true#g" -e "s#__ACCOUNT_ID__#$ACCOUNT_ID#g" \
    -e "s#__IMAGE__#$ACCOUNT_ID.dkr.ecr.$AWS_REGION.amazonaws.com/showroomz-backend:<커밋 해시>#g" \
    task-definition.json > td-worker.json
aws ecs register-task-definition --cli-input-json file://td-worker.json --query taskDefinition.taskDefinitionArn
```

```bash
NET="awsvpcConfiguration={subnets=[$PRI1,$PRI2],securityGroups=[$APP_SG],assignPublicIp=DISABLED}"

# web — 새 것을 먼저 띄우고 옛 것을 내린다. 실패하면 자동 복귀
aws ecs create-service --cluster showroomz --service-name showroomz-web --task-definition showroomz-web \
  --desired-count 2 --launch-type FARGATE --network-configuration "$NET" \
  --load-balancers targetGroupArn=$TG,containerName=app,containerPort=8080 \
  --health-check-grace-period-seconds 300 --enable-execute-command \
  --deployment-configuration 'minimumHealthyPercent=100,maximumPercent=200,deploymentCircuitBreaker={enable=true,rollback=true}'

# worker — 절대 2대가 되지 않게 옛 것을 완전히 내린 뒤 띄운다. 이전 당일까지 0대
aws ecs create-service --cluster showroomz --service-name showroomz-worker --task-definition showroomz-worker \
  --desired-count 0 --launch-type FARGATE --network-configuration "$NET" --enable-execute-command \
  --availability-zone-rebalancing DISABLED \
  --deployment-configuration 'minimumHealthyPercent=0,maximumPercent=100,deploymentCircuitBreaker={enable=true,rollback=true}'
```

**worker의 `maximumPercent=100` 과 `desired-count` 1은 올리지 않는다.** 이 두 값이 스케줄러 중복 실행을 막는다. 오토스케일링도 web에만 건다.

### 7-6. 알람

SNS 주제에 메일을 구독시키고 아래에 CloudWatch 알람을 건다.

| 대상 | 조건 |
|---|---|
| ALB `HTTPCode_Target_5XX_Count` | 5분 합계 10건 이상 |
| ALB `UnHealthyHostCount` | 1 이상이 5분 |
| ECS worker `RunningTaskCount`(Container Insights) | **10분 동안 1 미만** — 스케줄러가 멈춘 것 |
| RDS `CPUUtilization` · `FreeStorageSpace` · `DatabaseConnections` | 80% · 10GB 미만 · 200 이상 |

연결 수는 평소 최대 30개(10 × 3대), 배포 중 50개다.

## 8. 전체 순서

| 때 | 할 일 | 절 |
|---|---|---|
| 먼저 | 0절 급한 것 두 가지 · 정보 수집 | 0 · 4 |
| 1 | 코드 변경 배포(옛 서버에서 며칠 확인) | 3 |
| 2 | 새 계정 · 네트워크 · RDS · S3 · 인증서 | 5 · 6 |
| 3 | ECS · GitHub Actions(이전용 브랜치) | 7 |
| 4 | **리허설 1회 이상** — 점검 시간 측정 | 9 |
| D-7 | 네임서버 변경(필요할 때만) | 6-1 |
| D-1 | TTL 60초 · `main` 병합 중지 · S3 미리 복사 · 점검 공지 | |
| D-day | 이전 | 10 |
| D+1 ~ | 무중단 배포 확인 | 11 |
| D+14 ~ 30 | 옛 계정 정리 | 12 |

## 9. 리허설

운영을 멈추지 않고 전 과정을 한 번 해 본다. 덤프에는 개인정보가 들어 있으니 끝나면 지운다.

**① 덤프(옛 EC2)** — `--single-transaction` 이라 서비스는 계속 돈다.

```bash
cd /home/ubuntu && umask 077
time docker exec showroomz-db sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" \
  --single-transaction --quick --routines --triggers --hex-blob --no-tablespaces --set-gtid-purged=OFF \
  --default-character-set=utf8mb4 showroomz' | gzip > dump.sql.gz
gunzip -c dump.sql.gz | tail -1     # 「-- Dump completed」 가 나와야 끝까지 받은 것이다
```

**② 새 계정으로 보내기** — CloudShell에서 한 시간짜리 업로드 · 다운로드 주소를 만든다(5GB까지).

```bash
python3 - <<'E'
import boto3, os
from botocore.config import Config
s3 = boto3.client("s3", region_name="ap-northeast-2", config=Config(signature_version="s3v4", s3={"addressing_style": "virtual"}))
for op in ("put_object", "get_object"):
    print(op, s3.generate_presigned_url(op, Params={"Bucket": os.environ["INFRA_BUCKET"], "Key": "migration/dump.sql.gz"}, ExpiresIn=3600), "\n")
E
```
```bash
curl -fT dump.sql.gz '<put_object 주소>'                 # 옛 EC2
curl -fo dump.sql.gz '<get_object 주소>'                 # bastion
```

**③ 넣기(bastion · `my` 는 6-4에서 만든 함수)**

```bash
# 다시 할 때는 비우고 시작한다. 운영을 연 뒤에는 절대 실행하지 않는다
my -e "DROP DATABASE showroomz; CREATE DATABASE showroomz CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
time gunzip -c dump.sql.gz | my
```

**④ 데이터가 같은지 비교** — 양쪽을 같은 도구(`mysql:8.0`)로 뽑아 해시를 비교한다. 리허설에서는 운영이 계속 바뀌므로 다를 수 있다. **이전 당일에는 반드시 같아야 한다.**

```bash
OPT="--no-create-info --order-by-primary --skip-extended-insert --skip-comments --hex-blob --no-tablespaces --set-gtid-purged=OFF --single-transaction --default-character-set=utf8mb4"
# 옛 EC2
docker exec showroomz-db sh -c "mysqldump -uroot -p\"\$MYSQL_ROOT_PASSWORD\" $OPT showroomz" 2>/dev/null | sha256sum
# bastion
docker run --rm -v ~/db.cnf:/db.cnf:ro mysql:8.0 mysqldump --defaults-extra-file=/db.cnf $OPT showroomz | sha256sum
```

**⑤ 앱 확인** — web을 다시 띄운다(`aws ecs update-service --cluster showroomz --service showroomz-web --force-new-deployment`). DNS를 바꾸지 않고 내 PC에서 새 서버를 부른다.

```bash
ALB_DNS=<ALB DNS 이름>
curl -s --connect-to api.showroomz.co.kr:443:$ALB_DNS:443 https://api.showroomz.co.kr/
```

화면 전체를 보려면 `nslookup $ALB_DNS` 로 나온 IP를 내 PC의 hosts 파일에 `<IP> api.showroomz.co.kr` 로 넣는다. **끝나면 꼭 지운다.** 확인 목록:

- [ ] 세 역할(어드민 · 파트너 · 스튜디오) 로그인, 앱 로그인
- [ ] 정산 정보처럼 **암호화된 값**이 제대로 보인다(`PERSONAL_DATA_KEY` 확인)
- [ ] 목록의 시각이 옛 화면과 같다(시간대 확인)
- [ ] 이미지 업로드 · 표시, 대화방 첨부 업로드 · 내려받기
- [ ] 계약서 PDF 내려받기(Chromium이 Fargate에서 도는지)
- [ ] CloudWatch 로그에 `GeoIP Database loaded`, 스케줄러 로그는 **없음**
- [ ] 6-4 옛 주소 검사

①~⑤에 걸린 시간을 더한 것이 점검 시간이다. 여유로 두 배를 공지한다.

**⑥ 무중단 확인** — 이 상태에서 11-1을 미리 한 번 해 본다.

## 10. 이전 당일

**시간은 토요일 → 일요일로 넘어가는 01:00 KST 이후를 권한다.** 지급 배치(영업일 10시 · 14시와 그 사이 수렴)가 없고, 04~05시 정리 · 결제 대사가 새 서버에서 돌아 바로 확인된다.

**가장 중요한 규칙: 옛 앱과 새 worker가 동시에 살아 있으면 안 된다.** 둘 다 실제 결제 키를 가지고 있어서 환불 · 지급 · 푸시가 두 번 나갈 수 있다.

| # | 할 일 | 확인 |
|---|---|---|
| 1 | GitHub Actions `deploy.yml` 비활성화 | 옛 서버로 배포가 나가지 않는다 |
| 2 | 옛 앱 정지: `docker update --restart=no showroomz-backend && docker stop -t 90 showroomz-backend` | `docker ps` 에 없음 |
| 3 | 옛 DB 쓰기 잠금: `SET GLOBAL super_read_only=ON;` | 이후 데이터가 바뀌지 않는다 |
| 4 | 9절 ① ~ ③(새로 덤프 · 전송 · DB 비우고 넣기) | |
| 5 | 9절 ④ 해시 비교 | **같지 않으면 중단하고 되돌린다** |
| 6 | S3 마지막 복사(6-2 `sync`) | 오류 0건 |
| 7 | 실제 비밀값 적용: `aws secretsmanager put-secret-value --secret-id showroomz/prod --secret-string file://secret.real.json` | `PORTONE_ENABLED` · `SETTLEMENT_PAYOUT_MODE` 가 옛 운영값과 같다 |
| 8 | web 다시 띄우기(`--force-new-deployment`) → `aws ecs wait services-stable` | 9절 ⑤ 목록 · DB의 Flyway 버전이 4절과 같거나 높음 |
| 9 | CloudFront 도메인 이동(아래) | `media` 이미지가 열린다 |
| 10 | **계속할지 결정** — 여기까지는 잃는 것 없이 되돌릴 수 있다 | |
| 11 | ALB 공개: `ALB_SG` 에 80 · 443을 `0.0.0.0/0` 으로 허용 | |
| 12 | DNS `api` → ALB(CNAME 또는 Route 53 별칭) | `nslookup api.showroomz.co.kr` |
| 13 | worker 켜기: `aws ecs update-service --cluster showroomz --service showroomz-worker --desired-count 1` | 로그에 배치 오류 없음 |
| 14 | 실제 소액 결제 → 취소 1건 | 포트원 콘솔의 웹훅이 200 |
| 15 | `infra/new-account` 를 `main` 에 병합하고 `deploy.yml` 다시 활성화 | 자동 배포 성공 |

8번에서 앱이 뜰 때 밀린 Flyway 마이그레이션이 있으면 같이 적용된다.

점검 중에 온 포트원 웹훅은 실패로 남는다. 새 서버가 뜨면 주문 만료 배치와 05:00 결제 대사가 포트원 조회로 맞추지만, **다음 날 아침 어드민에서 점검 시간대 주문을 직접 확인한다.**

**CloudFront 도메인 이동(9번)** — 옛 배포를 끄지 않고 옮길 수 있다. 먼저 DNS에 소유 확인용 TXT를 넣는다.

```
_media.showroomz.co.kr   TXT   "<새 배포>.cloudfront.net"
```
```bash
ETAG=$(aws cloudfront get-distribution-config --id <새 배포 ID> --query ETag --output text)
aws cloudfront update-domain-association --domain media.showroomz.co.kr \
  --target-resource DistributionId=<새 배포 ID> --if-match $ETAG
```

끝나면 DNS의 `media` 를 새 배포 주소로 바꾼다. 이 명령은 오래된 AWS CLI(예: 2.24)에는 없다. CloudShell에서 실행하고, 리허설 때 `aws cloudfront update-domain-association help` 로 있는지 미리 본다.

### 되돌리기

| 시점 | 방법 | 잃는 것 |
|---|---|---|
| 10번 전 | 옛 DB `SET GLOBAL super_read_only=OFF; SET GLOBAL read_only=OFF;` → `docker update --restart=always showroomz-backend && docker start showroomz-backend`. `media` 를 옮겼으면 옛 계정에서 같은 방법으로 되가져온다 | 없음 |
| 11번 뒤 | **worker를 먼저 0대로** 내리고, web을 닫고, RDS를 덤프해 옛 DB로 거꾸로 옮긴다 | 그 시간만큼 다시 점검 |

11번 뒤에는 되돌리기보다 새 환경에서 고치는 쪽이 보통 빠르다.

## 11. 무중단 배포 운영

### 11-1. 정말 끊기지 않는지 확인

배포하는 동안 내 PC에서 돌린다. 실패가 0이어야 한다.

```bash
ok=0; ng=0; end=$((SECONDS+900))
while [ $SECONDS -lt $end ]; do
  code=$(curl -s -o /dev/null -m 5 -w '%{http_code}' https://api.showroomz.co.kr/)
  if [ "$code" = 200 ]; then ok=$((ok+1)); else ng=$((ng+1)); echo "$(date +%T) $code"; fi
  sleep 0.3
done; echo "성공 $ok · 실패 $ng"
```

일부러 깨진 버전도 한 번 배포해 본다(예: 기동할 때 예외를 던지는 커밋을 `infra/new-account` 에서). 옛 버전이 계속 응답하고 자동으로 복귀해야 한다. 이미지는 정상이고 기동만 실패해야 확인이 된다.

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

자동 복귀는 **앱만** 되돌린다. 마이그레이션은 되돌아가지 않는다. 위 규칙을 지키면 옛 코드가 새 DB에서도 돌기 때문에 문제가 없다.

### 11-3. 배포 시각

worker가 몇 분 멈추므로 아래 시각에는 배포를 끝내 두거나 피한다(KST).

- 영업일 **09:50 ~ 10:15** · **13:50 ~ 15:00**(정산 지급 · 이니시스 마감)
- 매일 00:00 ~ 00:10(약관 시행 · 정지 해제) · 04:00 ~ 05:15(정리 · 결제 대사)

약관 시행과 정지 해제는 worker가 뜰 때 한 번 더 돌아 놓쳐도 따라잡는다. 10시 지급 배치를 놓치면 14시 회차가 대신 처리한다. **매일 10시 알림(구매확정 D-1 등)은 그 시각에 worker가 없으면 그날 회차가 빠진다.**

### 11-4. 자주 쓰는 명령

```bash
# 로그
aws logs tail /ecs/showroomz --log-stream-name-prefix worker --since 30m --follow
# 바로 이전 버전으로
aws ecs list-task-definitions --family-prefix showroomz-web --sort DESC --max-items 5
aws ecs update-service --cluster showroomz --service showroomz-web --task-definition showroomz-web:<번호>
# 비밀값을 바꾼 뒤에는 다시 띄워야 적용된다(web · worker 둘 다)
aws ecs update-service --cluster showroomz --service showroomz-web --force-new-deployment
# 컨테이너 안으로
aws ecs execute-command --cluster showroomz --task <ID> --container app --interactive --command /bin/bash
```

| 증상 | 먼저 볼 것 |
|---|---|
| 태스크가 뜨자마자 죽음 · `ResourceInitializationError` | `secrets` 의 키가 비밀값에 없음 · 실행 역할 권한 · NAT |
| 계속 `unhealthy` | 로그의 Flyway · Hibernate `validate` 오류 · `APP_SG` 8080 |
| S3 `AccessDenied` | 비밀값에 옛 `AWS_ACCESS_KEY_ID` 가 남아 있음(역할보다 먼저 쓰인다) |
| 배포마다 502 | `stopTimeout` · 대상 그룹 등록 취소 지연(30초) |

## 12. 이전 뒤 정리

**2주 이상 문제가 없으면** 옛 계정을 정리한다. 그 전까지 옛 EC2는 앱을 멈춘 채로 둔다.

1. 옛 EC2 `/home/ubuntu/logs` 를 `INFRA_BUCKET` 에 보관한다.
2. 마지막 DB 덤프를 암호화해 보관하고, `migration/` 아래 리허설 덤프는 전부 지운다.
3. 옛 버킷 삭제 전에 6-4 검사를 한 번 더 한다.
4. GitHub Secret `APPLICATION_ENV` · `AWS_ROLE_ARN` · `AWS_S3_BUCKET` 을 지운다.
5. 저장소에서 `appspec.yml` · `scripts/` · `docker-compose.yml` 을 지우고, `CLAUDE.md` · `README.md` 의 배포 설명을 고친다. `application.yml` CORS의 옛 IP(`54.180.85.237`)도 뺀다.
6. 옛 계정의 EC2 · EIP · 스냅샷 · 버킷 · IAM 키를 지우고, 청구가 0인 것을 확인한 뒤 계정을 닫는다.
7. RDS 스냅샷 복원을 한 번 해 본다. 해 보지 않은 백업은 백업이 아니다.

이번에 하지 않고 남기는 것:

- 택배 추적 장애 기록을 DB로 옮기기 — 그 전까지 어드민 홈의 「택배 추적」은 장애 때도 정상으로 보일 수 있다. worker 로그로 본다.
- 통장 사본 · 사업자등록증을 공개 경로에서 빼기(6-3).
- 접속 IP 기록이 `X-Forwarded-For` 의 첫 값을 쓴다. 요청자가 꾸밀 수 있는 값이라, ALB 뒤에서는 마지막 값을 쓰는 것이 맞다(`ClientUtils`).

## 13. 확인한 것과 못 한 것

**확인했다**(로컬 · 12-24)

- 마이그레이션 247개: MySQL 8.0.44 · 8.4.8 모두 통과
- 9절의 덤프 → 복원 → 해시 비교: 8.0.44와 8.4.8의 해시가 같음. 복원본에 앱 계정 · `sslMode=REQUIRED` 로 접속해 앱 기동까지 통과. 데이터는 마이그레이션이 넣는 기초 데이터와 시험용 행뿐이라 **운영 데이터의 양과 시간은 리허설에서 재야 한다**
- 7-4의 CI용 가짜 환경변수만으로 `dbMigrationTest` 통과(`.env` 없이)
- 3절 코드(3-5 제외), 6-4 주소 검사, 7-1 변환 스크립트
- ECS · ALB · RDS 주요 명령의 인자 형식(실제 호출은 하지 않음)

**확인하지 못했다** — 리허설에서 본다

- 실제 AWS에서의 실행 전부. 옛 계정도 들여다보지 않았고, 저장소의 배포 파일만 보고 썼다
- 고친 `deploy.yml` 과 Dockerfile의 실제 실행
- Fargate에서 Chromium PDF 생성과 메모리 4GB가 충분한지
- 앱이 뜨는 데 걸리는 시간. 300초를 넘으면 7-3 · 7-5의 유예 시간을 늘린다
- Windows의 MySQL로 시험했기 때문에 테이블 이름 대소문자 구분(리눅스 · RDS 기본값)은 다르다. CI의 `mysql:8.4` 와 9절 ⑤가 이 부분을 확인한다

참고한 AWS 문서:

- [RDS MySQL 버전과 지원 종료일](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/MySQL.Concepts.VersionMgmt.html)
- [CloudFront 대체 도메인을 다른 배포로 옮기기](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/alternate-domain-names-move-options.html)
- [ECS 연결 종료 설정](https://docs.aws.amazon.com/AmazonECS/latest/developerguide/load-balancer-connection-draining.html) · [ECS 정상 종료](https://aws.amazon.com/blogs/containers/graceful-shutdowns-with-ecs/)
- 단가: AWS Price List API 서울 리전(2026-12-24 조회)
