package com.sixmen.backend.integration.gitlab.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class GitLabProjectSettingsClient extends AbstractGitLabDashboardClient {

    private static final ParameterizedTypeReference<List<GitLabProtectedBranchRecord>> PROTECTED_BRANCH_LIST =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<GitLabTemplateRecord>> TEMPLATE_LIST =
            new ParameterizedTypeReference<>() { };

    public GitLabProjectSettingsClient(RestClient.Builder builder,
            @Value("${integration.gitlab.api-base-url}") String apiBaseUrl) {
        super(builder, apiBaseUrl);
    }

    public GitLabProjectSettingsRecord projectSettings(String accessToken, long projectId) {
        return getBody(accessToken, uri -> uri.path("/projects/{projectId}").build(projectId), GitLabProjectSettingsRecord.class);
    }

    public GitLabProjectSettingsRecord updateProjectSettings(String accessToken, long projectId, GitLabProjectSettingsUpdate update) {
        return putBody(accessToken, uri -> uri.path("/projects/{projectId}").build(projectId), update,
                GitLabProjectSettingsRecord.class);
    }

    public List<GitLabProtectedBranchRecord> protectedBranches(String accessToken, long projectId) {
        return getBody(accessToken, uri -> uri.path("/projects/{projectId}/protected_branches").build(projectId), PROTECTED_BRANCH_LIST);
    }

    public GitLabProtectedBranchRecord createProtectedBranch(String accessToken, long projectId, GitLabProtectedBranchUpdate request) {
        return postBody(accessToken, uri -> uri.path("/projects/{projectId}/protected_branches").build(projectId), request,
                GitLabProtectedBranchRecord.class);
    }

    public GitLabProtectedBranchRecord updateProtectedBranch(String accessToken, long projectId, String branchName,
            GitLabProtectedBranchUpdate request) {
        return patchBody(accessToken, uri -> uri.path("/projects/{projectId}/protected_branches/{branchName}")
                .build(projectId, branchName), request, GitLabProtectedBranchRecord.class);
    }

    public void deleteProtectedBranch(String accessToken, long projectId, String branchName) {
        delete(accessToken, uri -> uri.path("/projects/{projectId}/protected_branches/{branchName}")
                .build(projectId, branchName));
    }

    public List<GitLabTemplateRecord> gitignoreTemplates(String accessToken) {
        return getBody(accessToken, uri -> uri.path("/templates/gitignores").build(), TEMPLATE_LIST);
    }

    public GitLabTemplateRecord gitignoreTemplate(String accessToken, String name) {
        return getBody(accessToken, uri -> uri.path("/templates/gitignores/{name}").build(name), GitLabTemplateRecord.class);
    }

    public List<GitLabTemplateRecord> mergeRequestTemplates(String accessToken) {
        return getBody(accessToken, uri -> uri.path("/templates/merge_requests").build(), TEMPLATE_LIST);
    }

    public GitLabTemplateRecord mergeRequestTemplate(String accessToken, String name) {
        return getBody(accessToken, uri -> uri.path("/templates/merge_requests/{name}").build(name), GitLabTemplateRecord.class);
    }

    public GitLabFileRecord file(String accessToken, long projectId, String filePath, String ref) {
        return getBody(accessToken, uri -> uri.path("/projects/{projectId}/repository/files/{filePath}")
                .queryParam("ref", ref).build(projectId, filePath), GitLabFileRecord.class);
    }

    public GitLabFileRecord createFile(String accessToken, long projectId, String filePath, String branch, String content,
            String commitMessage) {
        return postBody(accessToken, uri -> uri.path("/projects/{projectId}/repository/files/{filePath}")
                        .build(projectId, filePath), new GitLabCreateFileRequest(branch, content, commitMessage), GitLabFileRecord.class);
    }

    public record GitLabProjectSettingsUpdate(
            @JsonProperty("merge_method") String mergeMethod,
            @JsonProperty("squash_option") String squashOption,
            @JsonProperty("merge_requests_template") String mergeRequestsTemplate,
            @JsonProperty("remove_source_branch_after_merge") boolean removeSourceBranchAfterMerge,
            @JsonProperty("only_allow_merge_if_pipeline_succeeds") boolean onlyAllowMergeIfPipelineSucceeds,
            @JsonProperty("only_allow_merge_if_all_discussions_are_resolved") boolean onlyAllowMergeIfAllDiscussionsAreResolved) { }

    // Why: GitLab이 이 boolean들을 null로 보낼 수 있어 primitive로 받으면 역직렬화가 실패한다.
    // protected_branches의 code_owner_approval_required가 실제로 null로 와서 500이 났다.
    public record GitLabProjectSettingsRecord(@JsonProperty("id") Long projectId,
            @JsonProperty("default_branch") String defaultBranch, @JsonProperty("web_url") String webUrl,
            @JsonProperty("merge_method") String mergeMethod, @JsonProperty("squash_option") String squashOption,
            @JsonProperty("merge_requests_template") String mergeRequestsTemplate,
            @JsonProperty("remove_source_branch_after_merge") Boolean removeSourceBranchAfterMerge,
            @JsonProperty("only_allow_merge_if_pipeline_succeeds") Boolean onlyAllowMergeIfPipelineSucceeds,
            @JsonProperty("only_allow_merge_if_all_discussions_are_resolved") Boolean onlyAllowMergeIfAllDiscussionsAreResolved) { }

    public record GitLabProtectedBranchUpdate(String name, @JsonProperty("allowed_to_push") int allowedToPush,
            @JsonProperty("allowed_to_merge") int allowedToMerge, @JsonProperty("allow_force_push") boolean allowForcePush,
            @JsonProperty("code_owner_approval_required") boolean codeOwnerApprovalRequired) { }

    public record GitLabProtectedBranchRecord(String name, @JsonProperty("web_url") String webUrl,
            @JsonProperty("allow_force_push") Boolean allowForcePush,
            @JsonProperty("code_owner_approval_required") Boolean codeOwnerApprovalRequired) { }

    public record GitLabTemplateRecord(String name, String key, String content) { }
    public record GitLabFileRecord(@JsonProperty("file_path") String filePath, String content) { }
    public record GitLabCreateFileRequest(String branch, String content, @JsonProperty("commit_message") String commitMessage) { }
}
