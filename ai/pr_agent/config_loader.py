from os.path import abspath, dirname, join
from pathlib import Path
from typing import Optional

from dynaconf import Dynaconf

PR_AGENT_TOML_KEY = 'pr-agent'

current_dir = dirname(abspath(__file__))

dynconf_kwargs = {'core_loaders': [], # DISABLE default loaders, otherwise will load toml files more than once.
                           'loaders': ['pr_agent.custom_merge_loader', 'dynaconf.loaders.env_loader'], # Use a custom loader to merge sections, but overwrite their overlapping values. Also support ENV variables to take precedence.
                           'root_path': join(current_dir, "settings"), #Used for Dynaconf.find_file() - So that root path points to settings folder, since we disabled all core loaders.
                           'merge_enabled': True  # In case more than one file is sent, merge them. Must be set to True, otherwise, a .toml file with section [XYZ] overwrites the entire section of a previous .toml file's [XYZ] and we want it to only overwrite the overlapping fields under such section
                           }
global_settings = Dynaconf(
    envvar_prefix=False,
    load_dotenv=False,  # Security: Don't load .env files
    settings_files=[join(current_dir, f) for f in [
        # SSAGY: 이 서비스가 실제로 포함한 파일만 로드한다.
        # 업스트림 리스트(pr_questions/description/code_suggestions/help/secrets
        # 프롬프트)는 발췌하지 않은 파일을 참조하지 않도록 review 범위만 남겼다.
        "settings/configuration.toml",
        "settings/ignore.toml",
        "settings/generated_code_ignore.toml",
        "settings/language_extensions.toml",
        "settings/pr_reviewer_prompts.toml",
        # SSAGY 오버라이드는 마지막에 로드해 겹치는 키에서 이기게 한다.
        # (Dynaconf는 merge_enabled=True라 나중 파일이 겹치는 키만 덮어쓴다)
        "settings/ssafy_settings.toml",
    ]],
    **dynconf_kwargs
)


def get_settings():
    """전역 Dynaconf 설정을 반환한다.

    SSAGY에선 PAT가 컨텍스트가 아닌 함수 인자로 도구에 직접 전달되므로,
    설정 접근은 전부 전역 설정만 본다. 작업마다 달라지는 값(PAT)은
    GitLabProvider.__init__의 pat 인자로 흐른다.
    """
    return global_settings


# SSAGY: 로컬 디렉토리 pyproject.toml 탐색 및 AWS Secrets Manager 탐색 로직 주석 처리.
# 이유: CLI 실행용 및 AWS 전용 기능으로, FastAPI 서버 기반 SSAFY 리뷰 서비스에는 불필요함.

# def _find_repository_root() -> Optional[Path]:
#     cwd = Path.cwd().resolve()
#     no_way_up = False
#     while not no_way_up:
#         no_way_up = cwd == cwd.parent
#         if (cwd / ".git").is_dir():
#             return cwd
#         cwd = cwd.parent
#     return None

# def _find_pyproject() -> Optional[Path]:
#     repo_root = _find_repository_root()
#     if repo_root:
#         pyproject = repo_root / "pyproject.toml"
#         return pyproject if pyproject.is_file() else None
#     return None

# pyproject_path = _find_pyproject()
# if pyproject_path is not None:
#     get_settings().load_file(pyproject_path, env=f'tool.{PR_AGENT_TOML_KEY}')

# def apply_secrets_manager_config():
#     ...

