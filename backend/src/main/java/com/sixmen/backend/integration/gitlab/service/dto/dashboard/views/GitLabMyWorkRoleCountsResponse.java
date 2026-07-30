package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 호출자가 열린 MR에서 어떤 역할로 얼마나 관여하고 있는지.
 *
 * <p>{@code actionableCount}가 0일 때 그 이유를 설명한다 — 열린 MR이 없어서인지, 있는데 내가
 * 관여하지 않아서인지, 관여했지만 할 일이 없어서인지를 구분할 수 있다.
 */
@Schema(description = "역할별 관여 건수. actionableCount가 0인 이유를 설명한다")
public record GitLabMyWorkRoleCountsResponse(

        @Schema(description = "호출자가 작성자인 열린 MR 수", example = "0")
        int authored,

        @Schema(description = """
                호출자가 남의 MR에서 리뷰어 또는 담당자로 지정된 수. 내가 올린 MR은 여기 세지 않는다
                (자기 MR의 담당자는 보통 자기 자신이라 `authored + reviewing`이 목록 건수와 어긋난다).
                """, example = "1")
        int reviewing
) {
}
