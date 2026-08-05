"""언어별 파일 검증 및 우선순위 정렬 모듈 (SSAGY 핵심 기능).

락파일(package-lock.json, uv.lock 등), 미니파이 파일(.min.js 등),
바이너리/이미지 파일 등 리뷰에 불필요한 파일들을 걸러내고,
프로젝트의 주 언어 소스코드를 상단에 우선 정렬하여 LLM 컨텍스트 전달을 최적화합니다.
"""
from typing import Dict

from pr_agent.config_loader import get_settings


def filter_bad_extensions(files):
    """파일 목록 중 유효하지 않은 확장자/락파일/미니파이 파일을 제외한다."""
    bad_extensions = get_settings().bad_extensions.default
    if get_settings().config.use_extra_bad_extensions:
        bad_extensions += get_settings().bad_extensions.extra
    return [f for f in files if f.filename is not None and is_valid_file(f.filename, bad_extensions)]


def is_valid_file(filename: str, bad_extensions=None) -> bool:
    """단일 파일명이 리뷰 가능한 유효 소스코드 파일인지 검증한다.

    - 락파일 (package-lock.json, uv.lock 등) 차단
    - 소스맵 및 미니파이 파일 (.min.js, .min.css, .js.map 등) 차단
    - 차단 확장자 (바이너리, 이미지, 압축파일 등) 차단
    """
    if not filename:
        return False
    if not bad_extensions:
        bad_extensions = get_settings().bad_extensions.default
        if get_settings().config.use_extra_bad_extensions:
            bad_extensions += get_settings().bad_extensions.extra

    # 정확히 일치하는 자동 생성 락파일 목록
    auto_generated_files_exact = {
        'package-lock.json', 'yarn.lock', 'pnpm-lock.yaml', 'composer.lock', 'Gemfile.lock',
        'poetry.lock', 'go.sum', '.terraform.lock.hcl', 'uv.lock',
        'Cargo.lock', 'Pipfile.lock', 'mix.lock', 'pubspec.lock', 'bun.lockb',
    }
    # 차단할 접미사 (미니파이 및 소스맵 파일)
    auto_generated_suffixes = ('.min.js', '.min.css', '.js.map', '.ts.map', '.css.map')
    if filename.replace('\\', '/').split('/')[-1] in auto_generated_files_exact:
        return False
    if filename.endswith(auto_generated_suffixes):
        return False

    return filename.split('.')[-1] not in bad_extensions


def sort_files_by_main_languages(languages: Dict, files: list):
    """프로젝트의 주 언어 비율 순서대로 파일들을 정렬한다.

    주 언어(예: Java, Python) 소스코드가 diff 상단에 먼저 배치되어,
    LLM 토큰 제한에 걸리더라도 핵심 코드가 우선적으로 리뷰되도록 보장한다.
    """
    # 언어별 바이트/라인 수 기준 내림차순 정렬
    languages_sorted_list = [k for k, v in sorted(languages.items(), key=lambda item: item[1], reverse=True)]

    main_extensions = []
    language_extension_map_org = get_settings().language_extension_map_org
    language_extension_map = {k.lower(): v for k, v in language_extension_map_org.items()}
    for language in languages_sorted_list:
        if language.lower() in language_extension_map:
            main_extensions.append(language_extension_map[language.lower()])
        else:
            main_extensions.append([])

    # 무시 대상/부적절 확장자 파일 1차 필터링
    files_filtered = filter_bad_extensions(files)

    files_sorted = []
    rest_files = {}

    # 감지된 언어가 없으면 모든 파일을 "Other" 카테고리로 처리
    if not languages:
        files_sorted = [({"language": "Other", "files": list(files_filtered)})]
        return files_sorted

    main_extensions_flat = []
    for ext in main_extensions:
        main_extensions_flat.extend(ext)

    # 주 언어 순서대로 파일들을 그룹핑하여 배치
    for extensions, lang in zip(main_extensions, languages_sorted_list):  # noqa: B905
        tmp = []
        for file in files_filtered:
            extension_str = f".{file.filename.split('.')[-1]}"
            if extension_str in extensions:
                tmp.append(file)
            else:
                if (file.filename not in rest_files) and (extension_str not in main_extensions_flat):
                    rest_files[file.filename] = file
        if len(tmp) > 0:
            files_sorted.append({"language": lang, "files": tmp})
    files_sorted.append({"language": "Other", "files": list(rest_files.values())})
    return files_sorted

