package com.sixmen.backend.integration.notion.page.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;

/** 개인 즐겨찾기 또는 Workspace 공용 중요문서 중 하나를 변경하는 요청. */
public record NotionPagePreferenceRequest(Boolean favorite, Boolean important) {

    @JsonIgnore
    @AssertTrue(message = "favorite 또는 important 중 하나만 전달해야 합니다.")
    public boolean isSinglePreferenceChange() {
        return (favorite == null) != (important == null);
    }

    public boolean changesFavorite() {
        return favorite != null;
    }

    public boolean changesImportant() {
        return important != null;
    }
}
