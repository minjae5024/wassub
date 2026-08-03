package com.sixmen.backend.integration.notion.database.domain;

import java.util.List;

/** ADR-0007에서 정한 기본 Notion Database의 용도별 제목과 고정 속성 순서다. */
public enum NotionDatabasePurpose {
    MEETING("회의록", List.of(
            NotionDatabasePropertyDefinition.of("회의명", NotionDatabasePropertyType.TITLE),
            NotionDatabasePropertyDefinition.of("회의 일시", NotionDatabasePropertyType.DATE),
            NotionDatabasePropertyDefinition.of("참석자", NotionDatabasePropertyType.PEOPLE),
            NotionDatabasePropertyDefinition.select("회의 유형", "정기 회의", "기획", "기술", "회고", "기타"),
            NotionDatabasePropertyDefinition.select("상태", "예정", "진행 중", "완료"),
            NotionDatabasePropertyDefinition.of("태그", NotionDatabasePropertyType.MULTI_SELECT),
            NotionDatabasePropertyDefinition.of("생성 일시", NotionDatabasePropertyType.CREATED_TIME),
            NotionDatabasePropertyDefinition.of("수정 일시", NotionDatabasePropertyType.LAST_EDITED_TIME)
    )),
    DAILY_SCRUM("데일리 스크럼", List.of(
            NotionDatabasePropertyDefinition.of("스크럼 제목", NotionDatabasePropertyType.TITLE),
            NotionDatabasePropertyDefinition.of("기준일", NotionDatabasePropertyType.DATE),
            NotionDatabasePropertyDefinition.of("작성자", NotionDatabasePropertyType.PEOPLE),
            NotionDatabasePropertyDefinition.select("상태", "작성 중", "공유 완료"),
            NotionDatabasePropertyDefinition.of("블로커 있음", NotionDatabasePropertyType.CHECKBOX),
            NotionDatabasePropertyDefinition.of("태그", NotionDatabasePropertyType.MULTI_SELECT),
            NotionDatabasePropertyDefinition.of("생성 일시", NotionDatabasePropertyType.CREATED_TIME),
            NotionDatabasePropertyDefinition.of("수정 일시", NotionDatabasePropertyType.LAST_EDITED_TIME)
    )),
    DECISION("의사결정", List.of(
            NotionDatabasePropertyDefinition.of("결정 사항", NotionDatabasePropertyType.TITLE),
            NotionDatabasePropertyDefinition.of("결정일", NotionDatabasePropertyType.DATE),
            NotionDatabasePropertyDefinition.of("결정자", NotionDatabasePropertyType.PEOPLE),
            NotionDatabasePropertyDefinition.select("상태", "제안", "검토 중", "확정", "폐기"),
            NotionDatabasePropertyDefinition.select("영향도", "낮음", "보통", "높음"),
            NotionDatabasePropertyDefinition.of("태그", NotionDatabasePropertyType.MULTI_SELECT),
            NotionDatabasePropertyDefinition.of("생성 일시", NotionDatabasePropertyType.CREATED_TIME),
            NotionDatabasePropertyDefinition.of("수정 일시", NotionDatabasePropertyType.LAST_EDITED_TIME)
    )),
    TROUBLESHOOTING("트러블슈팅", List.of(
            NotionDatabasePropertyDefinition.of("이슈명", NotionDatabasePropertyType.TITLE),
            NotionDatabasePropertyDefinition.of("발생 일시", NotionDatabasePropertyType.DATE),
            NotionDatabasePropertyDefinition.of("해결 일시", NotionDatabasePropertyType.DATE),
            NotionDatabasePropertyDefinition.of("담당자", NotionDatabasePropertyType.PEOPLE),
            NotionDatabasePropertyDefinition.select("상태", "접수", "분석 중", "해결", "보류"),
            NotionDatabasePropertyDefinition.select("심각도", "낮음", "보통", "높음", "긴급"),
            NotionDatabasePropertyDefinition.of("재발 방지 완료", NotionDatabasePropertyType.CHECKBOX),
            NotionDatabasePropertyDefinition.of("태그", NotionDatabasePropertyType.MULTI_SELECT),
            NotionDatabasePropertyDefinition.of("생성 일시", NotionDatabasePropertyType.CREATED_TIME),
            NotionDatabasePropertyDefinition.of("수정 일시", NotionDatabasePropertyType.LAST_EDITED_TIME)
    ));

    private final String databaseTitle;
    private final List<NotionDatabasePropertyDefinition> properties;

    /** 용도별 고정 제목과 속성 목록을 불변 값으로 보관한다. */
    NotionDatabasePurpose(String databaseTitle, List<NotionDatabasePropertyDefinition> properties) {
        this.databaseTitle = databaseTitle;
        this.properties = List.copyOf(properties);
    }

    /** 사용자에게 표시할 기본 Database 제목을 반환한다. */
    public String databaseTitle() {
        return databaseTitle;
    }

    /** Notion initial_data_source에 전송할 고정 속성을 ADR 순서대로 반환한다. */
    public List<NotionDatabasePropertyDefinition> properties() {
        return properties;
    }

    public String titlePropertyName() {
        return properties.stream()
                .filter(property -> property.type() == NotionDatabasePropertyType.TITLE)
                .map(NotionDatabasePropertyDefinition::name)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("title property is required"));
    }
}
