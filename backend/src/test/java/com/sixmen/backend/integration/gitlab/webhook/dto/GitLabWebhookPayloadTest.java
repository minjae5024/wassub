package com.sixmen.backend.integration.gitlab.webhook.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GitLabWebhookPayloadTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("MR Hook은 object_attributes.iid에서 MR 번호를 읽는다")
    void resolvedMrIid_readsObjectAttributesForMergeRequestHook() throws Exception {
        GitLabWebhookPayload payload = objectMapper.readValue("""
                {"project":{"id":502},"object_attributes":{"iid":42,"action":"update"}}
                """, GitLabWebhookPayload.class);

        assertThat(payload.resolvedMrIid("Merge Request Hook")).isEqualTo(42L);
    }

    @Test
    @DisplayName("Note Hook은 최상위 merge_request.iid에서 MR 번호를 읽는다")
    void resolvedMrIid_readsMergeRequestRefForNoteHook() throws Exception {
        GitLabWebhookPayload payload = objectMapper.readValue("""
                {"project":{"id":502},
                 "object_attributes":{"id":2686001,"action":"create","noteable_type":"MergeRequest",
                                      "note":"LGTM"},
                 "merge_request":{"iid":42}}
                """, GitLabWebhookPayload.class);

        assertThat(payload.resolvedMrIid("Note Hook")).isEqualTo(42L);
        assertThat(payload.objectAttributes().noteableType()).isEqualTo("MergeRequest");
    }

    // 2026-08-03 실측 payload(MR 112)에서 AI 리뷰 분기에 쓰는 필드만 발췌했다.
    private static final String UPDATE_WITH_OLDREV = """
            {"project":{"id":1373907},
             "object_attributes":{
               "iid":112,"action":"update","draft":false,"state":"opened",
               "oldrev":"261c40d90fb8e1344e2fe3c4836c4d3ee84cc8e7",
               "last_commit":{"id":"e66e4e0e8f85e74adc5df8fc07f250d55f0e1164"}}}
            """;

    private static final String OPEN_WITHOUT_OLDREV = """
            {"project":{"id":1373907},
             "object_attributes":{
               "iid":111,"action":"open","draft":false,"state":"opened",
               "last_commit":{"id":"c46e0cbd75490728bfb5d788645c8ade2ac88db1"}}}
            """;

    @Test
    @DisplayName("역직렬화_코드가 바뀐 update_oldrev와 last_commit을 읽는다")
    void deserialize_updateWithCodeChange_readsOldrevAndLastCommit() throws Exception {
        GitLabWebhookPayload payload = objectMapper.readValue(UPDATE_WITH_OLDREV, GitLabWebhookPayload.class);

        var attrs = payload.objectAttributes();
        assertThat(attrs.oldrev()).isEqualTo("261c40d90fb8e1344e2fe3c4836c4d3ee84cc8e7");
        assertThat(attrs.lastCommit().id()).isEqualTo("e66e4e0e8f85e74adc5df8fc07f250d55f0e1164");
        assertThat(attrs.draft()).isFalse();
        assertThat(attrs.state()).isEqualTo("opened");
    }

    @Test
    @DisplayName("역직렬화_MR 최초 생성_oldrev가 없다")
    void deserialize_openAction_hasNoOldrev() throws Exception {
        // Why: open에는 이전 SHA가 없으니 oldrev가 없는 것이 정상이다. oldrev는 update 안에서만 구분자다.
        GitLabWebhookPayload payload = objectMapper.readValue(OPEN_WITHOUT_OLDREV, GitLabWebhookPayload.class);

        assertThat(payload.objectAttributes().oldrev()).isNull();
        assertThat(payload.objectAttributes().lastCommit().id())
                .isEqualTo("c46e0cbd75490728bfb5d788645c8ade2ac88db1");
    }

    @Test
    @DisplayName("역직렬화_last_commit이 없는 이벤트_null로 두고 실패하지 않는다")
    void deserialize_withoutLastCommit_doesNotFail() throws Exception {
        GitLabWebhookPayload payload = objectMapper.readValue(
                "{\"project\":{\"id\":1},\"object_attributes\":{\"iid\":1,\"action\":\"approved\"}}",
                GitLabWebhookPayload.class);

        assertThat(payload.objectAttributes().lastCommit()).isNull();
        assertThat(payload.objectAttributes().draft()).isNull();
    }

    @Test
    @DisplayName("역직렬화_Note Hook 본문_note 필드를 읽는다")
    void deserialize_noteHook_readsNoteBody() throws Exception {
        // Why: AI가 쓴 note를 marker로 걸러내려면 본문이 필요하다. 웹훅의 본문 필드는
        // Notes API의 body가 아니라 object_attributes.note다.
        GitLabWebhookPayload payload = objectMapper.readValue("""
                {"project":{"id":1},
                 "object_attributes":{"id":7,"action":"create","noteable_type":"MergeRequest",
                 "note":"## AI 리뷰 <!-- ssagy-ai-review:job-1 -->"},
                 "merge_request":{"iid":42}}
                """, GitLabWebhookPayload.class);

        assertThat(payload.objectAttributes().note()).contains("ssagy-ai-review:job-1");
    }
}
