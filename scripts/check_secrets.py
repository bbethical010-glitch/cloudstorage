"""Refuse keys, passwords and signing files in the repository.

    python3 scripts/check_secrets.py             every tracked file
    python3 scripts/check_secrets.py --history   every version of every file, in all branches (slower)

It prints where something was found, never the secret itself. A key that was ever pushed must be replaced at its
provider; deleting the file is not enough.
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

FILE_NAMES = re.compile(r"(^|/)(\.env(\.[\w-]+)?|\.dev\.vars|local\.properties|[^/]+\.(jks|keystore|p12|pfx|pem|p8))$", re.I)
ALLOWED_NAMES = re.compile(r"\.example$")

SECRETS = {
    "private key": rb"-----BEGIN (?:RSA |EC |OPENSSH |DSA |ENCRYPTED )?PRIVATE KEY-----(?:\\n|\s)+[A-Za-z0-9+/]{40}",
    "GitHub token": rb"\b(?:gh[pousr]_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{60,})\b",
    "Google API key": rb"\bAIza[0-9A-Za-z_-]{35}\b",
    "Google OAuth secret": rb"\bGOCSPX-[A-Za-z0-9_-]{28}\b",
    "AWS access key": rb"\b(?:AKIA|ASIA)[A-Z0-9]{16}\b",
    "Slack token": rb"\bxox[abprs]-[A-Za-z0-9-]{20,}",
    "Render API key": rb"\brnd_[A-Za-z0-9]{24,}\b",
    "Stripe key": rb"\b[sr]k_live_[A-Za-z0-9]{20,}\b",
    "AI provider key": rb"\bsk-(?:ant-|proj-)?[A-Za-z0-9_-]{40,}\b",
    # A quoted value anywhere, or a bare one in a settings file. Code that only passes a variable on is fine.
    "signing password": rb"(?i)\b(?:RELEASE_(?:KEYSTORE|STORE|KEY)_PASSWORD|storePassword|keyPassword)\s*[=:]\s*[\"'][^\"'\s$]{6,}[\"']",
    "signing password in a settings file": rb"(?im)^\s*(?:RELEASE_(?:KEYSTORE|STORE|KEY)_PASSWORD|storePassword|keyPassword)\s*[=:]\s*[^\s\"'$]{6,}\s*$",
}
PATTERNS = {name: re.compile(pattern, re.M) for name, pattern in SECRETS.items()}

# Values that documentation uses to show what a key looks like.
PLACEHOLDER = re.compile(rb"EXAMPLE|x{8}|(.)\\1{11}")

# The Firebase client key ships inside every APK, so it is public by design. What it may do is limited in Google Cloud.
ALLOWED = {("app/google-services.json", "Google API key")}


def problems(path: str, content: bytes) -> list[tuple[str, int]]:
    """What is wrong with one file, as (kind, line). Line 0 means the file itself must not be here."""
    if FILE_NAMES.search(path) and not ALLOWED_NAMES.search(path):
        return [("signing or settings file", 0)]
    if b"\0" in content[:8192]:
        return []  # A picture, an archive or a compiled file. Signing files are caught by their names above.
    settings = path.endswith((".properties", ".env", ".yml", ".yaml", ".toml", ".ini"))
    return [
        (kind, content.count(b"\n", 0, match.start()) + 1)
        for kind, pattern in PATTERNS.items()
        if (path, kind) not in ALLOWED and (settings or not kind.endswith("settings file"))
        for match in pattern.finditer(content)
        if not PLACEHOLDER.search(match.group())
    ]


def git(*args: str) -> bytes:
    return subprocess.run(["git", *args], check=True, stdout=subprocess.PIPE).stdout


def tracked():
    root = Path(git("rev-parse", "--show-toplevel").decode().strip())
    for path in git("ls-files", "-z").decode().split("\0"):
        # Deleted here but not yet in git, a link, or a submodule: nothing to read.
        if path and (root / path).is_file() and not (root / path).is_symlink():
            yield path, path, (root / path).read_bytes()


def history():
    names: dict[str, str] = {}
    for line in git("rev-list", "--objects", "--all").decode(errors="replace").splitlines():
        sha, _, path = line.partition(" ")
        if path:
            names.setdefault(sha, path)
    process = subprocess.Popen(["git", "cat-file", "--batch"], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    assert process.stdin and process.stdout
    for sha, path in names.items():
        process.stdin.write(f"{sha}\n".encode())
        process.stdin.flush()
        _, kind, size = process.stdout.readline().split()
        content = process.stdout.read(int(size) + 1)[:-1]
        if kind == b"blob":
            yield path, f"{path} ({sha[:10]})", content
    process.stdin.close()
    process.wait()


def main() -> int:
    found = checked = 0
    for path, label, content in history() if "--history" in sys.argv[1:] else tracked():
        checked += 1
        for kind, line in problems(path, content):
            found += 1
            print(f"FOUND {kind}: {label}{f':{line}' if line else ''}")
    print(f"{checked} files checked, {found} problem(s).")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
