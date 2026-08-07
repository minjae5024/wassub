package com.sixmen.backend.integration.jenkins.dto;

import com.sixmen.backend.integration.jenkins.client.JenkinsJobParameters;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * job의 파라미터 정의. 프론트가 빌드 전에 입력 폼이 필요한지, 어떤 입력이 필요한지 판단한다.
 *
 * <p>{@code parameters}가 비어 있으면 파라미터 없는 job이다.
 *
 * @param jobName    조회한 job fullName
 * @param parameters 파라미터 정의. 정의 순서를 그대로 유지한다
 */
public record JenkinsJobParametersResponse(
        String jobName,
        List<Parameter> parameters
) {

    public static JenkinsJobParametersResponse from(String jobName, JenkinsJobParameters fetched) {
        return new JenkinsJobParametersResponse(
                jobName,
                fetched.definitions().stream().map(Parameter::from).toList());
    }

    /** 비밀 파라미터가 하나라도 있는지. 있으면 수동 빌드를 막는다. */
    public boolean hasPassword() {
        return parameters.stream().anyMatch(parameter -> parameter.type() == ParameterType.PASSWORD);
    }

    /**
     * @param defaultValue 기본값. 없으면 {@code null}. 비밀 파라미터는 Jenkins가 주지 않으므로 항상 {@code null}
     * @param choices      {@code CHOICE}일 때의 선택지. 그 외에는 {@code null}
     */
    public record Parameter(
            String name,
            ParameterType type,
            String description,
            @Schema(description = "기본값. 없으면 null") String defaultValue,
            @Schema(description = "CHOICE일 때의 선택지") List<String> choices
    ) {

        static Parameter from(JenkinsJobParameters.Definition definition) {
            return new Parameter(
                    definition.name(),
                    ParameterType.from(definition.type()),
                    definition.description(),
                    definition.defaultValueOrNull(),
                    definition.choices());
        }
    }

    /**
     * 프론트가 렌더링할 입력 종류.
     *
     * <p>Jenkins의 {@code type}은 클래스 단순명이고 플러그인이 자기 종류를 추가할 수 있어 닫힌
     * 집합이 아니다. 화면이 다룰 수 있는 형태로 좁혀서 준다.
     */
    @Schema(description = "파라미터 입력 종류. OTHER는 화면에서 문자열 입력으로 다룬다")
    public enum ParameterType {

        STRING,
        BOOLEAN,
        CHOICE,
        /** 값을 우리 API로 받지 않는다. 이 파라미터가 있는 job은 수동 빌드가 막힌다. */
        PASSWORD,
        /** 우리가 형태를 확인하지 않은 종류. 플러그인이 추가한 파라미터가 여기로 온다. */
        OTHER;

        /** Jenkins 클래스 단순명 → 화면 종류. 실측으로 형태를 확인한 넷만 매핑한다. */
        static ParameterType from(String jenkinsType) {
            if (jenkinsType == null) {
                return OTHER;
            }
            return switch (jenkinsType) {
                case "StringParameterDefinition" -> STRING;
                case "BooleanParameterDefinition" -> BOOLEAN;
                case "ChoiceParameterDefinition" -> CHOICE;
                case "PasswordParameterDefinition" -> PASSWORD;
                default -> OTHER;
            };
        }
    }
}
