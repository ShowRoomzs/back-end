package showroomz.support;

import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * HTTP 진입점부터 DB까지 한 번에 태우는 통합 테스트 표식.
 *
 * <p><b>왜 프로퍼티를 여기서 못 박는가</b> — 스키마 검증용 CI 잡(`./gradlew dbMigrationTest`)은
 * `SPRING_DATASOURCE_URL` 환경변수로 실 MySQL을 가리킨다. 환경변수는 `application-test.yml`보다
 * 우선순위가 높아서 yml에 datasource를 적으면 CI에서 조용히 MySQL로 붙는다. 반면 애노테이션의
 * {@code properties}는 환경변수보다 우선하므로, 여기 적어야 로컬·CI 어디서든 같은 인메모리 DB로 돈다.
 *
 * <p><b>H2 옵션</b> — 엔티티 테이블명이 `SELLER`/`MARKET`(대문자)인데 어드민 목록 네이티브 쿼리는
 * `brand_change_request`/`market`(소문자)을 쓴다. `DATABASE_TO_LOWER`+`CASE_INSENSITIVE_IDENTIFIERS`가
 * 둘을 같은 테이블로 해석해준다.
 *
 * <p><b>Flyway를 끄고 `create-drop`을 쓰는 이유</b> — 마이그레이션 SQL은 MySQL 전용 문법
 * (생성 컬럼 `pending_key` 등)이라 H2에서 돌지 않는다. 마이그레이션↔엔티티 정합은
 * {@code showroomz.DB.ShowroomzApplicationTests}가 실 MySQL에서 검증하는 몫으로 남긴다.
 * 그래서 이 테스트들은 PENDING 중복 차단을 <b>DB 유니크 제약이 아니라 서비스 로직으로</b> 검증한다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Tag("integration")
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:showroomz-it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                        + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                // 운영 기본값(open-in-view=true)보다 일부러 엄격하게 둔다 — 지연 로딩이 뷰까지 끌려가는
                // 코드를 여기서 잡는다. 여기서 통과하면 운영 설정에서도 통과한다(역은 성립하지 않는다).
                "spring.jpa.open-in-view=false",
                "spring.flyway.enabled=false",
                // 실 환경변수(.env)에 의존하지 않도록 외부 연동 값은 전부 더미로 고정한다.
                "jwt.secret=integration-test-token-secret-key-must-be-long-enough-for-hs256",
                "app.auth.tokenSecret=integration-test-token-secret-key-must-be-long-enough-for-hs256",
                "aws.s3.bucket=integration-test-bucket",
                "aws.s3.access-key=integration-test-access-key",
                "aws.s3.secret-key=integration-test-secret-key",
                "aws.s3.cloud-front-domain=",
                "sentry.enabled=false",
                // H2 에는 GET_LOCK 이 없다 — 스케줄러 리더 잠금 · 지급 수취자 DB 잠금을 끈다(66 매뉴얼 3-5).
                "app.scheduling.leader-lock-enabled=false",
                "settlement.payout.db-lock-enabled=false",
                // 공구 수명주기 스케줄러는 매분 돈다 — 테스트 중간에 오픈·종료가 끼어들지 않게 끄고 서비스를 직접 부른다.
                "groupbuy.scheduler-enabled=false",
                // 알림 배치(지연 푸시 · 보관 · D-1 안내) — 서비스를 직접 부른다(1017 설계서 1-6).
                "notification.scheduler-enabled=false",
                // 결제 — 포트원 대신 FakePaymentGateway(시나리오 지정 더블). 만료·수렴·대사·지표 스케줄러는 끄고 서비스를 직접 부른다
                // (선행 수정 계획서 3-6). 웹훅 시크릿은 서명 테스트용 고정값이다(whsec_ + base64).
                "portone.enabled=false",
                // 가입 본인인증 필수 — 운영 기본값(연동 전 꺼짐)과 달리 테스트는 필수 동작을 검증한다.
                "portone.identity.required=true",
                "portone.webhook-secret=whsec_aW50ZWdyYXRpb24tdGVzdC13ZWJob29rLXNlY3JldA==",
                "order.expiration-scheduler-enabled=false",
                "order.refund-account-reminder-scheduler-enabled=false",
                "order.reconciliation-enabled=false",
                "order.health-check-enabled=false",
                // 구매확정 배치(매시)도 끄고 서비스를 직접 부른다.
                "order.purchase-confirm-scheduler-enabled=false",
                // 회수 송장 미등록 자동 취소 배치(매시)도 끄고 서비스를 직접 부른다.
                "order.claim.invoice-expiry-scheduler-enabled=false",
                "order.claim.payment-reconcile-scheduler-enabled=false",
                "order.claim.storage-notice-scheduler-enabled=false",
                // 환불 재시도 배치(10분)도 끄고 서비스를 직접 부른다(1009 기획 수정본 2절). 취소 요청 자동 승인은 폐지됐다(2026-11-10).
                "order.refund-retry-scheduler-enabled=false",
                "order.overdue-notice-scheduler-enabled=false",
                // 택배 추적 연동은 끈다 — application.yml 이 .env 를 불러오므로 기본값에 기대면 .env 의
                // DELIVERY_TRACKER_ENABLED=true 가 실키로 스마트택배를 부르는 감시 배치를 띄운다(조회 한도가 줄어든다).
                // 켠 상태의 배선은 DeliveryTrackerWiringTest, 어댑터→전이는 SweetTrackerTrackingIntegrationTest 가 본다.
                "delivery.tracker.enabled=false",
                "delivery.tracker.api-key=",
                // 제출본 PDF는 운영에서 커밋 이후 비동기로 만든다 — 테스트는 같은 스레드에서 돌려 검토 요청 직후 확인한다.
                "contract.pdf.async-enabled=false",
                // 서명 기한 경과 불성립 배치(2026-11-10)는 끄고 서비스를 직접 부른다.
                "contract.signature-expiry-scheduler-enabled=false",
                "member.creator-application.purge-scheduler-enabled=false",
                "member.rejection-hash.purge-scheduler-enabled=false",
                "member.login-history.purge-scheduler-enabled=false",
                "activity-log.retention-scheduler-enabled=false",
                "member.creator-settlement-purge.scheduler-enabled=false",
                "contract.draft-deemed-approval-scheduler-enabled=false",
                "message.retention-purge-scheduler-enabled=false",
                "message.broadcast-scheduler-enabled=false",
                "member.marketing-reconfirm-scheduler-enabled=false",
                "admin.inquiry-deadline-scheduler-enabled=false",
                "admin.product-inquiry-due-notice-scheduler-enabled=false",
                "proposal.attachment-cleanup-scheduler-enabled=false",
                "proposal.reply-expiry-scheduler-enabled=false",
                "proposal.contact-purge-scheduler-enabled=false",
                // 연락처 받기 — 운영 기본값은 꺼짐(69 계획 3-9). 켠 뒤의 동작을 검증한다. 요청 제한은 RequestRateLimiterTest 가 따로 본다.
                "proposal.contact-accept-enabled=true",
                "proposal.rate-limit.read-per-minute=100000",
                "proposal.rate-limit.answer-per-minute=100000",
                "proposal.invite-base-url=https://studio.test/invite/",
                // 리워드 부가세 — 기존 정산 시나리오(1021 시안 숫자)는 별도 부담 산식으로 짜여 있다. 부가세 포함 산식(2026-11-10 · 운영 기본값)은
                // SettlementVatInclusiveIntegrationTest · SettlementCalculatorTest 가 설정을 켜고 따로 본다.
                "settlement.reward-vat-inclusive=false",
                "sentry.dsn=",
                "logging.level.org.hibernate.SQL=WARN"
        })
public @interface IntegrationTest {
}
