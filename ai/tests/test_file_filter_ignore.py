"""ignore.toml 글롭 패턴이 의도한 파일만 걸러내는지 검증.

file_filter.py는 fnmatch.translate로 만든 정규식을 re.match(앞 앵커)로
"레포 상대 경로"와 비교한다. 그래서 하위 디렉토리를 잡으려면 '**/' 접두사가
필요하다 — 'dist/**'는 frontend/dist/x를 못 잡는다. 이 규칙이 깨지면
잠금 파일·빌드 산출물이 diff 토큰 예산을 먹으므로 테스트로 고정한다.
"""
import pytest

from pr_agent.algo.file_filter import filter_ignored

MUST_DROP = [
    "ai/uv.lock",
    "frontend/pnpm-lock.yaml",
    "frontend/package-lock.json",
    "backend/gradlew",
    "backend/gradlew.bat",
    "frontend/dist/index.js",
    "backend/build/libs/app.jar",
    "frontend/node_modules/react/index.js",
    "ai/pr_agent/__pycache__/utils.cpython-312.pyc",
    "frontend/src/__snapshots__/App.test.tsx.snap",
    "static/js/app.min.js",
    "vendor/lib.py",
]

MUST_KEEP = [
    "ai/pr_agent/tools/pr_reviewer.py",
    "frontend/src/App.tsx",
    "backend/src/main/java/Foo.java",
    "ai/pr_agent/settings/ignore.toml",
    # build.gradle은 build/ 디렉토리가 아니다 — 'build/**'식 패턴의 흔한 오검출.
    "backend/build.gradle",
    # 'dist'가 파일명 일부일 뿐인 경우도 살아남아야 한다.
    "frontend/src/lib/distance.ts",
    "docs/review/README.md",
]


def _filter(paths):
    files = [{"new_path": p, "old_path": p} for p in paths]
    return {f["new_path"] for f in filter_ignored(files, platform="gitlab")}


@pytest.mark.parametrize("path", MUST_DROP)
def test_noise_is_ignored(path):
    assert path not in _filter(MUST_DROP + MUST_KEEP)


@pytest.mark.parametrize("path", MUST_KEEP)
def test_source_files_survive(path):
    assert path in _filter(MUST_DROP + MUST_KEEP)
