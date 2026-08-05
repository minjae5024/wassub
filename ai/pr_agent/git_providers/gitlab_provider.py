import re
from typing import Optional, Tuple
from urllib.parse import urlparse

import gitlab
from gitlab import GitlabGetError

from pr_agent.algo.types import EDIT_TYPE, FilePatchInfo

from ..algo.file_filter import filter_ignored
from ..algo.git_patch_processing import decode_if_bytes
from ..algo.language_handler import is_valid_file
from ..algo.utils import clip_tokens, load_large_diff
from ..config_loader import get_settings
from ..log import get_logger
from .git_provider import MAX_FILES_ALLOWED_FULL, GitProvider


class DiffNotFoundError(Exception):
    """머지 리퀘스트의 diff를 찾을 수 없을 때 발생시킨다."""
    pass

class GitLabProvider(GitProvider):

    def __init__(self, merge_request_url: Optional[str] = None, incremental: Optional[bool] = False,
                 *, project_id: Optional[int] = None, mr_iid: Optional[int] = None,
                 pat: Optional[str] = None):
        """GitLab 클라이언트를 생성하고 MR을 로드한다.

        MR 식별은 두 가지 경로를 지원한다:
          - URL 경로: merge_request_url을 파싱해 (프로젝트 경로, MR iid)를 얻는다
          - ID 경로: project_id + mr_iid를 그대로 쓴다 (worker가 쓰는 경로,
            docs/review/README.md 4.6). 이때 pr_url은 MR 로드 후 web_url로 채운다.

        PAT는 두 경로로 받는다:
          - pat 인자: worker(서버) 경로에서 작업별 PAT를 받는다. 우선순위 1.
          - 전역 설정(GITLAB.PERSONAL_ACCESS_TOKEN): CLI 경로 등 pat가 없을 때의 폴백.
        둘 다 없으면 ValueError → 여기서 인증 실패가 드러난다.
        URL·SSL_VERIFY는 작업마다 안 바뀌므로 전역 설정에서 읽는다.
        """
        gitlab_url = get_settings().get("GITLAB.URL", None)
        if not gitlab_url:
            raise ValueError("GitLab URL is not set in the config file")
        self.gitlab_url = gitlab_url
        ssl_verify = get_settings().get("GITLAB.SSL_VERIFY", True)
        # PAT: 인자 우선, 없으면 전역 설정 폴백 (CLI 호환).
        gitlab_access_token = pat or get_settings().get("GITLAB.PERSONAL_ACCESS_TOKEN", None)
        if not gitlab_access_token:
            raise ValueError("GitLab personal access token is not provided")
        # SSAGY: PAT(private_token) 인증 방식으로 고정하여 인스턴스 생성.
        try:
            self.gl = gitlab.Gitlab(
                url=gitlab_url,
                private_token=gitlab_access_token,
                ssl_verify=ssl_verify
            )
        except Exception as e:
            get_logger().error(f"Failed to create GitLab instance: {e}")
            raise ValueError(f"Unable to authenticate with GitLab: {e}")
        self.max_comment_chars = 65000
        self.id_project = project_id
        self.id_mr = mr_iid
        self.mr = None
        self.diff_files = None
        self.git_files = None
        self.temp_comments = []
        # SSAGY 삭제: self._submodule_cache (서브모듈 확장 헬퍼 제거로 미사용).
        self.pr_url = merge_request_url
        self._set_merge_request(merge_request_url)
        self.RE_HUNK_HEADER = re.compile(
            r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@[ ]?(.*)")
        self.incremental = incremental

    # SSAGY 삭제: 서브모듈 diff 확장 헬퍼 일체 (_get_gitmodules_map /
    # _url_to_project_path / _project_by_path / _compare_submodule /
    # _expand_submodule_changes). 서브모듈을 쓰는 SSAFY 교육생 리포가 거의 없고,
    # docs/analysis/04 재사용 범위에도 포함되지 않아 제거. 아래 get_diff_files/get_files
    # 의 _expand_submodule_changes 호출부도 raw_changes 그대로 사용하도록 정리함.

    def is_supported(self, capability: str) -> bool:
        if capability in ['get_issue_comments', 'create_inline_comment', 'publish_inline_comments',
            'publish_file_comments']: # gfm_markdown은 gitlab에서 지원된다!
            return False
        if capability == "push_code" and get_settings().config.restricted_mode:
            return False
        return True

    # def _get_project_path_from_pr_or_issue_url(self, pr_or_issue_url: str) -> str:
    #     repo_project_path = None
    #     if 'issues' in pr_or_issue_url:
    #         # git repo url만 얻기 위한 것이므로 'issues'를 'merge_requests'로 바꾼다. gitlab provider는 issue url을 지원하지 않기 때문:
    #         pr_or_issue_url = pr_or_issue_url.replace('issues', 'merge_requests')
    #     if 'merge_requests' in pr_or_issue_url:
    #         repo_project_path, _ = self._parse_merge_request_url(pr_or_issue_url)
    #     if not repo_project_path:
    #         get_logger().error(f"url is not a valid merge requests url: {pr_or_issue_url}")
    #         return ""
    #     return repo_project_path

    # SSAGY 삭제: get_git_repo_url / get_canonical_url_parts.
    # 둘 다 이미 주석 처리된 _get_project_path_from_pr_or_issue_url 에 의존하는 dead path 였고,
    # SSAGY pr_agent 어디에서도 호출되지 않음. (docs/analysis/04 — GitLab 읽기만 사용)

    @property
    def pr(self):
        '''GitLab에서는 pull request(PR) 대신 merge request(MR)라는 용어를 사용한다'''
        return self.mr

    def _set_merge_request(self, merge_request_url: Optional[str]):
        """(프로젝트ID, MR번호)로 PAT를 써서 MR 객체를 로드한다.

        ID 경로(생성자에 project_id/mr_iid가 온 경우)는 URL 파싱을 건너뛴다.
        이후 모든 GitLab API 호출(diff, 코멘트 등)의 기반이 self.mr이다.
        SSAGY에서는 diff/설명 조회까지만 쓰고, 코멘트 게시는 Spring이 한다.
        """
        if self.id_project is None:
            self.id_project, self.id_mr = self._parse_merge_request_url(merge_request_url)
        self.mr = self._get_merge_request()  # PAT로 API 호출해 MR 로드
        if not self.pr_url:
            # ID 경로에서는 URL이 없으므로 MR 로드 후 web_url로 채운다
            # (pr_url은 로그·프롬프트 링크 생성에 쓰인다).
            self.pr_url = self.mr.web_url
        try:
            self.last_diff = self.mr.diffs.list(get_all=True)[-1]
        except IndexError as e:
            get_logger().error(f"Could not get diff for merge request {self.id_mr}")
            raise DiffNotFoundError(f"Could not get diff for merge request {self.id_mr}") from e

    def get_pr_file_content(self, file_path: str, branch: str) -> str:
        """지정한 브랜치(커밋 SHA)에서 파일 전체 내용을 가져온다.

        맥락 확장(extend_patch)을 위해 원본 파일 전체가 필요할 때 호출된다.
        새 파일(생성)이면 base_sha에 파일이 없어 404 → 빈 문자열 반환.
        ★ docs/analysis/06: 100개 파일이라도 mr.changes() 1회 + 이 함수로
          최대 50개 파일까지만 원본을 가져온다 (MAX_FILES_ALLOWED_FULL).
        """
        try:
            file_obj = self.gl.projects.get(self.id_project).files.get(file_path, branch)
            content = file_obj.decode()
            return decode_if_bytes(content)
        except GitlabGetError:
            # 파일 생성(새 파일)인 경우 404. diff용 빈 문자열을 반환한다.
            return ''
        except Exception as e:
            get_logger().warning(f"Error retrieving file {file_path} from branch {branch}: {e}")
            return ''

    # SSAGY 삭제: create_or_update_pr_file.
    # GitLab 저장소에 파일을 쓰는(생성/수정) 메서드. SSAGY에서는 GitLab 쓰기를 Spring이 담당하므로
    # FastAPI 측에서 파일 쓰기를 할 일이 없고, 호출처도 없음. (docs/analysis/04)

    def get_diff_files(self) -> list[FilePatchInfo]:
        """
        GitLab의 풀 리퀘스트에서 수정/추가/삭제/이름변경된 파일 목록을, 각 파일의 내용 및
        패치 정보와 함께 조회한다.

        Returns:
            diff_files (List[FilePatchInfo]): 머지 리퀘스트에서 수정/추가/삭제/이름변경된
            파일들을 나타내는 FilePatchInfo 객체 리스트.
        """

        if self.diff_files:
            return self.diff_files

        # ★ 핵심: mr.changes()를 1회 호출하면 모든 변경 파일의 diff가 한 번에 온다.
        #   100개 파일이어도 이 1회 호출로 전부 수신된다. (docs/analysis/06)
        raw_changes = self.mr.changes().get('changes', [])
        # SSAGY: 서브모듈 diff 확장(_expand_submodule_changes)은 미사용이라 제거.
        diffs_original = raw_changes
        # ignore.toml의 무시 패턴에 해당하는 파일은 걸러낸다.
        diffs = filter_ignored(diffs_original, 'gitlab')
        if diffs != diffs_original:
            try:
                names_original = [diff['new_path'] for diff in diffs_original]
                names_filtered = [diff['new_path'] for diff in diffs]
                get_logger().info(f"Filtered out [ignore] files for merge request {self.id_mr}", extra={
                    'original_files': names_original,
                    'filtered_files': names_filtered
                })
            except Exception as e:
                pass

        diff_files = []
        invalid_files_names = []
        counter_valid = 0
        for diff in diffs:
            if not is_valid_file(diff['new_path']):
                invalid_files_names.append(diff['new_path'])
                continue

            # ★ 맥락 확장을 위한 원본 파일 로드는 MAX_FILES_ALLOWED_FULL(=50)개까지만.
            #   그 이상은 diff만 쓰고 원본은 가져오지 않는다(맥락 확장 포기).
            #   50개 초과 파일은 diff 텍스트 자체는 mr.changes()에 이미 있으므로
            #   리뷰는 가능하되, 주변 코드 맥락은 생략된다. (docs/analysis/06)
            counter_valid += 1
            if counter_valid < MAX_FILES_ALLOWED_FULL or not diff['diff']:
                original_file_content_str = self.get_pr_file_content(diff['old_path'], self.mr.diff_refs['base_sha'])
                new_file_content_str = self.get_pr_file_content(diff['new_path'], self.mr.diff_refs['head_sha'])
            else:
                if counter_valid == MAX_FILES_ALLOWED_FULL:
                    get_logger().info(f"Too many files in PR, will avoid loading full content for rest of files")
                original_file_content_str = ''
                new_file_content_str = ''

            # 컨텐츠가 올바르게 디코딩되었는지 확인
            original_file_content_str = decode_if_bytes(original_file_content_str)
            new_file_content_str = decode_if_bytes(new_file_content_str)

            edit_type = EDIT_TYPE.MODIFIED
            if diff['new_file']:
                edit_type = EDIT_TYPE.ADDED
            elif diff['deleted_file']:
                edit_type = EDIT_TYPE.DELETED
            elif diff['renamed_file']:
                edit_type = EDIT_TYPE.RENAMED

            filename = diff['new_path']
            patch = diff['diff']
            if not patch:
                patch = load_large_diff(filename, new_file_content_str, original_file_content_str)


            # 추가/삭제된 라인 수 계산
            patch_lines = patch.splitlines(keepends=True)
            num_plus_lines = len([line for line in patch_lines if line.startswith('+')])
            num_minus_lines = len([line for line in patch_lines if line.startswith('-')])
            diff_files.append(
                FilePatchInfo(original_file_content_str, new_file_content_str,
                              patch=patch,
                              filename=filename,
                              edit_type=edit_type,
                              old_filename=None if diff['old_path'] == diff['new_path'] else diff['old_path'],
                              num_plus_lines=num_plus_lines,
                              num_minus_lines=num_minus_lines, ))
        if invalid_files_names:
            get_logger().info(f"Filtered out files with invalid extensions: {invalid_files_names}")

        self.diff_files = diff_files
        return diff_files

    def get_files(self) -> list:
        if not self.git_files:
            raw_changes = self.mr.changes().get('changes', [])
            # SSAGY: 서브모듈 diff 확장(_expand_submodule_changes)은 미사용이라 제거.
            self.git_files = [c.get('new_path') for c in raw_changes if c.get('new_path')]
        return self.git_files

    # SSAGY 삭제: publish_description. 부모 추상 메서드가 제거됐고, /describe tool 도 없어
    # MR 제목/설명 갱신(GitLab 쓰기)을 FastAPI가 할 일이 없음. Spring 담당.

    def get_latest_commit_url(self):
        try:
            return self.mr.commits().next().web_url
        except StopIteration: # 커밋이 없는 경우
            return ""
        except Exception as e:
            get_logger().exception(f"Could not get latest commit URL: {e}")
            return ""

    def get_comment_url(self, comment):
        return f"{self.mr.web_url}#note_{comment.id}"

    def publish_persistent_comment(self, pr_comment: str,
                                   initial_header: str,
                                   update_header: bool = True,
                                   name='review',
                                   final_update_message=True):
        # 🟡 SSAGY: 코멘트 게시는 Spring 담당.
        # 본문은 유지하지만, 실제 호출은 pr_reviewer/utils의 config-에러 게시 경로에서만 발생.
        # 해당 호출처 정리는 별도 작업으로 진행 (docs/analysis/02 ⑦).
        self.publish_persistent_comment_full(pr_comment, initial_header, update_header, name, final_update_message)

    def publish_comment(self, mr_comment: str, is_temporary: bool = False):
        # 🟡 SSAGY: 코멘트 게시는 Spring 담당.
        # 본문은 유지하지만, 실제 호출은 pr_reviewer(auto_approve_logic) / utils(config-에러 폴백) 경로에서만 발생.
        # 해당 호출처 정리는 별도 작업으로 진행 (docs/analysis/02 ⑦).
        if is_temporary and not get_settings().config.publish_output_progress:
            get_logger().debug(f"Skipping publish_comment for temporary comment: {mr_comment}")
            return None
        mr_comment = self.limit_output_characters(mr_comment, self.max_comment_chars)
        comment = self.mr.notes.create({'body': mr_comment})
        if is_temporary:
            self.temp_comments.append(comment)
        return comment

    def edit_comment(self, comment, body: str):
        # SSAGY 보존: 부모 publish_persistent_comment_full(config-에러 게시 경로) 템플릿에서 참조.
        # GitLab 쓰기지만 config-에러 알림 안전망 경로라 본문은 no-op으로 남김.
        pass

    # SSAGY 삭제: edit_comment_from_comment_id / reply_to_comment_from_comment_id /
    # publish_inline_comment / create_inline_comment / create_inline_comments /
    # get_comment_body_from_comment_id / send_inline_comment.
    # 모두 GitLab 쓰기(코멘트/인라인 게시) 이거나 호출처 없는 stub.
    # 부모 추상 메서드도 제거됐고, SSAGY에 /improve /describe tool 이 없어 dead path.

    # SSAGY 삭제: get_relevant_diff.
    # 인라인 코멘트 게시(send_inline_comment)에서 정확한 SHA를 찾기 위한 헬퍼.
    # 인라인 코멘트/코드 제안 게시는 SSAGY에서 사용하지 않으므로 dead path 였음.

    # SSAGY 삭제: publish_code_suggestions / publish_file_comments.
    # 부모 추상 메서드 제거됨. /improve tool 없고 GitLab 쓰기(Spring 담당)라 dead path.

    # SSAGY 삭제: search_line / find_in_file / get_edit_type.
    # 모두 인라인 코멘트 게시(publish_inline_comment) 경로에서만 호출되는 헬퍼.
    # SSAGY는 인라인 코멘트를 게시하지 않으므로 dead path 였음. (docs/analysis/04)

    # SSAGY 삭제: remove_initial_comment. 임시 코멘트 삭제용이나, publish_comment 가
    # 임시 코멘트를 만들지 않아 의미 없음. 부모 추상 메서드도 제거됨.

    def remove_comment(self, comment):
        try:
            comment.delete()
        except Exception as e:
            get_logger().exception(f"Failed to remove comment, error: {e}")

    def get_title(self):
        return self.mr.title

    def get_languages(self):
        languages = self.gl.projects.get(self.id_project).languages()
        return languages

    def get_pr_branch(self):
        return self.mr.source_branch

    # SSAGY 삭제: get_pr_owner_id.
    # GitLab.com 전용 전역 설정(_get_global_repo_settings)에서만 쓰이던 헬퍼.
    # 해당 전역 설정 경로 자체가 SSAGY 셀프호스팅에서는 dead path라 함께 정리함.

    def get_pr_description_full(self):
        return self.mr.description

    def get_issue_comments(self):
        return self.mr.notes.list(get_all=True)[::-1]

    def get_repo_settings(self):
        settings_files = []
        # SSAGY 삭제: _get_global_repo_settings / _fetch_global_repo_settings 호출 제거.
        # 이들은 GitLab.com 그룹 전용 전역 설정(<group>/pr-agent-settings/.pr_agent.toml) 로드로,
        # SSAGY 셀프호스팅(lab.ssafy.com)에서는 host != "gitlab.com" 이라 항상 "" 반환하는 dead path 였음.
        try:
            main_branch = self.gl.projects.get(self.id_project).default_branch
            contents = self.gl.projects.get(self.id_project).files.get(file_path='.pr_agent.toml', ref=main_branch).decode()
            if contents:
                settings_files.append(("local", contents))
        except GitlabGetError:
            pass  # 로컬 .pr_agent.toml이 없는 것은 예상된 상황
        except Exception as e:
            get_logger().warning(f"Failed to load local .pr_agent.toml file, error: {e}")
        return settings_files if settings_files else ""

    def get_repo_file_content(self, file_path: str, from_default_branch: bool = False):
        try:
            project = self.gl.projects.get(self.id_project)
            # 다른 provider들과 동일하게 MR의 target 브랜치(머지되어 들어가는 브랜치)에서 읽는다.
            # MR 컨텍스트가 아니거나 from_default_branch가 요청된 경우에는 항상
            # 프로젝트 기본 브랜치로 폴백한다.
            if from_default_branch:
                ref = project.default_branch
            else:
                ref = getattr(self.mr, "target_branch", None) or project.default_branch
            contents = project.files.get(file_path=file_path, ref=ref).decode()
            return decode_if_bytes(contents)
        except GitlabGetError:
            return ""

    # SSAGY 삭제: get_workspace_name. 호출처 없음. (부모에도 미선언)

    # SSAGY 삭제: add_eyes_reaction / remove_reaction.
    # 리액션은 GitLab 쓰기(Spring 담당). FastAPI가 note를 작성하지 않으므로 리액션을 달 이유 없음.
    # 부모 추상 메서드도 제거됐고 호출처도 없음.

    def _parse_merge_request_url(self, merge_request_url: str) -> Tuple[str, int]:
        parsed_url = urlparse(merge_request_url)

        path_parts = parsed_url.path.strip('/').split('/')
        if 'merge_requests' not in path_parts:
            raise ValueError("The provided URL does not appear to be a GitLab merge request URL")

        mr_index = path_parts.index('merge_requests')
        # 'merge_requests' 뒤에 ID가 존재하는지 확인
        if len(path_parts) <= mr_index + 1:
            raise ValueError("The provided URL does not contain a merge request ID")

        try:
            mr_id = int(path_parts[mr_index + 1])
        except ValueError as e:
            raise ValueError("Unable to convert merge request ID to integer") from e

        # 특수 구분자(-) 처리
        project_path = "/".join(path_parts[:mr_index])
        if project_path.endswith('/-'):
            project_path = project_path[:-2]

        # 'merge_requests' 앞의 경로와 ID를 반환
        return project_path, mr_id

    def _get_merge_request(self):
        mr = self.gl.projects.get(self.id_project).mergerequests.get(self.id_mr)
        return mr

    # SSAGY 삭제: get_user_id. 호출처 없음. 부모 추상 메서드도 제거됨.

    def publish_labels(self, pr_types):
        # 🟡 SSAGY: 라벨 게시는 GitLab 쓰기 → Spring 담당 예정.
        # 현재는 pr_reviewer.py 의 set_review_labels() 가 이 메서드를 호출하는 코드가 살아있어
        # 본문을 유지함. 해당 호출처(pr_reviewer.py) 정리는 별도 작업으로 진행 (docs/analysis/04).
        try:
            # ``self.mr.labels``에 직접 대입하는 대신 증분(incremental) diff를 보낸다.
            # 직접 대입하면 배열 전체를 PUT하게 되어, 이 스냅샷을 뜬 이후 MR에 추가된
            # 라벨이 지워져 버린다. python-gitlab은 ``add_labels`` / ``remove_labels``를
            # ``PUT /projects/:id/merge_requests/:merge_request_iid``의 동일한 이름의
            # 파라미터로 그대로 전달하므로, 스냅샷이 보지 못한 라벨은 서버에서
            # 건드리지 않은 채로 남는다.
            desired = set(pr_types)
            current = set(self._read_mr_labels())
            to_add = sorted(desired - current)
            to_remove = sorted(current - desired)
            if not to_add and not to_remove:
                return
            try:
                if to_add:
                    self.mr.add_labels = ",".join(to_add)
                if to_remove:
                    self.mr.remove_labels = ",".join(to_remove)
                self.mr.save()
            finally:
                # save()는 성공 시 대기 중인 속성(pending attributes)을 지우지만, 예외가
                # 발생하면 지우지 않는다. 나중에 실행되는(publish_description이 곧이어
                # 실행하는) 관련 없는 save() 호출이 이 diff를 다시 보내지 않도록 지워준다.
                self._clear_pending_mr_attrs("add_labels", "remove_labels")
        except Exception as e:
            get_logger().warning(f"Failed to publish labels, error: {e}")

    def _read_mr_labels(self):
        # ``mr.labels``를 읽는 것도 부작용이 없지 않다: python-gitlab은 리스트를 제자리에서
        # (in-place) 수정하는 것을 감지할 수 없어서, __getattr__이 저장이 보장되도록 모든
        # 리스트 속성을 pending-attribute 집합에 복사해 넣는다. 이를 그대로 두면 이 MR에 대한
        # 다음 save() 호출이 라벨 배열 전체를 PUT하게 되는데, 이는 add/remove diff가 애초에
        # 막으려던 덮어쓰기 그 자체다. 읽기가 정말 읽기로만 남도록 다시 지워준다.
        labels = self.mr.labels or []
        self._clear_pending_mr_attrs("labels")
        return list(labels)

    def _clear_pending_mr_attrs(self, *names):
        # python-gitlab은 머지 리퀘스트에 대입된 속성을 ``__dict__``가 아니라
        # ``_updated_attrs``에 보관하므로 ``delattr``로는 접근할 수 없다. 이는 private API이고
        # ``self.mr``이 python-gitlab 객체라는 보장도 없으므로, 건드리기 전에 확인한다:
        # 대기 중인 쓰기를 지우는 데 실패하더라도 호출자를 망가뜨리면 안 된다.
        pending = getattr(self.mr, "_updated_attrs", None)
        if not isinstance(pending, dict):
            return
        for name in names:
            pending.pop(name, None)

    # SSAGY 삭제: publish_inline_comments. 부모 추상 메서드 제거됨. 인라인 코멘트 일괄 게시는
    # GitLab 쓰기(Spring 담당)라 호출처 없음.

    def get_pr_labels(self, update=False):
        # 🟡 SSAGY: 라벨 게시는 Spring 담당 예정. 현재는 publish_labels 의 diff 계산을 위해
        # pr_reviewer.py:set_review_labels() 에서 호출하는 코드가 살아있어 본문을 유지함.
        # 해당 호출처 정리는 별도 작업으로 진행 (docs/analysis/04).
        # 예전에는 ``update``가 무시되었기 때문에, 사용자가 추가한 라벨을 보존하려고
        # 라벨을 다시 읽는 호출자들(PRReviewer.set_review_labels, PRDescription.run)이
        # provider가 만들어질 때 캐싱된 스냅샷을 계속 보게 되었고, 웹훅이 발생한 이후에
        # 추가된 라벨은 유실되었다.
        if update:
            try:
                self.mr = self._get_merge_request()
            except Exception as e:
                # 다른 provider들처럼 best-effort로 처리한다: 캐싱된 스냅샷으로 폴백한다.
                # publish_labels는 바로 그 스냅샷을 기준으로 diff를 계산하므로, 오래된 값을
                # 읽더라도 라벨을 망가뜨리기보다는 갱신 범위를 좁히는 정도로 그친다.
                get_logger().warning(f"Failed to refresh merge request {self.id_mr}, using cached labels, error: {e}")
        return self._read_mr_labels()

    # SSAGY 삭제: get_repo_labels. 부모 stub 제거됨. 라벨 게시/관리는 Spring 담당, 호출처 없음.

    def get_commit_messages(self):
        """
        풀 리퀘스트의 커밋 메시지들을 조회한다.

        Returns:
            str: 풀 리퀘스트의 커밋 메시지들을 담은 문자열.
        """
        max_tokens = get_settings().get("CONFIG.MAX_COMMITS_TOKENS", None)
        try:
            commit_messages_list = [commit['message'] for commit in self.mr.commits()._list]
            commit_messages_str = "\n".join([f"{i + 1}. {message}" for i, message in enumerate(commit_messages_list)])
        except Exception:
            commit_messages_str = ""
        if max_tokens:
            commit_messages_str = clip_tokens(commit_messages_str, max_tokens)
        return commit_messages_str

    # SSAGY 삭제: get_pr_id. 호출처 없음. (부모에도 미선언)

    def get_line_link(self, relevant_file: str, relevant_line_start: int, relevant_line_end: int = None) -> str:
        if relevant_line_start == -1:
            link = f"{self.gl.url}/{self.id_project}/-/blob/{self.mr.source_branch}/{relevant_file}?ref_type=heads"
        elif relevant_line_end:
            link = f"{self.gl.url}/{self.id_project}/-/blob/{self.mr.source_branch}/{relevant_file}?ref_type=heads#L{relevant_line_start}-{relevant_line_end}"
        else:
            link = f"{self.gl.url}/{self.id_project}/-/blob/{self.mr.source_branch}/{relevant_file}?ref_type=heads#L{relevant_line_start}"
        return link

    # SSAGY 삭제: generate_link_to_relevant_line_number / _prepare_clone_url_with_token.
    # - generate_link_to_relevant_line_number: 인라인 코멘트/코드 제안 게시 경로에서만 쓰이는 링크 생성 헬퍼.
    #   SSAGY는 해당 게시 경로를 쓰지 않아 dead path 였음. 호출처 없음.
    # - _prepare_clone_url_with_token: base.clone() 템플릿 전용 헬퍼. SSAGY는 로컬 클론을 하지 않고
    #   GitLab REST API로 diff/원본 파일을 조회하므로 clone 경로 자체가 dead path 였음. 호출처 없음.
