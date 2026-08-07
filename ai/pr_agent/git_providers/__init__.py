# GitLab 전용 provider 라우팅 (SSAGY).
#
# 업스트림 pr_agent는 이 파일에서 모든 provider(GitHub/Bitbucket/Azure/...)를
# import 한다. 그러면 그 provider들의 SDK가 requirements에 전부 들어와야 한다.
# SSAGY는 GitLab MR만 리뷰하므로, 단일 provider(GitLab)만 두고 나머지는 뺐다.
from pr_agent.config_loader import get_settings
from pr_agent.git_providers.git_provider import GitProvider
from pr_agent.git_providers.gitlab_provider import GitLabProvider

# 지원하는 provider 목록. SSAGY는 gitlab 하나만.
_GIT_PROVIDERS = {
    "gitlab": GitLabProvider,
}


def get_git_provider():
    """설정(config.git_provider)에서 지정한 provider 클래스를 반환한다.

    클래스만 반환하고 인스턴스는 만들지 않는다 (일부 도구가 URL 없이 쓸 때 사용).
    """
    try:
        provider_id = get_settings().config.git_provider
    except AttributeError as e:
        raise ValueError("git_provider is a required attribute in the configuration file") from e
    if provider_id not in _GIT_PROVIDERS:
        raise ValueError(f"Unknown git provider: {provider_id}. SSAGY only supports 'gitlab'.")
    return _GIT_PROVIDERS[provider_id]


def get_git_provider_with_context(pr_url=None, *, project_id=None, mr_iid=None,
                                  pat: str = None) -> GitProvider:
    """주어진 MR(URL 또는 project_id+mr_iid)에 맞는 GitProvider 인스턴스를 반환한다.

    동작:
      - 설정(config.git_provider)에 따라 provider 클래스를 고른다.
      - pat를 생성자로 넘긴다. pat가 있으면(워커 경로) 그것을 쓰고, None이면(CLI)
        provider가 전역 설정에서 폴백으로 읽는다.
      - GitLabProvider 생성자가 PAT로 GitLab API를 호출해 MR을 로드한다.

    캐시 메모: 업스트림은 context["git_provider"]에 캐시해 같은 요청 안에서 재사용했다.
    SSAGY 경로에선 PRReviewer 인스턴스가 provider를 딱 1번만 만들고 self.git_provider로
    재사용하므로(다시 생성하는 경로가 없음) 캐시가 필요 없다 — 제거했다.
    """
    try:
        provider_id = get_settings().config.git_provider
        if provider_id not in _GIT_PROVIDERS:
            raise ValueError(
                f"Unknown git provider: {provider_id}. SSAGY only supports 'gitlab'."
            )
        return _GIT_PROVIDERS[provider_id](pr_url, project_id=project_id, mr_iid=mr_iid, pat=pat)
    except Exception as e:
        cache_key = pr_url if pr_url else f"{project_id}!{mr_iid}"
        raise ValueError(f"Failed to get git provider for {cache_key}") from e
