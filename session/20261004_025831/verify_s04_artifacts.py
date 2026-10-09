"""Read-only S04/S05 evidence checks; run from the repository root after building."""

from collections import Counter
import hashlib
from pathlib import Path
import re
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]


def digest(data):
    return hashlib.sha256(data).hexdigest()


def tree(path):
    return {
        item.relative_to(path).as_posix(): item.read_bytes()
        for item in path.rglob("*")
        if item.is_file() and item.name != ".DS_Store"
    }


def archive_assets(path, prefix, expected):
    with ZipFile(path) as archive:
        actual = {
            name[len(prefix):]: archive.read(name)
            for name in archive.namelist()
            if name.startswith(prefix) and not name.endswith("/")
        }
    assert actual == expected, f"Asset mismatch: {path}"
    print(f"PASS {path.relative_to(ROOT)}: {len(actual)} exact embedded assets")


for module, task in (("app", "testDebugUnitTest"), ("relay", "test")):
    reports = sorted((ROOT / module / "build/test-results" / task).glob("TEST-*.xml"))
    assert reports, f"Missing {module} test evidence"
    totals = Counter()
    for report in reports:
        suite = ET.parse(report).getroot()
        totals.update({key: int(suite.attrib.get(key, 0)) for key in ("tests", "failures", "errors", "skipped")})
    assert totals["tests"] > 0 and all(totals[key] == 0 for key in ("failures", "errors", "skipped")), totals
    print(f"PASS {module}: {dict(totals)} in {len(reports)} suites")

for variant in ("debug", "release"):
    report = ROOT / f"app/build/reports/lint-results-{variant}.xml"
    counts = Counter(issue.attrib["severity"] for issue in ET.parse(report).getroot().findall("issue"))
    assert counts["Error"] == 0 and counts["Fatal"] == 0, counts
    print(f"PASS {variant} lint: {dict(counts)}")

assets = tree(ROOT / "ui/dist")
assert assets and assets == tree(ROOT / "app/src/main/assets/web") == tree(ROOT / "relay/src/main/resources/static")
print(f"PASS UI/app/relay source trees: {len(assets)} byte-identical assets")
for artifact in ("app/build/outputs/apk/debug/app-debug.apk", "app/build/outputs/apk/release/app-release-unsigned.apk"):
    archive_assets(ROOT / artifact, "assets/web/", assets)
jars = list((ROOT / "relay/build/libs").glob("*.jar"))
assert len(jars) == 1, jars
archive_assets(jars[0], "static/", assets)

for artifact in (
    "app/build/outputs/apk/debug/app-debug.apk",
    "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
    "app/build/outputs/apk/release/app-release-unsigned.apk",
    "relay/build/libs/relay.jar",
):
    data = (ROOT / artifact).read_bytes()
    print(f"SHA256 {digest(data)}  {artifact} ({len(data)} bytes)")

source_paths = set()
for directory in ("app/src", "relay/src", "ui/src", "ui/tests"):
    source_paths.update(path for path in (ROOT / directory).rglob("*") if path.is_file() and path.name != ".DS_Store")
for name in ("build.gradle.kts", "settings.gradle.kts", "gradle.properties", "app/build.gradle.kts", "relay/build.gradle.kts", "ui/package.json", "ui/package-lock.json", "ui/playwright.relay-auth.config.ts", "ui/vite.apk-verification.config.ts", "ui/tsconfig.offline.json", "ui/scripts/package-embedded.mjs"):
    source_paths.add(ROOT / name)
source_hash = hashlib.sha256()
for path in sorted(source_paths):
    source_hash.update(path.relative_to(ROOT).as_posix().encode() + b"\0" + hashlib.sha256(path.read_bytes()).digest())
print(f"SOURCE_SET_SHA256 {source_hash.hexdigest()} ({len(source_paths)} runtime/resource/test/build files)")

documents = [ROOT / "AGENTS.md", ROOT / "docs/PRODUCTION_REPAIR_PLAN.md"]
documents += sorted((ROOT / "docs/production").glob("*.md"))
documents += sorted(Path(__file__).parent.glob("*.md"))
links = 0
for document in documents:
    for target in re.findall(r"\]\(([^)]+)\)", document.read_text()):
        if target.startswith(("http:", "https:", "mailto:", "#")):
            continue
        local = target.split("#", 1)[0]
        if local:
            assert (document.parent / local).exists(), f"Broken link in {document.relative_to(ROOT)}: {local}"
            links += 1
print(f"PASS {len(documents)} workflow/evidence documents: {links} local links resolve")

master = (ROOT / "docs/PRODUCTION_REPAIR_PLAN.md").read_text()
rows = re.findall(r"\| \[([ x])\] \| (S\d{2}) \|[^\n]+\| (DONE|ACTIVE|BLOCKED|PENDING|DEFERRED_TESTS) \|", master)
assert [row[1] for row in rows] == [f"S{i:02d}" for i in range(26)], rows
assert sum(status in ("ACTIVE", "BLOCKED") for _, _, status in rows) <= 1
assert all((check == "x") == (status == "DONE") for check, _, status in rows)
print(f"PASS ordered master step/checkbox invariants: {dict(Counter(status for _, _, status in rows))}")
