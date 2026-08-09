package com.sixmen.backend.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Mattermost 페어링 코드. 이슈 알림 채널에서 \"/on <linkCode>\" 형태로 1회 입력해 계정을 연결한다.")
public record MattermostLinkCodeResponse(
        @Schema(description = "1회용 페어링 코드", example = "Qm9uZC1KYW1lcy1Cb25kLTAwNw")
        String linkCode
) {
}
