"""공개 저장소에 개인 노트, Notion 링크, 토큰이 섞였는지 검사한다.

인자 없이 실행하면 추적 중인 파일을, --staged를 붙이면 커밋하려는 내용을 본다.
"""
from __future__ import annotations

import re
import subprocess
import sys

PATHS = [
    (re.compile(r"(^|/)(Notes|Local|Sync)/"), "Vault 폴더의 파일"),
    (re.compile(r"(^|/)n-[^/]+\.md$"), "정식 노트 파일"),
    (re.compile(r"(^|/)\.env($|\.)|\.(db|sqlite3?|pem|key)$"), "비밀 설정이나 로컬 DB"),
]
CONTENT = [
    (re.compile(r"(?:notion\.(?:so|com|site)|collection:/)/\S*[0-9a-f]{8}-?(?:[0-9a-f]{4}-?){3}[0-9a-f]{12}"), "Notion 링크"),
    (re.compile(r"\b(?:ntn_[A-Za-z0-9]{20,}|secret_[A-Za-z0-9]{40,})"), "Notion 토큰"),
    (re.compile(r"\b(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,})"), "GitHub 토큰"),
    (re.compile(r"\bsk-[A-Za-z0-9_-]{20,}"), "AI 서비스 키"),
    (re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----"), "개인 키"),
    (re.compile(r"/Users/[A-Za-z0-9._-]+/"), "개인 폴더 경로"),
]


def find(path: str, text: str) -> list[str]:
    """찾은 비밀값 자체는 출력하지 않고 위치와 종류만 돌려준다."""
    found = [f"{path}: {name}" for pattern, name in PATHS if pattern.search(path)]
    for number, line in enumerate(text.split("\n"), 1):
        found += [f"{path}:{number}: {name}" for pattern, name in CONTENT if pattern.search(line)]
    return found


def _git(*args: str) -> bytes:
    return subprocess.run(["git", *args], check=True, capture_output=True).stdout


def main() -> int:
    staged = "--staged" in sys.argv[1:]
    command = ("diff", "--cached", "--name-only", "--diff-filter=ACMR", "-z") if staged else ("ls-files", "-z")
    found: list[str] = []
    for path in filter(None, _git(*command).decode("utf-8").split("\0")):
        found += find(path, _git("show", f":{path}").decode("utf-8", "replace"))
    for item in found:
        print(item, file=sys.stderr)
    if found:
        print("공개하면 안 되는 내용일 수 있어 중단했습니다.", file=sys.stderr)
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
