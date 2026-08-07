from abc import ABC, abstractmethod
# enum EDIT_TYPE (ADDED, DELETED, MODIFIED, RENAMED)

from pr_agent.algo.types import FilePatchInfo
from pr_agent.config_loader import get_settings
from pr_agent.log import get_logger

MAX_FILES_ALLOWED_FULL = 50

# SSAGY 삭제: get_cached_global_settings / get_git_ssl_env / _GLOBAL_SETTINGS_CACHE*.
# - get_cached_global_settings: GitLab.com 그룹 전용 전역 설정(<group>/pr-agent-settings/.pr_agent.toml)
#   캐시. SSAGY 셀프호스팅에서는 전역 설정 자체를 안 써서(get_repo_settings에서 로컬만 로드)
#   호출처가 없었음. 자식 gitlab_provider.py 의 _get_global_repo_settings/_fetch_global_repo_settings
#   도 이미 삭제됨.
# - get_git_ssl_env: clone() 경로 전용 SSL 환경 구성. SSAGY는 로컬 clone을 하지 않고
#   GitLab REST API로 diff/원본 파일을 조회하므로 clone 경로와 함께 제거됨.


class GitProvider(ABC):
    @abstractmethod
    def is_supported(self, capability: str) -> bool:
        pass

    # SSAGY 삭제: 클론 관련 일체 (get_git_repo_url / get_canonical_url_parts /
    # ScopedClonedRepo / _prepare_clone_url_with_token / _clone_inner / clone / CLONE_TIMEOUT_SEC).
    # SSAGY는 로컬 clone을 하지 않고 GitLab REST API로 diff/원본 파일을 조회함.
    # 자식 gitlab_provider.py 에서도 이미 삭제됨.

    @abstractmethod
    def get_files(self) -> list:
        pass

    @abstractmethod
    def get_diff_files(self) -> list[FilePatchInfo]:
        pass

    def get_incremental_commits(self, is_incremental):
        pass

    # SSAGY 삭제: publish_description / publish_code_suggestions (abstract).
    # - publish_description: /describe tool 이 SSAGY에 없고, MR 메타 갱신은 Spring 담당.
    # - publish_code_suggestions: /improve tool 이 없고, 코드 제안 게시는 Spring 담당.
    # 자식에 no-op 구현이 남아있으나 미사용.

    @abstractmethod
    def get_languages(self):
        pass

    @abstractmethod
    def get_pr_branch(self):
        pass

    # SSAGY 삭제: get_user_id (abstract). ssafy-ai 어디서도 호출처 없음.

    @abstractmethod
    def get_pr_description_full(self) -> str:
        pass

    def edit_comment(self, comment, body: str):
        # SSAGY 보존: publish_persistent_comment_full(config-에러 게시 경로) 템플릿에서 참조.
        pass

    # SSAGY 삭제: edit_comment_from_comment_id / get_comment_body_from_comment_id /
    # reply_to_comment_from_comment_id. 모두 호출처 없음.

    def get_pr_description(self, full: bool = True, split_changes_walkthrough=False) -> str | tuple:
        # SSAGY 단순화: 원본은 full=False 일 때 get_user_description() (/describe 전용)을
        # 호출했으나, SSAGY는 /describe tool 이 없고 항상 full=True 로 호출하므로 해당 분기와
        # get_user_description/_possible_headers/_is_generated_by_pr_agent 헬퍼를 제거함.
        from pr_agent.algo.utils import clip_tokens
        from pr_agent.config_loader import get_settings
        max_tokens_description = get_settings().get("CONFIG.MAX_DESCRIPTION_TOKENS", None)
        description = self.get_pr_description_full()
        if split_changes_walkthrough:
            if max_tokens_description:
                description = clip_tokens(description, max_tokens_description)
            return description, []
        else:
            if max_tokens_description:
                description = clip_tokens(description, max_tokens_description)
            return description

    # SSAGY 삭제: get_user_description / _possible_headers / _is_generated_by_pr_agent.
    # 모두 get_pr_description 의 full=False 경로(/describe 전용)에서만 쓰이던 헬퍼.
    # SSAGY는 /review에서 항상 full=True로 호출하므로 도달 불가. /describe tool 도 없음.

    @abstractmethod
    def get_repo_settings(self):
        pass

    def get_repo_file_content(self, file_path: str, from_default_branch: bool = False):
        return ""

    # SSAGY 삭제: get_workspace_name / get_pr_id / get_lines_link_original_file.
    # 모두 호출처 없음.

    def get_line_link(self, relevant_file: str, relevant_line_start: int, relevant_line_end: int = None) -> str:
        return ""

    #### comments operations ####
    @abstractmethod
    def publish_comment(self, pr_comment: str, is_temporary: bool = False):
        pass

    def publish_persistent_comment(self, pr_comment: str,
                                   initial_header: str,
                                   update_header: bool = True,
                                   name='review',
                                   final_update_message=True):
        return self.publish_comment(pr_comment)

    def publish_persistent_comment_full(self, pr_comment: str,
                                   initial_header: str,
                                   update_header: bool = True,
                                   name='review',
                                   final_update_message=True):
        try:
            prev_comments = list(self.get_issue_comments())
            for comment in prev_comments:
                if comment.body.startswith(initial_header):
                    latest_commit_url = self.get_latest_commit_url()
                    comment_url = self.get_comment_url(comment)
                    if update_header:
                        updated_header = f"{initial_header}\n\n#### ({name.capitalize()} updated until commit {latest_commit_url})\n"
                        pr_comment_updated = pr_comment.replace(initial_header, updated_header)
                    else:
                        pr_comment_updated = pr_comment
                    get_logger().info(f"Persistent mode - updating comment {comment_url} to latest {name} message")
                    # response = self.mr.notes.update(comment.id, {'body': pr_comment_updated})
                    self.edit_comment(comment, pr_comment_updated)
                    if final_update_message:
                        return self.publish_comment(
                            f"**[Persistent {name}]({comment_url})** updated to latest commit {latest_commit_url}")
                    return comment
        except Exception as e:
            get_logger().exception(f"Failed to update persistent review, error: {e}")
            pass
        return self.publish_comment(pr_comment)

    # SSAGY 삭제: publish_inline_comment / create_inline_comment / publish_inline_comments /
    # remove_initial_comment (모두 abstract 또는 stub). /improve 등 인라인 코멘트 tool 이
    # SSAGY에 없고 호출처도 없음.

    @abstractmethod
    def remove_comment(self, comment):
        pass

    @abstractmethod
    def get_issue_comments(self):
        pass

    def get_comment_url(self, comment) -> str:
        return ""

    # SSAGY 삭제: get_review_thread_comments / get_repo_labels / add_eyes_reaction /
    # remove_reaction / calc_pr_statistics. 모두 호출처 없음.

    #### labels operations ####
    @abstractmethod
    def publish_labels(self, labels):
        # 🟡 SSAGY dead path: 라벨 게시는 Spring 담당.
        # pr_reviewer.set_review_labels() 가 호출하나, SSAGY run()에서 set_review_labels를
        # 호출하지 않아 런타임 도달 불가. 호출처 정리는 별도 작업 (docs/analysis/04).
        pass

    @abstractmethod
    def get_pr_labels(self, update=False):
        # 🟡 SSAGY dead path: publish_labels 의 diff 계산용. set_review_labels 경로에서만.
        pass

    #### commits operations ####
    @abstractmethod
    def get_commit_messages(self):
        pass

    def get_pr_url(self) -> str:
        if hasattr(self, 'pr_url'):
            return self.pr_url
        return ""

    def get_latest_commit_url(self) -> str:
        # SSAGY 보존: publish_persistent_comment_full(config-에러 게시 경로) 템플릿에서 참조.
        return ""

    def auto_approve(self) -> bool:
        # 🟡 SSAGY dead path: auto_approve_logic 안에서 쓰이나, SSAGY run()에서
        # auto_approve_logic을 호출하지 않아 런타임 도달 불가.
        return False

    def get_num_of_files(self):
        try:
            return len(self.get_diff_files())
        except Exception as e:
            return -1

    def limit_output_characters(self, output: str, max_chars: int):
        # 🟡 SSAGY dead path: publish_comment 본문에서 코멘트 길이 제한용.
        # publish_comment 가 run()에서 미호출이므로 사실상 dead path.
        return output[:max_chars] + '...' if len(output) > max_chars else output


def get_main_pr_language(languages, files) -> str:
    """
    Get the main language of the commit. Return an empty string if cannot determine.
    """
    main_language_str = ""
    if not languages:
        get_logger().info("No languages detected")
        return main_language_str
    if not files:
        get_logger().info("No files in diff")
        return main_language_str

    try:
        top_language = max(languages, key=languages.get).lower()

        # validate that the specific commit uses the main language
        extension_list = []
        for file in files:
            if not file:
                continue
            if isinstance(file, str):
                file = FilePatchInfo(base_file=None, head_file=None, patch=None, filename=file)
            extension_list.append(file.filename.rsplit('.')[-1])

        # get the most common extension
        most_common_extension = '.' + max(set(extension_list), key=extension_list.count)
        try:
            language_extension_map_org = get_settings().language_extension_map_org
            language_extension_map = {k.lower(): v for k, v in language_extension_map_org.items()}

            if top_language in language_extension_map and most_common_extension in language_extension_map[top_language]:
                main_language_str = top_language
            else:
                for language, extensions in language_extension_map.items():
                    if most_common_extension in extensions:
                        main_language_str = language
                        break
        except Exception as e:
            get_logger().exception(f"Failed to get main language: {e}")

        ## old approach:
        # most_common_extension = max(set(extension_list), key=extension_list.count)
        # if most_common_extension == 'py' and top_language == 'python' or \
        #         most_common_extension == 'js' and top_language == 'javascript' or \
        #         most_common_extension == 'ts' and top_language == 'typescript' or \
        #         most_common_extension == 'tsx' and top_language == 'typescript' or \
        #         most_common_extension == 'go' and top_language == 'go' or \
        #         most_common_extension == 'java' and top_language == 'java' or \
        #         most_common_extension == 'c' and top_language == 'c' or \
        #         most_common_extension == 'cpp' and top_language == 'c++' or \
        #         most_common_extension == 'cs' and top_language == 'c#' or \
        #         most_common_extension == 'swift' and top_language == 'swift' or \
        #         most_common_extension == 'php' and top_language == 'php' or \
        #         most_common_extension == 'rb' and top_language == 'ruby' or \
        #         most_common_extension == 'rs' and top_language == 'rust' or \
        #         most_common_extension == 'scala' and top_language == 'scala' or \
        #         most_common_extension == 'kt' and top_language == 'kotlin' or \
        #         most_common_extension == 'pl' and top_language == 'perl' or \
        #         most_common_extension == top_language:
        #     main_language_str = top_language

    except Exception as e:
        get_logger().exception(e)

    return main_language_str




class IncrementalPR:
    def __init__(self, is_incremental: bool = False):
        self.is_incremental = is_incremental
        self.commits_range = None
        self.first_new_commit = None
        self.last_seen_commit = None

    @property
    def first_new_commit_sha(self):
        return None if self.first_new_commit is None else self.first_new_commit.sha

    @property
    def last_seen_commit_sha(self):
        return None if self.last_seen_commit is None else self.last_seen_commit.sha
