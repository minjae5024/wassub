import copy
import datetime
import traceback
from collections import OrderedDict
from functools import partial
from typing import List, Tuple

import gitlab
import openai
import requests
from jinja2 import Environment, StrictUndefined

from pr_agent.algo.ai_handlers.openai_ai_handler import OpenAIHandler
from pr_agent.algo.pr_processing import (add_ai_metadata_to_diff_files,
                                         get_pr_diff,
                                         retry_with_fallback_models)
from pr_agent.algo.repo_context import build_repo_context
from pr_agent.algo.token_handler import TokenHandler
from pr_agent.config_loader import get_settings
from pr_agent.git_providers import (get_git_provider,
                                    get_git_provider_with_context)
from pr_agent.git_providers.git_provider import (IncrementalPR,
                                                 get_main_pr_language)
from pr_agent.log import get_logger
from pr_agent.algo.utils import (ModelType, PRReviewHeader,
                                 convert_to_markdown_v2,
                                 load_yaml,
                                 reorder_review_for_display)


def classify_review_exception(exc: Exception) -> Tuple[str, bool]:
    """예외 → (error_code, retryable). worker는 이 코드만 보고 재시도를 판단한다 (README §6).

    retry_with_fallback_models와 get_git_provider_with_context가 원인을 뭉개서
    (`raise ... from e`) 던지므로 __cause__ 체인을 따라가며 분류한다.
    LLM 지식은 여기(호출부 근처)에 두고 worker에는 두지 않는다.
    """
    seen: set = set()
    e: Exception = exc
    while e is not None and id(e) not in seen:
        seen.add(id(e))
        if isinstance(e, openai.RateLimitError):
            return "RATE_LIMITED", False  # tenacity가 이미 안 잡는 예외. worker도 재시도 안 함
        if isinstance(e, openai.APITimeoutError):
            return "LLM_TIMEOUT", False
        if isinstance(e, openai.BadRequestError):
            msg = str(e).lower()
            if "context" in msg and ("length" in msg or "long" in msg or "maximum" in msg or "token" in msg):
                return "CONTEXT_TOO_LONG", False
            return "INVALID_RESPONSE", False
        if isinstance(e, openai.APIError):
            return "INVALID_RESPONSE", False
        if isinstance(e, gitlab.GitlabAuthenticationError):
            return "GITLAB_AUTH", False
        if isinstance(e, gitlab.exceptions.GitlabError):
            code = getattr(e, "response_code", None)
            if code in (401, 403):
                return "GITLAB_AUTH", False
            if code == 404:
                return "GITLAB_NOT_FOUND", False
            return "GITLAB_UNAVAILABLE", True  # 5xx·기타 — tenacity는 openai만 잡으므로 worker가 재시도
        if isinstance(e, requests.exceptions.RequestException):
            return "GITLAB_UNAVAILABLE", True  # python-gitlab의 연결 실패/timeout
        e = e.__cause__
    return "UNKNOWN", False


class PRReviewer:
    """
    The PRReviewer class is responsible for reviewing a pull request and generating feedback using an AI model.
    """

    def __init__(self, pr_url, is_answer: bool = False, is_auto: bool = False, args: list = None,
                 ai_handler: partial[OpenAIHandler,] = OpenAIHandler, pat: str = None):
        # target 규약 (agent.py command2class): 생성자 첫 인자는 "도구가 해석할 식별자".
        #   - str: MR URL (기존 경로)
        #   - (project_id, mr_iid) 튜플: worker의 ID 경로 (docs/review/README.md 4.6)
        # pat는 worker(서버) 경로에서 작업별 PAT를 받아 provider로 넘긴다.
        # None이면(CLI) provider가 전역 설정에서 폴백으로 읽는다.
        if isinstance(pr_url, tuple):
            project_id, mr_iid = pr_url
            self.git_provider = get_git_provider_with_context(project_id=project_id, mr_iid=mr_iid, pat=pat)
            pr_url = self.git_provider.pr_url  # MR 로드 후 web_url (로그·프롬프트용)
        else:
            self.git_provider = get_git_provider_with_context(pr_url, pat=pat)
        self.args = args
        self.incremental = self.parse_incremental(args)  # -i command
        if self.incremental and self.incremental.is_incremental:
            self.git_provider.get_incremental_commits(self.incremental)

        self.main_language = get_main_pr_language(
            self.git_provider.get_languages(), self.git_provider.get_files()
        )
        self.pr_url = pr_url
        self.is_answer = is_answer
        self.is_auto = is_auto

        if self.is_answer and not self.git_provider.is_supported("get_issue_comments"):
            raise Exception(f"Answer mode is not supported for {get_settings().config.git_provider} for now")
        self.ai_handler = ai_handler()
        self.ai_handler.main_pr_language = self.main_language
        self.patches_diff = None
        self.prediction = None
        self.review_data = {}  # SSAGY: 구조화된 리뷰 결과 (_prepare_pr_review에서 채워짐)
        question_str, answer_str = self._get_user_answers()
        self.pr_description, self.pr_description_files = (
            self.git_provider.get_pr_description(split_changes_walkthrough=True))
        if (self.pr_description_files and get_settings().get("config.is_auto_command", False) and
                get_settings().get("config.enable_ai_metadata", False)):
            add_ai_metadata_to_diff_files(self.git_provider, self.pr_description_files)
            get_logger().debug(f"AI metadata added to the this command")
        else:
            get_settings().set("config.enable_ai_metadata", False)
            get_logger().debug(f"AI metadata is disabled for this command")

        self.vars = {
            "title": self.git_provider.pr.title,
            "branch": self.git_provider.get_pr_branch(),
            "description": self.pr_description,
            "language": self.main_language,
            "diff": "",  # empty diff for initial calculation
            "num_pr_files": self.git_provider.get_num_of_files(),
            "num_max_findings": get_settings().pr_reviewer.num_max_findings,
            "require_score": get_settings().pr_reviewer.require_score_review,
            "require_tests": get_settings().pr_reviewer.require_tests_review,
            "require_estimate_effort_to_review": get_settings().pr_reviewer.require_estimate_effort_to_review,
            "require_estimate_contribution_time_cost": get_settings().pr_reviewer.require_estimate_contribution_time_cost,
            'require_can_be_split_review': get_settings().pr_reviewer.require_can_be_split_review,
            'require_security_review': get_settings().pr_reviewer.require_security_review,
            'require_todo_scan': get_settings().pr_reviewer.get("require_todo_scan", False),
            'require_understanding_review': get_settings().pr_reviewer.get(
                "require_understanding_review", False),
            'question_str': question_str,
            'answer_str': answer_str,
            "extra_instructions": get_settings().pr_reviewer.extra_instructions,
            "skills_context": "",
            "repo_context": build_repo_context(self.git_provider),
            "commit_messages_str": self.git_provider.get_commit_messages(),
            "custom_labels": "",
            "enable_custom_labels": get_settings().config.enable_custom_labels,
            "is_ai_metadata":  get_settings().get("config.enable_ai_metadata", False),
            "related_tickets": get_settings().get('related_tickets', []),
            'duplicate_prompt_examples': get_settings().config.get('duplicate_prompt_examples', False),
            "date": datetime.datetime.now().strftime('%Y-%m-%d'),
        }

        self.token_handler = TokenHandler(
            self.git_provider.pr,
            self.vars,
            get_settings().pr_review_prompt.system,
            get_settings().pr_review_prompt.user
        )

    def parse_incremental(self, args: List[str]):
        is_incremental = False
        if args and len(args) >= 1:
            arg = args[0]
            if arg == "-i":
                is_incremental = True
        incremental = IncrementalPR(is_incremental)
        return incremental

    async def run(self) -> dict:
        """리뷰를 실행하고 "게시 대신 결과를 반환"한다.

        SSAGY 변경: 업스트림 run()은 self.git_provider.publish_comment(...)로
        리뷰를 GitLab에 직접 게시했다. 여기서는 게시를 완전히 뺐다 —
        코멘트 게시는 Spring이 담당한다. 대신 렌더링된 마크다운과 구조화된
        리뷰 데이터를 담은 딕셔너리를 반환해 FastAPI가 Spring에 전달한다.

        반환 딕셔너리 구조 (worker 계약, docs/review/README.md §6):
          - {"status": "reviewed", "markdown": ..., "data": ...}
          - {"status": "skipped",  "skip_reason": "no_files" 등, "markdown": ""}
          - {"status": "failed",   "error_code": "CONTEXT_TOO_LONG" 등, "retryable": bool, "markdown": ""}
        """
        try:
            # 파일이 없는 MR은 리뷰할 게 없으므로 스킵.
            if not self.git_provider.get_files():
                get_logger().info(f"PR has no files: {self.pr_url}, skipping review")
                return {"status": "skipped", "skip_reason": "no_files", "markdown": ""}

            # 증분 리뷰(-i) 모드일 때 실행 조건 게이트 통과 확인.
            if self.incremental.is_incremental:
                can_run = self._can_run_incremental_review()
                # 게이트가 증분을 막은 경우(예: commits_range가 None) 스킵.
                if not can_run and self.incremental.is_incremental:
                    return {"status": "skipped", "skip_reason": "incremental_gate", "markdown": ""}

            get_logger().info(f'Reviewing PR: {self.pr_url} ...')
            relevant_configs = {'pr_reviewer': dict(get_settings().pr_reviewer),
                                'config': dict(get_settings().config)}
            get_logger().debug("Relevant configs", artifacts=relevant_configs)

            # 핵심: diff를 가져오고 LLM으로 예측(리뷰) 생성.
            # retry_with_fallback_models는 주 모델 실패 시 fallback_models로 재시도한다.
            # _prepare_prediction 내부에서 get_pr_diff(diff fetch) + _get_prediction(LLM 호출) 수행.
            await retry_with_fallback_models(self._prepare_prediction, model_type=ModelType.REGULAR)
            if not self.prediction:
                # LLM 응답이 비었으면 스킵.
                return {"status": "skipped", "skip_reason": "empty_prediction", "markdown": ""}

            # LLM이 반환한 YAML 문자열을 마크다운으로 변환.
            # self.review_data에 구조화 데이터도 함께 저장된다.
            pr_review = self._prepare_pr_review()
            get_logger().debug(f"PR output", artifact=pr_review)

            # 파싱 실패(_prepare_pr_review가 "")를 status=reviewed로 내보내면 Spring은
            # 성공으로 받고 사용자는 빈 코멘트를 겪는다. 실패로 정규화해 원인을 전달한다.
            # LLM 출력 흔들림이 원인이므로 재호출하면 성공할 여지가 있어 retryable=True.
            if not pr_review:
                get_logger().error(f"Review markdown is empty after parsing: {self.pr_url}")
                return {"status": "failed", "error_code": "PARSE_FAILED",
                        "retryable": True, "markdown": ""}

            # SSAGY: 게시하지 않는다. 결과를 돌려주면 Spring이 코멘트를 단다.
            return {
                "status": "reviewed",
                "markdown": pr_review,
                "data": self.review_data,
            }
        except Exception as e:
            # 예외 원문은 로그에만 남기고, 밖으로는 정규화된 코드만 내보낸다 (README §6).
            error_code, retryable = classify_review_exception(e)
            get_logger().error(f"Failed to review PR: {e} (error_code={error_code})")
            if get_settings().config.get("propagate_tool_errors", False):
                raise
            return {"status": "failed", "error_code": error_code, "retryable": retryable, "markdown": ""}

    def _should_publish_review_no_suggestions(self, pr_review: str) -> bool:
        return get_settings().pr_reviewer.get('publish_output_no_suggestions', True) or "No major issues detected" not in pr_review

    async def _prepare_prediction(self, model: str) -> None:
        self.patches_diff = get_pr_diff(self.git_provider,
                                        self.token_handler,
                                        model,
                                        add_line_numbers_to_hunks=True,
                                        disable_extra_lines=False,)

        if self.patches_diff:
            get_logger().debug(f"PR diff", diff=self.patches_diff)
            self.prediction = await self._get_prediction(model)
        else:
            get_logger().warning(f"Empty diff for PR: {self.pr_url}")
            self.prediction = None

    async def _get_prediction(self, model: str) -> str:
        """
        Generate an AI prediction for the pull request review.

        Args:
            model: A string representing the AI model to be used for the prediction.

        Returns:
            A string representing the AI prediction for the pull request review.
        """
        variables = copy.deepcopy(self.vars)
        variables["diff"] = self.patches_diff  # update diff

        environment = Environment(undefined=StrictUndefined)
        system_prompt = environment.from_string(get_settings().pr_review_prompt.system).render(variables)
        user_prompt = environment.from_string(get_settings().pr_review_prompt.user).render(variables)

        response, finish_reason = await self.ai_handler.chat_completion(
            model=model,
            temperature=get_settings().config.temperature,
            system=system_prompt,
            user=user_prompt
        )

        return response

    def _prepare_pr_review(self) -> str:
        """
        Prepare the PR review by processing the AI prediction and generating a markdown-formatted text that summarizes
        the feedback.
        """
        first_key = 'review'
        # last_key는 try_fix_yaml이 YAML 블록의 끝을 찾는 앵커다. 이해 리뷰 필드 중
        # change_summary는 security_concerns "뒤"에 생성되므로 그때는 앵커를 옮겨야
        # 한다 — 안 옮기면 폴백이 요약을 잘라 버린다. verification_gap과
        # impact_and_risk는 key_issues_to_review 앞이라 앵커에 영향이 없다.
        if get_settings().pr_reviewer.get("require_understanding_review", False):
            last_key = 'change_summary'
        else:
            last_key = 'security_concerns'
        # keys_fix_yaml: 1단 폴백이 'key: 값' → 'key: |\n  값'으로 고쳐 주는 대상.
        # 긴 한국어 서술이 들어가는 새 필드를 등록하지 않으면 폴백이 그 줄을 못 고친다.
        data = load_yaml(self.prediction.strip(),
                         keys_fix_yaml=["ticket_compliance_check", "estimated_effort_to_review_[1-5]:", "security_concerns:", "key_issues_to_review:",
                                        "change_summary:", "verification_gap:", "impact_and_risk:",
                                        "relevant_file:", "relevant_line:", "suggestion:"],
                         first_key=first_key, last_key=last_key)
        # data는 load_yaml이 폴백까지 실패하면 None이다 (utils.py:636). None에 `in`을
        # 쓰면 TypeError가 나서 run()의 except로 빠지고 error_code가 UNKNOWN이 된다 —
        # 원인이 파싱 실패임을 잃어버리므로 None을 먼저 걸러낸다.
        if not data or 'review' not in data:
            get_logger().error("Failed to parse review data", artifact={"data": data})
            return ""

        # 표시 순서를 생성 순서와 분리한다. convert_to_markdown_v2가 딕셔너리를 순회하며
        # 렌더링하므로 여기서의 키 순서가 곧 사람이 읽는 순서다.
        # 생성은 "결함 먼저" (요약이 결함 보고를 누그러뜨리는 것을 막는다),
        # 표시는 "요약 먼저" (변경을 이해한 뒤 결함을 본다).
        data['review'] = reorder_review_for_display(data['review'])

        incremental_review_markdown_text = None
        # 증분 리뷰 모드면 "어느 커밋부터 리뷰했는지"를 표시할 문구 생성.
        if self.incremental.is_incremental:
            last_commit_url = f"{self.git_provider.get_pr_url()}/commits/" \
                              f"{self.git_provider.incremental.first_new_commit_sha}"
            incremental_review_markdown_text = f"Starting from commit {last_commit_url}"

        markdown_text = convert_to_markdown_v2(data, self.git_provider.is_supported("gfm_markdown"),
                                            incremental_review_markdown_text,
                                               git_provider=self.git_provider,
                                               files=self.git_provider.get_diff_files())

        # SSAGY: 도움말 푸터(HelpMessage)와 라벨 게시(set_review_labels,
        # GitLab에 라벨을 쓰는 동작)는 제거했다 — 모든 GitLab 쓰기는 Spring이
        # 담당하고, 사용법 안내는 이 서비스가 노출하지 않는 명령을 참조한다.

        # 구조화된 리뷰 데이터를 저장해 run()이 호출자에게 반환할 수 있게 한다.
        # (key_issues_to_review, security_concerns 등이 여기 들어있다)
        self.review_data = data.get('review', {})

        if markdown_text == None or len(markdown_text) == 0:
            markdown_text = ""

        return markdown_text

    def _get_user_answers(self) -> Tuple[str, str]:
        """
        Retrieves the question and answer strings from the discussion messages related to a pull request.

        Returns:
            A tuple containing the question and answer strings.
        """
        question_str = ""
        answer_str = ""

        if self.is_answer:
            discussion_messages = self.git_provider.get_issue_comments()

            for message in discussion_messages.reversed:
                if "Questions to better understand the PR:" in message.body:
                    question_str = message.body
                elif '/answer' in message.body:
                    answer_str = message.body

                if answer_str and question_str:
                    break

        return question_str, answer_str

    def _get_previous_review_comment(self):
        """
        Get the previous review comment if it exists.
        """
        try:
            if hasattr(self.git_provider, "get_previous_review"):
                return self.git_provider.get_previous_review(
                    full=not self.incremental.is_incremental,
                    incremental=self.incremental.is_incremental,
                )
        except Exception as e:
            get_logger().exception(f"Failed to get previous review comment, error: {e}")

    def _remove_previous_review_comment(self, comment):
        """
        Remove the previous review comment if it exists.
        """
        try:
            if comment:
                self.git_provider.remove_comment(comment)
        except Exception as e:
            get_logger().exception(f"Failed to remove previous review comment, error: {e}")

    def _can_run_incremental_review(self) -> bool:
        """
        Checks if we can run incremental review according the various configurations and previous review.
        """
        # checking if running is auto mode but there are no new commits
        if self.is_auto and not self.incremental.first_new_commit_sha:
            get_logger().info(f"Incremental review is enabled for {self.pr_url} but there are no new commits")
            return False

        if not hasattr(self.git_provider, "get_incremental_commits"):
            get_logger().info(f"Incremental review is not supported for {get_settings().config.git_provider}")
            return False
        if self.incremental.commits_range is None:
            get_logger().info(
                f"Incremental review not initialized for {get_settings().config.git_provider}; "
                f"falling back to full review."
            )
            self.incremental.is_incremental = False
            return False
        # checking if there are enough commits to start the review
        num_new_commits = len(self.incremental.commits_range)
        num_commits_threshold = get_settings().pr_reviewer.minimal_commits_for_incremental_review
        not_enough_commits = num_new_commits < num_commits_threshold
        # checking if the commits are not too recent to start the review
        recent_commits_threshold = datetime.datetime.now() - datetime.timedelta(
            minutes=get_settings().pr_reviewer.minimal_minutes_for_incremental_review
        )
        last_seen_commit_date = (
            self.incremental.last_seen_commit.commit.author.date if self.incremental.last_seen_commit else None
        )
        all_commits_too_recent = (
            last_seen_commit_date > recent_commits_threshold if self.incremental.last_seen_commit else False
        )
        # check all the thresholds or just one to start the review
        condition = any if get_settings().pr_reviewer.require_all_thresholds_for_incremental_review else all
        if condition((not_enough_commits, all_commits_too_recent)):
            get_logger().info(
                f"Incremental review is enabled for {self.pr_url} but didn't pass the threshold check to run:"
                f"\n* Number of new commits = {num_new_commits} (threshold is {num_commits_threshold})"
                f"\n* Last seen commit date = {last_seen_commit_date} (threshold is {recent_commits_threshold})"
            )
            return False
        return True

    def set_review_labels(self, data):
        if not get_settings().config.publish_output:
            return

        if not get_settings().pr_reviewer.require_estimate_effort_to_review:
            get_settings().pr_reviewer.enable_review_labels_effort = False # we did not generate this output
        if not get_settings().pr_reviewer.require_security_review:
            get_settings().pr_reviewer.enable_review_labels_security = False # we did not generate this output

        if (get_settings().pr_reviewer.enable_review_labels_security or
                get_settings().pr_reviewer.enable_review_labels_effort):
            try:
                review_labels = []
                if get_settings().pr_reviewer.enable_review_labels_effort:
                    estimated_effort = data['review']['estimated_effort_to_review_[1-5]']
                    estimated_effort_number = 0
                    if isinstance(estimated_effort, str):
                        try:
                            estimated_effort_number = int(estimated_effort.split(',')[0])
                        except ValueError:
                            get_logger().warning(f"Invalid estimated_effort value: {estimated_effort}")
                    elif isinstance(estimated_effort, int):
                        estimated_effort_number = estimated_effort
                    else:
                        get_logger().warning(f"Unexpected type for estimated_effort: {type(estimated_effort)}")
                    if 1 <= estimated_effort_number <= 5:  # 1, because ...
                        review_labels.append(f'Review effort {estimated_effort_number}/5')
                if get_settings().pr_reviewer.enable_review_labels_security and get_settings().pr_reviewer.require_security_review:
                    security_concerns = data['review']['security_concerns']  # yes, because ...
                    security_concerns_bool = 'yes' in security_concerns.lower() or 'true' in security_concerns.lower()
                    if security_concerns_bool:
                        review_labels.append('Possible security concern')

                current_labels = self.git_provider.get_pr_labels(update=True)
                if not current_labels:
                    current_labels = []
                get_logger().debug(f"Current labels:\n{current_labels}")
                if current_labels:
                    current_labels_filtered = [label for label in current_labels if
                                               not label.lower().startswith('review effort') and not label.lower().startswith(
                                                   'possible security concern')]
                else:
                    current_labels_filtered = []
                new_labels = review_labels + current_labels_filtered
                if (current_labels or review_labels) and sorted(new_labels) != sorted(current_labels):
                    get_logger().info(f"Setting review labels:\n{review_labels + current_labels_filtered}")
                    self.git_provider.publish_labels(new_labels)
                else:
                    get_logger().info(f"Review labels are already set:\n{review_labels + current_labels_filtered}")
            except Exception as e:
                get_logger().error(f"Failed to set review labels, error: {e}")

    def auto_approve_logic(self):
        """
        Auto-approve a pull request if it meets the conditions for auto-approval.
        """
        if get_settings().config.enable_auto_approval:
            is_auto_approved = self.git_provider.auto_approve()
            if is_auto_approved:
                get_logger().info("Auto-approved PR")
                self.git_provider.publish_comment("Auto-approved PR")
        else:
            get_logger().info("Auto-approval option is disabled")
            self.git_provider.publish_comment("Auto-approval option for PR-Agent is disabled. "
                                              "You can enable it via a [configuration file](https://github.com/Codium-ai/pr-agent/blob/main/docs/REVIEW.md#auto-approval-1)")
