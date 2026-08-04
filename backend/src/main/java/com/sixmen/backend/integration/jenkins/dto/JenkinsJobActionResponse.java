package com.sixmen.backend.integration.jenkins.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 주입/제거 실행 결과. job마다 무슨 일이 일어났는지 하나씩 돌려준다.
 *
 * <p>Why: 전건 주입에서 job 하나가 실패해도 나머지는 처리된다(ADR-0011 결정 5). "성공/실패" 한
 * 값으로 응답하면 사용자는 어느 job이 왜 빠졌는지 알 수 없고, "성공했는데 알림이 안 오는"
 * 상태가 된다.
 *
 * @param results job별 결과
 */
public record JenkinsJobActionResponse(List<Result> results) {

    /**
     * @param name     job fullName
     * @param itemType 아이템 종류. {@link Outcome#NOT_FOUND}이면 null
     * @param outcome  이 job에 일어난 일
     * @param error    {@link Outcome#FAILED}일 때의 사유. 그 외에는 null
     */
    public record Result(String name, String itemType, Outcome outcome, String error) {

        public static Result of(String name, String itemType, Outcome outcome) {
            return new Result(name, itemType, outcome, null);
        }

        public static Result failed(String name, String itemType, String error) {
            return new Result(name, itemType, Outcome.FAILED, error);
        }

        public static Result notFound(String name) {
            return new Result(name, null, Outcome.NOT_FOUND, null);
        }
    }

    @Schema(description = "job별 처리 결과")
    public enum Outcome {

        /** 새로 주입했다. */
        INJECTED,

        /**
         * DB에는 주입 기록이 있었지만 Jenkins에는 없어 다시 주입했다.
         * 사용자가 Jenkins에서 직접 지운 경우다.
         */
        REINJECTED,

        /** DB와 Jenkins 양쪽에 이미 있어 건너뛰었다. */
        ALREADY_INJECTED,

        /** Jenkins에는 있고 DB 기록만 없어서 Jenkins는 건드리지 않고 기록만 복구했다. */
        RECORD_RESTORED,

        /** 우리 엔드포인트를 제거했다. */
        REMOVED,

        /** 제거 요청이지만 주입돼 있지 않았다. */
        NOT_INJECTED,

        /** Jenkins에서 처리하다 실패했다. 다른 job은 영향받지 않는다. */
        FAILED,

        /** 요청한 이름의 job이 Jenkins에 없다. */
        NOT_FOUND
    }
}
