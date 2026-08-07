package com.sixmen.backend.integration.notion.database.domain;

import java.util.List;
import java.util.Objects;

/** 고정 Database 속성의 표시 이름·Notion 유형·선택 항목을 함께 보존한다. */
public record NotionDatabasePropertyDefinition(
        String name,
        NotionDatabasePropertyType type,
        List<String> options
) {

    /** 외부에서 받은 목록을 방어 복사해 고정 스키마가 변경되지 않게 한다. */
    public NotionDatabasePropertyDefinition {
        name = Objects.requireNonNull(name, "name");
        type = Objects.requireNonNull(type, "type");
        options = List.copyOf(Objects.requireNonNull(options, "options"));
        if (type != NotionDatabasePropertyType.SELECT && !options.isEmpty()) {
            throw new IllegalArgumentException("SELECT 외의 속성은 선택 항목을 가질 수 없습니다.");
        }
    }

    /** 선택 항목이 없는 Notion 속성 정의를 만든다. */
    public static NotionDatabasePropertyDefinition of(String name, NotionDatabasePropertyType type) {
        return new NotionDatabasePropertyDefinition(name, type, List.of());
    }

    /** 지정한 순서대로 Notion select 선택 항목을 가진 속성 정의를 만든다. */
    public static NotionDatabasePropertyDefinition select(String name, String... options) {
        return new NotionDatabasePropertyDefinition(name, NotionDatabasePropertyType.SELECT, List.of(options));
    }
}
