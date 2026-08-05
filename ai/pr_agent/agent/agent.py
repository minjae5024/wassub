"""명령어 라우터 (AiAgent).

들어온 명령어 문자열("/review" 등)을 받아 알맞은 도구 클래스로 전달하는 중앙
오케스트레이션 계층. 모든 진입 경로(worker 등)가
AiAgent.handle_request(target, command_string) 하나로 수렴한다.

이 모듈은 Git에 종속되지 않는다. `target`은 도구가 해석할 대상 식별자일 뿐이며,
리뷰면 MR URL, 다른 작업 타입이면 그에 맞는 식별자가 된다.

command2class의 값 클래스 규약:
  - 생성자 (target, args=[], pat=None)
    pat는 worker(서버) 경로에서 작업별 자격증명을 도구로 전달하기 위해 쓴다.
    CLI 경로 등 pat를 주지 않으면 도구가 전역 설정에서 폴백으로 읽는다.
  - async run() -> dict
"""
from pr_agent.log import get_logger
from pr_agent.tools.pr_reviewer import PRReviewer

# 명령어 문자열 → 도구 클래스 매핑. 새 작업 타입은 여기에 추가한다.
command2class = {
    "review": PRReviewer,
    "review_pr": PRReviewer,
}

commands = list(command2class.keys())


class AiAgent:
    """명령어를 받아 알맞은 도구를 실행하는 에이전트."""

    async def handle_request(self, target, request, *, pat: str = None) -> dict:
        """명령 문자열을 파싱하고 알맞은 도구를 실행한 뒤 결과를 그대로 반환한다.

        예외를 삼키지 않는다. 호출자(worker)가 실패 원인에 따라 재시도와
        영구 실패를 구분해야 하기 때문이다.

        pat는 worker(서버) 경로에서 작업별 자격증명(PAT)을 도구로 전달한다.
        CLI 등 pat를 주지 않으면 None이며, 도구는 전역 설정에서 폴백으로 읽는다.
        """
        # SSAGY: 리포지토리별 설정(.pr_agent.toml) 로드를 사용하지 않음.
        # SSAFY 중앙 일관 규칙만 적용하며, 저장소별 .pr_agent.toml 조회를 위한
        # 불필요한 GitLab API 호출을 방지하기 위해 apply_repo_settings 및
        # git_providers/utils.py 전체를 제거함.

        # [1] 명령 추출
        if isinstance(request, str):
            action = request.strip().lstrip("/").lower()
        else:
            action = str(request[0]).strip().lstrip("/").lower() if request else "review"

        # [2] 명령어 라우팅.
        if action not in command2class:
            raise ValueError(f"Unknown command: {action}")

        with get_logger().contextualize(command=action, target=target):
            get_logger().info("AI request handler started", analytics=True)
            # ai_handler를 넘기지 않는다. 도구 클래스의 기본값(OpenAIHandler)을 쓴다.
            # pat를 넘겨 작업별 자격증명이 provider 생성까지 도달하게 한다.
            return await command2class[action](target, args=[], pat=pat).run()
