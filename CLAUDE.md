# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Showroomz 백엔드 — Spring Boot 3.5 / Java 21 / Gradle / JPA + QueryDSL / MySQL 8 / Flyway.

## 응답 언어

사용자에게 하는 답변은 **항상 한국어**로 작성한다. 코드 식별자·경로·명령어는 원문 그대로 둔다.

## 테스트 실행

시간을 줄이기 위해 **전체 테스트(`./gradlew test`)는 돌리지 않는다.** 사용자가 전체 실행을 직접 요청할 때만 돌린다.

- 변경한 코드와 관련된 테스트만 `--tests`로 지정해 돌린다. 관련 테스트는 바꾼 클래스명·패키지로 `src/test`를 검색해 찾는다.
  ```
  ./gradlew test --tests '*AdminBrandSanctionIntegrationTest' --tests 'showroomz.api.admin.brand.*'
  ```
- 관련 테스트가 없거나 문서·어노테이션만 바꿨으면 컴파일만 확인한다: `./gradlew compileJava compileTestJava -q`

### 테스트 태스크 · 태그

| 태스크 | 대상 | 비고 |
|---|---|---|
| `test` | `contract-pdf` 태그를 뺀 전부 | 위 규칙대로 `--tests` 로 좁혀서 쓴다 |
| `integrationTest` | `@Tag("integration")` | |
| `dbMigrationTest` | `@Tag("db-migration")` = `showroomz.DB.ShowroomzApplicationTests` | **실 MySQL**(`.env` 의 `DB_URL`)에 Flyway + Hibernate `validate`. 배포 파이프라인은 이것만 돌린다 |
| `contractPdfTest` | `@Tag("contract-pdf")` | 실제 Chromium 으로 계약서 PDF 렌더. 먼저 `./gradlew installContractChromium` |

### 통합 테스트 구조 (`src/test/java/showroomz/support`)

- `@IntegrationTest` / `IntegrationTestSupport` 를 상속한다. **H2(MySQL 모드) + `ddl-auto=create-drop` + Flyway 꺼짐** — 마이그레이션 SQL 은 MySQL 전용이라 H2 에서 돌지 않는다. 그래서 DB 제약(유니크 · 생성 컬럼)이 아니라 서비스 로직으로 검증한다.
- datasource · 외부 연동 값은 `application-test.yml` 이 아니라 `@IntegrationTest` 의 `properties` 에 둔다(환경변수보다 우선해야 CI 에서 MySQL 로 새지 않는다).
- `open-in-view=false` 로 운영보다 엄격하다 — 지연 로딩이 컨트롤러까지 끌려가면 여기서 터진다.
- `@MockitoBean` 은 `IntegrationTestSupport` 한 곳에만 둔다. 테스트 클래스마다 선언하면 Spring 컨텍스트 캐시가 갈라져 스위트가 느려지고 힙이 바닥난다.
- 픽스처 · 단계 헬퍼: `BrandFixture`, `OrderFixture`, `ChangeRequestSteps`, `DatabaseCleaner`.

## 빌드 · 실행

```
./gradlew clean build -x test     # 배포와 같은 빌드
./gradlew bootRun                 # 로컬 실행 (기본 프로파일 local)
```

- 설정은 `application.yml` 이 루트의 `.env` 를 `optional:file:.env[.properties]` 로 읽는다. 프로파일은 `SPRING_PROFILES_ACTIVE`(기본 `local`), 운영은 `prod`.
- 배포: `main` 푸시 → `.github/workflows/deploy.yml`(Flyway 무결성 검사 → `dbMigrationTest` → 빌드 → ECR → CodeDeploy → EC2 `docker-compose.yml`).

## Flyway 마이그레이션

- `src/main/resources/db/migration/V{n}__설명.sql`. 새 번호는 기존 최대값 + 1 (`ls ... | sort -V | tail -1` 로 확인 — 파일명 정렬은 `V9` 가 `V99` 뒤에 온다).
- **기존 마이그레이션 파일은 수정 · 삭제 금지.** CI 가 추가(`A`) 외의 변경을 막는다.
- 운영 JPA 는 `validate` 다. 엔티티를 바꾸면 같은 커밋에 마이그레이션을 넣는다(H2 통합 테스트는 `create-drop` 이라 누락을 못 잡는다).

## 공통 구조

- **인증 · 권한**: JWT(`api.app.auth.token.AuthTokenProvider` + `TokenAuthenticationFilter`). URL 접두사 ↔ 권한 매핑은 `global/config/SecurityConfig` 한 곳에 있다 — `/v1/admin/**`=ADMIN, `/v1/seller/**`=SELLER·CREATOR, `/v1/creator/**`=CREATOR, `/v1/user/**`=USER·CREATOR(패키지 `api.app` ↔ 경로 `/v1/user`). 새 경로는 여기 규칙에 맞춰 넣는다.
- **예외**: `throw new BusinessException(ErrorCode.XXX)` → `GlobalExceptionHandler`. 새 오류는 `global/error/exception/ErrorCode` 에 추가한다.
- **시간**: Jackson 은 UTC ISO-8601(`2026-01-19T12:54:03Z`)로 직렬화한다.
- **스케줄러**: `global/scheduler/*` 는 각각 `@ConditionalOnProperty(...-enabled)` 로 켜고 끈다. **새 스케줄러를 만들면 `@IntegrationTest` 의 `properties`(또는 `application-test.yml`)에 끄는 플래그를 추가**하고, 테스트는 서비스를 직접 부른다.
- **외부 연동**: 포트원(결제 · 본인인증, 테스트는 `portone.enabled=false` → Fake 게이트웨이), 정산 지급대행 — KG이니시스(`settlement.payout.mode` SIMULATED|PG_TEST|PG · `dev/60_KG이니시스_지급대행_전환_계획서.md` · 토스는 2026-11 삭제). 지급은 전부 수취자 · 지급일 **지급 묶음** 경로(`SettlementPayoutGroupService`). 테스트는 `settlement.payout.mode=SIMULATED` + `FakeSettlementPayoutGateway`(기본 시뮬레이터 · `inicisMode()`), S3, FCM, 메일, 스마트택배, Playwright(계약서 PDF).
- **설계 문서**: 코드 주석의 "44 설계서 3-1", "1021 기-17" 같은 참조는 `dev/` 의 번호 붙은 문서(완료분은 `dev/완료`)를 가리킨다. 동작의 근거를 찾을 때 먼저 본다.

## 패키지 구조

- `showroomz.api.<역할>.<기능>.{controller, docs, dto|DTO, service}` — 역할은 `admin` / `seller` / `creator` / `app`(유저) / `common` / `test`
- `showroomz.domain.<도메인>.{entity, repository, type}`
- `showroomz.global.*` — 설정, 공통 DTO, 예외
- 목록 탭 · 정렬 같은 enum 은 **도메인 리포지토리가 파라미터로 받으면 `domain.*.type`**, 응답 · 서비스에서만 쓰면 `api.*.type` 에 둔다.
- 회원 관리(브랜드 · 인플루언서) 공통 규칙 · 타입은 `domain.member.common`(메모 정책 · 조치 입력 규칙 · 알림 포트 · 지급 보류 포트 구현), 어드민 표기(회원번호 · 마스킹 · 사유 목록)는 `api.admin.common` 에 있다. 회원 유형별로 다시 만들지 않는다.

Swagger 문서는 **컨트롤러가 `XxxControllerDocs` 인터페이스를 implements** 하는 구조다. `@Tag`, `@Operation`, `@ApiResponse` 등 문서 어노테이션은 docs 인터페이스에 두고, 컨트롤러에는 매핑만 둔다.

---

## 기획 제외 범위 (작업 시 반드시 확인)

아래 기능들은 **기획에서 제외**되어 `@Hidden`으로 Swagger에서 숨겨진 상태다. 코드는 **보류 상태로 보존**하며, 되살릴지 폐기할지는 **기능별로 미정**이다.

각 대상 파일의 `@Hidden` 위에 `// [기획 제외]` 주석이 달려 있다. 전체 조회:

```
grep -rn "\[기획 제외\]" src/main/java
```

### 작업 규칙

1. **신규 기능 추가·스펙 변경 대상이 아니다.** 이 영역에 기능을 붙이지 말 것.
2. **일괄 수정·리팩터링에서 제외한다.** 코드베이스 전체를 훑어 고치는 작업(네이밍 통일, 공통화, 의존성 정리 등)을 할 때 이 파일들은 건너뛴다.
3. **테스트 작성 대상이 아니다.** 커버리지 목표나 테스트 추가 요청의 범위에 포함하지 않는다.
4. **`@Hidden`을 제거하지 않는다.** Swagger 노출은 기획 복귀가 확정된 뒤에만.
5. **삭제하지 않는다.** 보류 상태이지 폐기 확정이 아니다.
6. **다른 작업이 이 코드의 수정을 요구하는 것처럼 보이면, 진행하지 말고 먼저 사용자에게 확인한다.**

### 제외 대상 컨트롤러 (17개)

| 역할 | 경로 | 컨트롤러 |
|---|---|---|
| Admin | `/v1/admin/markets` | `api/admin/market/controller/AdminMarketController` |
| Admin | `/v1/admin` (마켓 관리) | `api/admin/market/controller/MarketAdminController` |
| Admin | `/v1/admin/social` | `api/admin/social/controller/AdminSocialController` |
| Admin | `/v1/admin/history` | `api/admin/history/controller/LoginHistoryController` |
| Admin | `/v1/admin/filters` | `api/admin/filter/controller/FilterController` |
| Admin | `/v1/admin/categories` (필터 동기화) | `api/admin/filter/controller/CategoryFilterSyncController` |
| Admin | `/v1/admin/coupons` | `api/admin/coupon/controller/AdminCouponController` |
| Seller | `/v1/seller/markets` | `api/seller/market/controller/MarketController` |
| Seller | `/v1/seller/coupons` | `api/seller/coupon/controller/SellerCouponController` |
| Seller | `/v1/seller/answer-templates` | `api/seller/inquiry/controller/AnswerTemplateController` |
| Seller | `/v1/seller/product-announcements` | `api/seller/productannouncement/controller/SellerProductAnnouncementController` |
| User | `/v1/user/coupons` | `api/app/coupon/controller/UserCouponController` |
| User | `/v1/user/products` (쿠폰) | `api/app/coupon/controller/UserProductCouponController` |
| Common | `/v1/common/products` (쿠폰) | `api/common/coupon/controller/CommonCouponController` |
| Common | `/v1/common/products` (리뷰) | `api/common/review/controller/CommonProductReviewController` |
| Common | `/v1/common/filters` | `api/common/filter/controller/CommonFilterController` |
| Common | `/v1/common/markets` | `api/common/market/controller/CommonMarketController` |

기능 묶음으로 보면 **쿠폰 전체 · 필터 전체 · 마켓(어드민/셀러/공용) · 공용 리뷰 · 로그인 이력 · 소셜 정책 관리 · 답변 템플릿 · 상품 공지사항** 이다.

### 제외 대상 엔드포인트 — 메서드 단위 (정산관리 6개 · 연결코드 3개 · 계약 2개)

컨트롤러 전체가 아니라 **메서드 하나**만 `// [기획 제외]` + `@Hidden` 이다. 서비스 첫 줄에서 항상 409 를 던지고(연간 지급명세 · 연결코드는 예외 — 숨김만), 폐기 전 판정식은 `would…` 메서드로 남겨 두었다(`can…` 은 항상 `false`). 위 작업 규칙을 그대로 적용한다.

| 역할 | 엔드포인트 | 컨트롤러 메서드 | 폐기 사유 |
|---|---|---|---|
| Seller | `POST /v1/seller/group-buys/{id}/issues` | `api/seller/groupbuy/controller/SellerGroupBuyController#openIssue` | 이슈 직접 개설 폐기 — 이슈는 정산 조정 요청으로만 열린다(`dev/44_정산조정_이슈스레드_BE_설계서.md` 7절) · 409 `GROUP_BUY_ACTION_NOT_ALLOWED` |
| Admin | `POST /v1/admin/group-buys/{id}/issues` | `api/admin/groupbuy/controller/AdminGroupBuyController#openIssue` | 운영자 이슈 직접 개설 폐기 — 위와 같음 |
| Admin | `POST /v1/admin/group-buys/{id}/settlement/confirm` | `api/admin/groupbuy/controller/AdminGroupBuyController#confirmSettlement` | 운영자 정산 확인 폐기 — 확정은 시스템(자동 · 합의 · 만료)만 한다(`dev/44_어드민_정산관리_BE_설계서.md` 8-1) · 409 `GROUP_BUY_SETTLEMENT_NOT_READY` |
| Creator | `POST /v1/creator/settlement-adjustments/{adjustmentId}/proposals/{proposalId}/reject` | `api/creator/settlement/controller/CreatorSettlementAdjustmentController#reject` | 조정 「반대」 응답 폐기(개편정리 2026-12-09 2-2) — 동의 · 다른 금액 제안만 남는다 · `AdjustmentPermissionPolicy.REJECT_ENABLED=false` · 409 `SETTLEMENT_ADJUSTMENT_NOT_YOUR_TURN` |
| Seller | `POST /v1/seller/settlement-adjustments/{adjustmentId}/proposals/{proposalId}/reject` | `api/seller/settlement/controller/SellerSettlementAdjustmentController#reject` | 위와 같음(양측 대칭) |
| Creator | `GET /v1/creator/settlements/annual-statement` | `api/creator/settlement/controller/CreatorSettlementController#downloadAnnualStatement` | 스튜디오에서 연간 지급명세 제외(개편정리 2026-12-09) — **숨김만** 하고 409 는 던지지 않는다(동작 유지) |
| Seller | `GET /v1/seller/connections/code` | `api/seller/connection/controller/SellerConnectionController#checkConnectionCode` | 연결코드 폐기(12.16 대표 · 파트너 약관 v1.2 제12조①) — 상대는 쇼룸 검색 · 제안 · 초대로만 지정. **숨김만**(동작 유지) · `Creator.connectionCode` 컬럼은 둔다 |
| Creator | `GET /v1/creator/connections/code` | `api/creator/connection/controller/CreatorConnectionController#getMyConnectionCode` | 위와 같음(스튜디오 약관 v1.2 제12조③) |
| Creator | `POST /v1/creator/connections/code/reissue` | `api/creator/connection/controller/CreatorConnectionController#reissueConnectionCode` | 위와 같음 |
| Seller | `DELETE /v1/seller/contracts/{id}/termination-request` | `api/seller/contract/controller/SellerContractController#withdrawTermination` | 해지 요청 철회 폐기(수정요청 Y-8 · 61 수정계획 2-4) — 보낸 뒤 취소할 수 없다. 409 `CONTRACT_TERMINATION_WITHDRAW_NOT_ALLOWED` · 옛 판정은 `SellerContractCommandService#wouldWithdrawTermination` |
| Seller | `POST /v1/seller/contracts/{id}/fixed-fee/payment` | `api/seller/contract/controller/SellerContractController#recordFixedFeePayment` | 고정 지급비 지급 완료 기록은 만들지 않기로 했다(수정요청 J-6 · 61 수정계획 D4) — 저장된 값은 둔다. 409 `CONTRACT_STATUS_CONFLICT` · 옛 판정은 `SellerContractCommandService#wouldRecordFixedFeePayment` |

### 주의: 활성 기능이 의존하는 제외 패키지

제외 대상 패키지 안에 **활성 기능이 실제로 쓰는 클래스**가 섞여 있다. 아래는 **삭제·이동·시그니처 변경 금지**:

| 제외 패키지 내 클래스 | 이를 사용하는 **활성** 코드 |
|---|---|
| `api.admin.social.service.SocialPolicyService` | `api/app/auth/service/SocialLoginService` (유저 소셜 로그인) |
| `api.seller.market.service.MarketService` | `api/seller/auth/service/SellerService` (셀러 가입) |
| `api.admin.filter.service.FilterService`, `DTO.CategoryFilterDto` | `api/admin/category/service/CategoryService` (어드민 카테고리) |
| `api.admin.history.DTO.LoginHistorySearchCondition` | `domain/history/repository/LoginHistoryRepository{Custom,Impl}` |
| `api.common.review.dto.ProductReviewSortType` | `domain/review/repository/ReviewRepository{Custom,Impl}` |

이 얽힘 때문에 제외 기능들을 별도 모듈로 물리적으로 분리하거나 삭제할 수 없다. 제외는 **API 엔드포인트 계층에만** 적용되는 개념이다.

### 도메인 계층은 제외 대상이 아니다

`domain/coupon`, `domain/filter`, `domain/history`, `domain/social`, `domain/review`, `domain/market`, `domain/productannouncement` 는 **제외 대상이 아니다.** 활성 기능(`AuthService`, `ProductService`, `SettingService`, `CategoryService` 등)이 함께 사용한다. 엔티티·리포지토리 변경은 정상 작업 범위다.

### `@Hidden`이지만 기획 제외가 아닌 것

`global/config/temp/HealthCheckController` — `GET /` (헬스체크), `GET /test/sentry-error` (Sentry 검증용). 운영/인프라 목적의 **의도된 숨김**이며 기획 제외와 무관하다. 위 규칙을 적용하지 않는다.
