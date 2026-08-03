package com.sixmen.backend.integration.notion.database.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/** 고정 Database 용도별 제목과 속성 계약을 검증한다. */
class NotionDatabasePurposeTest {

    /** 회의록은 ADR에 정한 한국어 제목과 속성 순서를 유지해야 한다. */
    @Test
    void meetingDefinesFixedKoreanSchema() {
        assertThat(NotionDatabasePurpose.MEETING.databaseTitle()).isEqualTo("회의록");
        assertThat(NotionDatabasePurpose.MEETING.properties())
                .extracting(NotionDatabasePropertyDefinition::name)
                .containsExactly("회의명", "회의 일시", "참석자", "회의 유형", "상태", "태그", "생성 일시", "수정 일시");
        assertThat(NotionDatabasePurpose.MEETING.properties().get(3).options())
                .containsExactly("정기 회의", "기획", "기술", "회고", "기타");
    }

    /** 모든 고정 Data Source는 Notion row 제목으로 사용할 title 속성을 하나만 가져야 한다. */
    @ParameterizedTest
    @EnumSource(NotionDatabasePurpose.class)
    void eachPurposeProvidesItsOnlyTitleProperty(NotionDatabasePurpose purpose) {
        assertThat(purpose.titlePropertyName()).isNotBlank();
        assertThat(purpose.properties())
                .filteredOn(property -> property.type() == NotionDatabasePropertyType.TITLE)
                .hasSize(1);
    }

    /** 각 용도는 ADR-0007의 제목, 속성 유형과 select option 순서를 그대로 유지해야 한다. */
    @ParameterizedTest
    @MethodSource("fixedSchemas")
    void purposeDefinesExactFixedSchema(NotionDatabasePurpose purpose, String title,
                                        List<String> names, List<NotionDatabasePropertyType> types,
                                        List<List<String>> options) {
        assertThat(purpose.databaseTitle()).isEqualTo(title);
        assertThat(purpose.properties()).extracting(NotionDatabasePropertyDefinition::name).containsExactlyElementsOf(names);
        assertThat(purpose.properties()).extracting(NotionDatabasePropertyDefinition::type).containsExactlyElementsOf(types);
        assertThat(purpose.properties()).extracting(NotionDatabasePropertyDefinition::options).containsExactlyElementsOf(options);
    }

    /** 손으로 고정한 ADR-0007 스키마를 각 enum 값의 독립 기대값으로 제공한다. */
    private static Stream<Arguments> fixedSchemas() {
        return Stream.of(
                Arguments.of(NotionDatabasePurpose.MEETING, "회의록",
                        List.of("회의명", "회의 일시", "참석자", "회의 유형", "상태", "태그", "생성 일시", "수정 일시"),
                        List.of(NotionDatabasePropertyType.TITLE, NotionDatabasePropertyType.DATE, NotionDatabasePropertyType.PEOPLE,
                                NotionDatabasePropertyType.SELECT, NotionDatabasePropertyType.SELECT, NotionDatabasePropertyType.MULTI_SELECT,
                                NotionDatabasePropertyType.CREATED_TIME, NotionDatabasePropertyType.LAST_EDITED_TIME),
                        List.of(List.of(), List.of(), List.of(), List.of("정기 회의", "기획", "기술", "회고", "기타"),
                                List.of("예정", "진행 중", "완료"), List.of(), List.of(), List.of())),
                Arguments.of(NotionDatabasePurpose.DAILY_SCRUM, "데일리 스크럼",
                        List.of("스크럼 제목", "기준일", "작성자", "상태", "블로커 있음", "태그", "생성 일시", "수정 일시"),
                        List.of(NotionDatabasePropertyType.TITLE, NotionDatabasePropertyType.DATE, NotionDatabasePropertyType.PEOPLE,
                                NotionDatabasePropertyType.SELECT, NotionDatabasePropertyType.CHECKBOX, NotionDatabasePropertyType.MULTI_SELECT,
                                NotionDatabasePropertyType.CREATED_TIME, NotionDatabasePropertyType.LAST_EDITED_TIME),
                        List.of(List.of(), List.of(), List.of(), List.of("작성 중", "공유 완료"), List.of(), List.of(), List.of(), List.of())),
                Arguments.of(NotionDatabasePurpose.DECISION, "의사결정",
                        List.of("결정 사항", "결정일", "결정자", "상태", "영향도", "태그", "생성 일시", "수정 일시"),
                        List.of(NotionDatabasePropertyType.TITLE, NotionDatabasePropertyType.DATE, NotionDatabasePropertyType.PEOPLE,
                                NotionDatabasePropertyType.SELECT, NotionDatabasePropertyType.SELECT, NotionDatabasePropertyType.MULTI_SELECT,
                                NotionDatabasePropertyType.CREATED_TIME, NotionDatabasePropertyType.LAST_EDITED_TIME),
                        List.of(List.of(), List.of(), List.of(), List.of("제안", "검토 중", "확정", "폐기"),
                                List.of("낮음", "보통", "높음"), List.of(), List.of(), List.of())),
                Arguments.of(NotionDatabasePurpose.TROUBLESHOOTING, "트러블슈팅",
                        List.of("이슈명", "발생 일시", "해결 일시", "담당자", "상태", "심각도", "재발 방지 완료", "태그", "생성 일시", "수정 일시"),
                        List.of(NotionDatabasePropertyType.TITLE, NotionDatabasePropertyType.DATE, NotionDatabasePropertyType.DATE,
                                NotionDatabasePropertyType.PEOPLE, NotionDatabasePropertyType.SELECT, NotionDatabasePropertyType.SELECT,
                                NotionDatabasePropertyType.CHECKBOX, NotionDatabasePropertyType.MULTI_SELECT,
                                NotionDatabasePropertyType.CREATED_TIME, NotionDatabasePropertyType.LAST_EDITED_TIME),
                        List.of(List.of(), List.of(), List.of(), List.of(), List.of("접수", "분석 중", "해결", "보류"),
                                List.of("낮음", "보통", "높음", "긴급"), List.of(), List.of(), List.of(), List.of()))
        );
    }
}
