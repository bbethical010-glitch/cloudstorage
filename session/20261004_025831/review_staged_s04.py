"""Read-only staged scope/credential-pattern/embedded-asset check for S04 publication."""

from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)


paths = [name.decode() for name in git("diff", "--cached", "--name-only", "--diff-filter=ACMR", "-z").split(b"\0") if name]
assert paths, "No staged publication scope"
patterns = {
    "private-key": rb"-----BEGIN (?:RSA |EC |OPENSSH |DSA |ENCRYPTED )?PRIVATE KEY-----",
    "github-token": rb"(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{40,})",
    "aws-access-key": rb"(?:AKIA|ASIA)[A-Z0-9]{16}",
    "provider-secret": rb"(?:sk-(?:proj-|svcacct-)?[A-Za-z0-9_-]{40,}|xox[baprs]-[A-Za-z0-9-]{20,})",
}
findings = []
for name in paths:
    parts = Path(name).parts
    assert not any(part in {"__agent__", "node_modules", ".gradle", "build", "test-results", "playwright-report"} for part in parts), name
    assert not name.endswith((".apk", ".aab", ".jks", ".keystore", ".hprof", ".pem")), name
    assert Path(name).name not in {"local.properties", ".env", ".env.local", "logcat.txt", "logcat2.txt"}, name
    content = git("show", f":{name}")
    assert content == (ROOT / name).read_bytes(), f"Staged/working mismatch: {name}"
    for label, pattern in patterns.items():
        if re.search(pattern, content):
            findings.append((name, label))  # Never print matching credential values.
assert not findings, f"Review required (paths/patterns only): {findings}"
print(f"PASS {len(paths)} staged added/modified files: scope, current bytes, high-confidence credential patterns")

for directory in ("app/src/main/assets/web", "relay/src/main/resources/static"):
    names = [name.decode() for name in git("ls-files", "-z", directory).split(b"\0") if name]
    indexed = {Path(name).relative_to(directory).as_posix(): git("show", f":{name}") for name in names}
    source = {path.relative_to(ROOT / "ui/dist").as_posix(): path.read_bytes() for path in (ROOT / "ui/dist").rglob("*") if path.is_file() and path.name != ".DS_Store"}
    assert indexed == source, f"Staged assets differ from tested bundle: {directory}"
    print(f"PASS indexed {directory}: all {len(indexed)} tested asset bytes, no stale generations")
