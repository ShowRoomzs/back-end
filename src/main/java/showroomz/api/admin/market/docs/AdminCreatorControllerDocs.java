package showroomz.api.admin.market.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import showroomz.api.admin.market.DTO.AdminMarketDto;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.seller.auth.DTO.SellerDto;

@Tag(name = "Admin - Creator", description = "관리자 크리에이터 가입 관리 API")
public interface AdminCreatorControllerDocs {

    @Operation(
            summary = "크리에이터 가입 신청 관리 목록 조회",
            description = "크리에이터(CREATOR) 가입 신청 내역을 조회합니다. 상태별 필터링, 기간 조회, 키워드 검색이 가능합니다.\n\n" +
                    "**필터 기능:**\n" +
                    "- **status**: 크리에이터 상태 (PENDING: 승인 대기, APPROVED: 승인, REJECTED: 반려, null: 전체)\n" +
                    "- **startDate / endDate**: 신청일 기준 조회 기간 (YYYY-MM-DD)\n" +
                    "- **keyword**: 검색어 (부분 일치 검색)\n" +
                    "- **keywordType**: 검색 타입 (CREATOR_ID: 크리에이터 ID, SHOWROOM_NAME: 크리에이터명(쇼룸명), NAME: 이름(본명), PHONE_NUMBER: 전화번호)\n\n" +
                    "**반환 정보:**\n" +
                    "- 가입 신청 PK, 쇼룸명, 신청일, 이름(본명), 전화번호\n" +
                    "- 현재 승인 상태 및 반려 사유 (반려된 경우)\n\n" +
                    "**권한:** ADMIN\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}\n\n" +
                    "**페이징 파라미터:**\n" +
                    "- page: 페이지 번호 (1부터 시작, 기본값: 1)\n" +
                    "- size: 페이지당 항목 수 (기본값: 20)"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = showroomz.global.dto.PageResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "크리에이터 목록 조회 예시",
                                            value = "{\n" +
                                                    "  \"content\": [\n" +
                                                    "    {\n" +
                                                    "      \"creatorId\": 5,\n" +
                                                    "      \"showroomName\": \"감성 룩북\",\n" +
                                                    "      \"createdAt\": \"2024-03-01T14:00:00\",\n" +
                                                    "      \"name\": \"김지수\",\n" +
                                                    "      \"phoneNumber\": \"010-1111-2222\",\n" +
                                                    "      \"status\": \"PENDING\",\n" +
                                                    "      \"rejectionReason\": null\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"creatorId\": 6,\n" +
                                                    "      \"showroomName\": \"트렌디 피드\",\n" +
                                                    "      \"createdAt\": \"2024-02-20T09:30:00\",\n" +
                                                    "      \"name\": \"박서준\",\n" +
                                                    "      \"phoneNumber\": \"010-3333-4444\",\n" +
                                                    "      \"status\": \"REJECTED\",\n" +
                                                    "      \"rejectionReason\": \"INSUFFICIENT_DOCUMENTS\"\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"pageInfo\": {\n" +
                                                    "    \"currentPage\": 1,\n" +
                                                    "    \"totalPages\": 2,\n" +
                                                    "    \"totalResults\": 15,\n" +
                                                    "    \"limit\": 20,\n" +
                                                    "    \"hasNext\": false\n" +
                                                    "  }\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<showroomz.global.dto.PageResponse<AdminMarketDto.CreatorApplicationResponse>> getCreatorApplications(
            @ParameterObject showroomz.global.dto.PagingRequest pagingRequest,
            @ParameterObject AdminMarketDto.CreatorSearchCondition searchCondition
    );

    @Operation(
            summary = "크리에이터 상세 정보 조회",
            description = "특정 크리에이터의 상세 정보를 조회합니다.\n\n" +
                    "**반환 정보:** 가입 신청 PK, 이메일, 쇼룸명, 활동명, 플랫폼 URL, 이름(본명), 전화번호\n\n" +
                    "**권한:** ADMIN\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = AdminMarketDto.CreatorDetailResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "크리에이터 상세 조회 예시",
                                            value = "{\n" +
                                                    "  \"creatorId\": 5,\n" +
                                                    "  \"email\": \"creator@example.com\",\n" +
                                                    "  \"showroomName\": \"감성 룩북\",\n" +
                                                    "  \"activityName\": \"감성크리에이터지수\",\n" +
                                                    "  \"platformType\": \"INSTAGRAM\",\n" +
                                                    "  \"platformUrl\": \"https://instagram.com/creator_jisu\",\n" +
                                                    "  \"name\": \"김지수\",\n" +
                                                    "  \"phoneNumber\": \"010-1111-2222\",\n" +
                                                    "  \"status\": \"PENDING\",\n" +
                                                    "  \"rejectionReason\": null\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "크리에이터 또는 쇼룸을 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "크리에이터 없음",
                                            value = "{\"code\": \"USER_NOT_FOUND\", \"message\": \"존재하지 않는 회원입니다.\"}"
                                    ),
                                    @ExampleObject(
                                            name = "쇼룸 없음",
                                            value = "{\"code\": \"MARKET_NOT_FOUND\", \"message\": \"존재하지 않는 마켓입니다.\"}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<AdminMarketDto.CreatorDetailResponse> getCreatorDetail(
            @Parameter(
                    description = "조회할 크리에이터 ID",
                    required = true,
                    example = "5",
                    in = ParameterIn.PATH
            )
            @PathVariable Long creatorId
    );

}
