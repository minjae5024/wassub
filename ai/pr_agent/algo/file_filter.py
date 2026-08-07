"""무시 대상 파일 필터링 모듈 (SSAGY 핵심 기능).

설정 파일(ignore.toml, generated_code_ignore.toml)에 지정된 무시 패턴
(예: .lock 파일, 자동 생성 코드, 바이너리, 빌드 출력물 등)을 기반으로
MR 리뷰 대상 파일 목록에서 무시 대상을 걸러냅니다.
"""
import fnmatch
import re

from pr_agent.config_loader import get_settings
from pr_agent.log import get_logger


def filter_ignored(files, platform='github'):
    """무시 패턴에 해당하는 파일들을 리뷰 대상 목록에서 제거한다.

    Args:
        files: MR의 변경 파일 목록 (GitLab의 경우 dict 리스트).
        platform: Git 플랫폼 이름 ('gitlab', 'github' 등).

    Returns:
        무시 대상이 제거된 필터링된 파일 목록.
    """
    try:
        # 1. ignore.toml에서 정규식(regex) 및 글롭(glob) 패턴 로드
        patterns = get_settings().ignore.regex
        if isinstance(patterns, str):
            patterns = [patterns]
        glob_setting = get_settings().ignore.glob
        if isinstance(glob_setting, str):  # 예: --ignore.glob=[.*utils.py]
            glob_setting = glob_setting.strip('[]').split(",")
        patterns += translate_globs_to_regexes(glob_setting)

        # 2. ignore_language_framework 설정에 따른 자동 생성 코드 무시 패턴 추가
        code_generators = get_settings().config.get('ignore_language_framework', [])
        if isinstance(code_generators, str):
            get_logger().warning("'ignore_language_framework' should be a list. Skipping language framework filtering.")
            code_generators = []
        for cg in code_generators:
            glob_patterns = get_settings().generated_code.get(cg, [])
            if isinstance(glob_patterns, str):
                glob_patterns = [glob_patterns]
            patterns += translate_globs_to_regexes(glob_patterns)

        # 3. 유효한 패턴들을 정규식 객체로 컴파일
        compiled_patterns = []
        for r in patterns:
            try:
                compiled_patterns.append(re.compile(r))
            except re.error:
                pass

        # 4. 각 플랫폼별 파일 경로 필드와 무시 정규식 패턴을 비교하여 매칭되지 않은 파일만 유지
        if files and isinstance(files, list):
            for r in compiled_patterns:
                if platform == 'github':
                    files = [f for f in files if (f.filename and not r.match(f.filename))]
                elif platform == 'bitbucket':
                    files_o = []
                    for f in files:
                        if hasattr(f, 'new'):
                            if f.new and f.new.path and not r.match(f.new.path):
                                files_o.append(f)
                                continue
                        if hasattr(f, 'old'):
                            if f.old and f.old.path and not r.match(f.old.path):
                                files_o.append(f)
                                continue
                    files = files_o
                elif platform == 'bitbucket_server':
                    files = [f for f in files if f.get('path', {}).get('toString') and not r.match(f['path']['toString'])]
                elif platform == 'gitlab':
                    # SSAGY 주요 경로: GitLab MR diff의 new_path 및 old_path 검사
                    files_o = []
                    for f in files:
                        if 'new_path' in f and f['new_path'] and not r.match(f['new_path']):
                            files_o.append(f)
                            continue
                        if 'old_path' in f and f['old_path'] and not r.match(f['old_path']):
                            files_o.append(f)
                            continue
                    files = files_o
                elif platform == 'azure':
                    files = [f for f in files if not r.match(f)]
                elif platform == 'gitea':
                    files = [f for f in files if not r.match(f.get("filename", ""))]

    except Exception as e:
        print(f"Could not filter file list: {e}")

    return files


def translate_globs_to_regexes(globs: list):
    """Glob 와일드카드 패턴(예: *.lock, **/vendor/*)을 파이썬 정규식 패턴으로 변환한다."""
    regexes = []
    for pattern in globs:
        regexes.append(fnmatch.translate(pattern))
        if pattern.startswith("**/"):  # 루트 디렉토리 파일도 커버
            regexes.append(fnmatch.translate(pattern[3:]))
    return regexes

