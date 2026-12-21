"""Verify S19 build evidence, packaged assets, and source provenance.

This module is deliberately read-only.  It verifies evidence produced by the
canonical local/CI gate; it does not manufacture a passing report when a
build, test, or packaging step was skipped.
"""

from __future__ import annotations

from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import sys
from typing import Iterable, Sequence
import xml.etree.ElementTree as ET
from zipfile import ZipFile


class VerificationError(AssertionError):
    """Raised when required build evidence is absent or invalid."""


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def tree(path: Path) -> dict[str, bytes]:
    if not path.is_dir():
        raise VerificationError(f"Missing asset tree: {path}")
    return {
        item.relative_to(path).as_posix(): item.read_bytes()
        for item in path.rglob("*")
        if item.is_file() and item.name != ".DS_Store"
    }


def require_files(root: Path, relative_paths: Iterable[str], label: str) -> list[Path]:
    paths = [root / relative for relative in relative_paths]
    missing = [str(path.relative_to(root)) for path in paths if not path.is_file()]
    if missing:
        raise VerificationError(f"Missing {label}: {', '.join(missing)}")
    return paths


def _junit_totals(reports: Sequence[Path]) -> Counter:
    if not reports:
        raise VerificationError("Missing JUnit evidence")

    totals: Counter = Counter()
    for report in reports:
        try:
            root = ET.parse(report).getroot()
        except (ET.ParseError, OSError) as exc:
            raise VerificationError(f"Unreadable JUnit evidence: {report}: {exc}") from exc

        suites = [root] if root.tag.endswith("testsuite") else list(root.iter("testsuite"))
        if not suites:
            raise VerificationError(f"JUnit evidence has no testsuite: {report}")

        report_totals: Counter = Counter()
        for suite in suites:
            cases = list(suite.iter("testcase"))
            observed = Counter(
                tests=len(cases),
                failures=sum(1 for case in cases for _ in case.iter("failure")),
                errors=sum(1 for case in cases for _ in case.iter("error")),
                skipped=sum(1 for case in cases for _ in case.iter("skipped")),
            )
            for key, actual in observed.items():
                declared = suite.attrib.get(key)
                if declared is not None:
                    try:
                        declared_value = int(declared)
                    except ValueError as exc:
                        raise VerificationError(f"Invalid JUnit {key} count in {report}") from exc
                    if declared_value != actual:
                        raise VerificationError(
                            f"Contradictory JUnit {key} count in {report}: declared {declared_value}, observed {actual}"
                        )
                report_totals[key] += actual
        totals.update(report_totals)
    return totals


def verify_junit_evidence(reports: Sequence[Path], label: str) -> Counter:
    """Require non-empty, successful, non-skipped JUnit evidence."""

    totals = _junit_totals(reports)
    if totals["tests"] <= 0:
        raise VerificationError(f"{label} has no executed tests: {dict(totals)}")
    if any(totals[key] for key in ("failures", "errors", "skipped")):
        raise VerificationError(f"{label} is not clean: {dict(totals)}")
    print(f"PASS {label}: {dict(totals)} in {len(reports)} suites")
    return totals


def verify_asset_archive(path: Path, prefixes: Sequence[str], expected: dict[str, bytes]) -> None:
    if not path.is_file():
        raise VerificationError(f"Missing packaged artifact: {path}")
    with ZipFile(path) as archive:
        observed: dict[str, dict[str, bytes]] = {}
        for prefix in prefixes:
            observed[prefix] = {
                name[len(prefix):]: archive.read(name)
                for name in archive.namelist()
                if name.startswith(prefix) and not name.endswith("/")
            }
    for prefix, actual in observed.items():
        if actual == expected:
            print(f"PASS {path.name}: {len(actual)} exact embedded assets at {prefix}")
            return
    summary = {prefix: sorted(files) for prefix, files in observed.items() if files}
    raise VerificationError(
        f"Asset mismatch: {path}; expected {sorted(expected)}, observed {summary}"
    )


def verify_manifest_privacy(root: Path) -> None:
    manifest_path = root / "app/src/main/AndroidManifest.xml"
    if not manifest_path.is_file():
        raise VerificationError("Missing app AndroidManifest.xml")
    content = manifest_path.read_text()
    prohibited = (
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
        "com.google.android.gms.ads.APPLICATION_ID",
    )
    found_prohibited = [p for p in prohibited if p in content]
    if found_prohibited:
        raise VerificationError(f"Prohibited entries in AndroidManifest.xml: {found_prohibited}")

    required = (
        'android:icon="@mipmap/ic_launcher"',
        'android:roundIcon="@mipmap/ic_launcher_round"',
        'android:allowBackup="false"',
        'android:dataExtractionRules="@xml/data_extraction_rules"',
        'android:fullBackupContent="@xml/backup_rules"',
    )
    missing_required = [r for r in required if r not in content]
    if missing_required:
        raise VerificationError(f"Missing required attributes in AndroidManifest.xml: {missing_required}")

    data_rules_path = root / "app/src/main/res/xml/data_extraction_rules.xml"
    backup_rules_path = root / "app/src/main/res/xml/backup_rules.xml"
    if not data_rules_path.is_file() or not backup_rules_path.is_file():
        raise VerificationError("Missing backup rules or data extraction rules file")
    data_rules = data_rules_path.read_text()
    backup_rules = backup_rules_path.read_text()
    for rules, name in ((data_rules, "data_extraction_rules.xml"), (backup_rules, "backup_rules.xml")):
        if "NodeAuthSettings.xml" not in rules or "cloud_storage_app.xml" not in rules:
            raise VerificationError(f"{name} must exclude NodeAuthSettings.xml and cloud_storage_app.xml")

    icon_anydpi = root / "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml"
    icon_round_anydpi = root / "app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml"
    if not icon_anydpi.is_file() or not icon_round_anydpi.is_file():
        raise VerificationError("Missing adaptive icon XML definitions")

    print("PASS S20 manifest privacy, backup rules and launcher icon attributes")


def verify_distribution_prerequisites(root: Path) -> None:
    pages_dir = root / "github-pages"
    if not pages_dir.is_dir():
        raise VerificationError("Missing github-pages directory")

    required_pages = (
        ("index.html", "ENABLIT"),
        ("privacy/index.html", "Privacy Policy"),
        ("support/index.html", "Support & Security"),
        ("deletion/index.html", "Data & Account Deletion"),
        ("terms/index.html", "Terms of Service"),
        ("join/index.html", "Enablit Invite"),
    )
    for rel_path, required_str in required_pages:
        page_file = pages_dir / rel_path
        if not page_file.is_file():
            raise VerificationError(f"Missing required distribution page: github-pages/{rel_path}")
        content = page_file.read_text()
        if required_str not in content:
            raise VerificationError(
                f"github-pages/{rel_path} missing required heading or text '{required_str}'"
            )

    assetlinks_file = pages_dir / ".well-known/assetlinks.json"
    if not assetlinks_file.is_file():
        raise VerificationError("Missing github-pages/.well-known/assetlinks.json")
    try:
        assetlinks = json.loads(assetlinks_file.read_text())
    except json.JSONDecodeError as exc:
        raise VerificationError(f"Malformed assetlinks.json: {exc}") from exc

    if not isinstance(assetlinks, list) or len(assetlinks) == 0:
        raise VerificationError("assetlinks.json must be a non-empty list")
    entry = assetlinks[0]
    relation = entry.get("relation", [])
    if "delegate_permission/common.handle_all_urls" not in relation:
        raise VerificationError("assetlinks.json missing handle_all_urls relation")
    target = entry.get("target", {})
    if target.get("namespace") != "android_app":
        raise VerificationError("assetlinks.json target namespace must be android_app")
    if target.get("package_name") != "com.pratham.cloudstorage":
        raise VerificationError("assetlinks.json target package_name must be com.pratham.cloudstorage")
    fps = target.get("sha256_cert_fingerprints", [])
    if not fps or not isinstance(fps, list):
        raise VerificationError("assetlinks.json missing sha256_cert_fingerprints")

    # Verify absence of leaked credentials in github-pages
    for item in pages_dir.rglob("*"):
        if item.is_file() and item.name != ".DS_Store":
            text = item.read_text(errors="ignore")
            for forbidden in ("password123", "X-Session-Token", "BEGIN RSA PRIVATE KEY", "BEGIN PRIVATE KEY"):
                if forbidden in text:
                    raise VerificationError(f"Prohibited secret '{forbidden}' found in {item.relative_to(root)}")

    # Verify manifest App Link configuration
    manifest = (root / "app/src/main/AndroidManifest.xml").read_text()
    if 'android:autoVerify="true"' not in manifest or 'android:pathPrefix="/join"' not in manifest:
        raise VerificationError("AndroidManifest.xml missing autoVerify or /join pathPrefix")
    if 'android:scheme="easystoragecloud"' not in manifest:
        raise VerificationError("AndroidManifest.xml missing easystoragecloud fallback scheme")

    print("PASS S21 distribution prerequisites: privacy/support/deletion pages, assetlinks schema, and App Links")


def verify_elf_16kb_alignment(apk_path: Path) -> list[str]:
    import struct

    if not apk_path.is_file():
        raise VerificationError(f"Missing APK for ELF inspection: {apk_path}")
    verified: list[str] = []
    with ZipFile(apk_path) as z:
        for name in z.namelist():
            if not name.endswith(".so"):
                continue
            data = z.read(name)
            if data[:4] != b"\x7fELF":
                raise VerificationError(f"Invalid ELF magic in {name}")
            ei_class = data[4]
            ei_data = data[5]
            endian = "<" if ei_data == 1 else ">"
            if ei_class == 2:  # 64-bit (ARM64 / x86_64)
                e_phoff = struct.unpack_from(f"{endian}Q", data, 32)[0]
                e_phentsize = struct.unpack_from(f"{endian}H", data, 54)[0]
                e_phnum = struct.unpack_from(f"{endian}H", data, 56)[0]
                for i in range(e_phnum):
                    offset = e_phoff + i * e_phentsize
                    p_type = struct.unpack_from(f"{endian}I", data, offset)[0]
                    if p_type == 1:  # PT_LOAD
                        p_align = struct.unpack_from(f"{endian}Q", data, offset + 48)[0]
                        if p_align < 0x4000:
                            raise VerificationError(
                                f"64-bit ELF {name} PT_LOAD segment alignment {p_align} < 16384 (0x4000)"
                            )
                verified.append(f"{name} (64-bit, 16 KB aligned)")
            elif ei_class == 1:  # 32-bit (armeabi-v7a / x86)
                e_phoff = struct.unpack_from(f"{endian}I", data, 28)[0]
                e_phentsize = struct.unpack_from(f"{endian}H", data, 42)[0]
                e_phnum = struct.unpack_from(f"{endian}H", data, 44)[0]
                for i in range(e_phnum):
                    offset = e_phoff + i * e_phentsize
                    p_type = struct.unpack_from(f"{endian}I", data, offset)[0]
                    if p_type == 1:
                        p_align = struct.unpack_from(f"{endian}I", data, offset + 28)[0]
                        if p_align < 0x1000:
                            raise VerificationError(
                                f"32-bit ELF {name} PT_LOAD segment alignment {p_align} < 4096 (0x1000)"
                            )
                verified.append(f"{name} (32-bit, 4 KB aligned)")
    if not verified:
        raise VerificationError(f"No native libraries found in {apk_path.name}")
    print(f"PASS 16 KB ELF alignment: {len(verified)} native libraries inspected in {apk_path.name}")
    return verified


def _files_under(root: Path, directory: str) -> set[Path]:
    base = root / directory
    return {
        path for path in base.rglob("*") if path.is_file() and path.name != ".DS_Store"
    } if base.is_dir() else set()


def paths_with_prefix(root: Path, paths: Sequence[Path], prefixes: tuple[str, ...]) -> list[Path]:
    return [
        path for path in paths
        if path.relative_to(root).as_posix().startswith(prefixes)
    ]


def build_input_paths(root: Path) -> list[Path]:
    paths: set[Path] = set()
    for directory in ("app/src", "node-core/src", "relay/src", "ui/src", "ui/tests"):
        paths.update(_files_under(root, directory))
    for relative in (
        "gradlew",
        "gradle/wrapper/gradle-wrapper.jar",
        "gradle/wrapper/gradle-wrapper.properties",
        "package.json",
        "package-lock.json",
        "build.gradle.kts",
        "settings.gradle.kts",
        "gradle.properties",
        "app/build.gradle.kts",
        "node-core/build.gradle.kts",
        "relay/build.gradle.kts",
        "ui/package.json",
        "ui/package-lock.json",
        "ui/playwright.relay-auth.config.ts",
        "ui/vite.config.ts",
        "ui/vite.apk-verification.config.ts",
        "ui/tsconfig.json",
        "ui/tsconfig.offline.json",
        "ui/scripts/package-embedded.mjs",
        "scripts/verify_artifacts.py",
    ):
        path = root / relative
        if path.is_file():
            paths.add(path)
    if not paths:
        raise VerificationError("No build inputs found")
    return sorted(paths)


def print_build_input_hashes(root: Path, paths: Sequence[Path]) -> str:
    source_hash = hashlib.sha256()
    for path in paths:
        relative = path.relative_to(root).as_posix()
        file_hash = digest(path.read_bytes())
        source_hash.update(relative.encode() + b"\0" + bytes.fromhex(file_hash))
        print(f"BUILD_INPUT_SHA256 {file_hash}  {relative}")
    result = source_hash.hexdigest()
    print(f"SOURCE_SET_SHA256 {result} ({len(paths)} build-input files)")
    return result


def pipeline_contract_paths(root: Path) -> list[Path]:
    paths: set[Path] = set()
    for directory in (".github/workflows",):
        paths.update(_files_under(root, directory))
    for relative in (
        ".dockerignore",
        "Dockerfile",
        "relay/Dockerfile",
        "render.yaml",
        "scripts/docker_smoke.sh",
        "scripts/test_verify_artifacts.py",
    ):
        path = root / relative
        if path.is_file():
            paths.add(path)
    return sorted(paths)


def print_pipeline_hashes(root: Path, paths: Sequence[Path]) -> str:
    pipeline_hash = hashlib.sha256()
    for path in paths:
        relative = path.relative_to(root).as_posix()
        file_hash = digest(path.read_bytes())
        pipeline_hash.update(relative.encode() + b"\0" + bytes.fromhex(file_hash))
        print(f"PIPELINE_INPUT_SHA256 {file_hash}  {relative}")
    result = pipeline_hash.hexdigest()
    print(f"PIPELINE_SET_SHA256 {result} ({len(paths)} CI/container-input files)")
    return result


def require_fresh_evidence(
    root: Path,
    evidence: Sequence[Path],
    inputs: Sequence[Path],
    label: str,
) -> None:
    """Reject evidence older than the inputs it purports to check.

    This is an evidence freshness floor, not a claim that a build is recent or
    reproducible.  The exact input hashes are printed separately above.
    """

    newest_input = max(path.stat().st_mtime_ns for path in inputs)
    stale = [
        str(path.relative_to(root))
        for path in evidence
        if path.stat().st_mtime_ns < newest_input
    ]
    if stale:
        raise VerificationError(
            f"{label} is older than its build inputs; rerun the producing check: {', '.join(stale)}"
        )


def verify(root: Path) -> None:
    root = root.resolve()
    all_inputs = build_input_paths(root)
    gradle_inputs = [
        path for path in all_inputs
        if not path.relative_to(root).as_posix().startswith("ui/")
        and not path.relative_to(root).as_posix().startswith("scripts/")
        and not path.relative_to(root).as_posix().startswith("app/src/main/assets/web/")
        and not path.relative_to(root).as_posix().startswith("relay/src/main/resources/static/")
        and path.relative_to(root).as_posix() not in {"package.json", "package-lock.json"}
    ]
    ui_inputs = paths_with_prefix(root, all_inputs, ("ui/",)) + [
        root / "package.json",
        root / "package-lock.json",
    ]

    app_reports = sorted((root / "app/build/test-results/testDebugUnitTest").glob("TEST-*.xml"))
    node_core_reports = sorted((root / "node-core/build/test-results/test").glob("TEST-*.xml"))
    relay_reports = sorted((root / "relay/build/test-results/test").glob("TEST-*.xml"))
    browser_report = require_files(
        root,
        ("ui/playwright-report/relay-auth-junit.xml",),
        "browser JUnit evidence",
    )
    verify_junit_evidence(app_reports, "app JVM tests")
    verify_junit_evidence(node_core_reports, "node-core JVM tests")
    verify_junit_evidence(relay_reports, "relay JVM tests")
    verify_junit_evidence(browser_report, "browser Playwright tests")
    require_fresh_evidence(root, browser_report, ui_inputs, "Browser evidence")
    require_fresh_evidence(root, app_reports + node_core_reports + relay_reports, gradle_inputs, "Gradle evidence")

    lint_reports = require_files(
        root,
        ("app/build/reports/lint-results-debug.xml", "app/build/reports/lint-results-release.xml"),
        "lint evidence",
    )
    for report in lint_reports:
        counts = Counter(issue.attrib.get("severity") for issue in ET.parse(report).getroot().iter("issue"))
        if counts["Error"] or counts["Fatal"]:
            raise VerificationError(f"{report.relative_to(root)} has fatal lint issues: {dict(counts)}")
        print(f"PASS {report.relative_to(root)} lint: {dict(counts)}")
    require_fresh_evidence(root, lint_reports, gradle_inputs, "Lint evidence")

    expected_assets = tree(root / "ui/dist")
    if not expected_assets:
        raise VerificationError("Missing UI build output: ui/dist")
    for destination in (root / "app/src/main/assets/web", root / "relay/src/main/resources/static"):
        if tree(destination) != expected_assets:
            raise VerificationError(f"UI asset mismatch: {destination.relative_to(root)}")
    print(f"PASS UI/app/relay source trees: {len(expected_assets)} byte-identical assets")

    verify_manifest_privacy(root)
    verify_distribution_prerequisites(root)

    release_apk_rel = "app/build/outputs/apk/release/app-release.apk"
    if not (root / release_apk_rel).is_file():
        release_apk_rel = "app/build/outputs/apk/release/app-release-unsigned.apk"

    artifacts = require_files(
        root,
        (
            "app/build/outputs/apk/debug/app-debug.apk",
            "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
            release_apk_rel,
            "app/build/outputs/bundle/release/app-release.aab",
            "relay/build/libs/relay.jar",
        ),
        "release artifacts",
    )
    if artifacts[2].name == "app-release.apk":
        print("PASS release APK is signed: app-release.apk")
    else:
        print("INFO release APK is unsigned: app-release-unsigned.apk (unsigned local build)")

    verify_asset_archive(artifacts[0], ("assets/web/",), expected_assets)
    verify_asset_archive(artifacts[2], ("assets/web/",), expected_assets)
    verify_asset_archive(artifacts[3], ("base/assets/web/", "assets/web/"), expected_assets)
    verify_asset_archive(artifacts[4], ("static/",), expected_assets)
    verify_elf_16kb_alignment(artifacts[0])
    # Generated web trees are validated byte-for-byte above.  They are not
    # included in the mtime floor because Gradle may correctly reuse a
    # package task after the UI packaging step has refreshed those trees.
    # Exact archive parity, plus the Gradle source floor, is the evidence here;
    # it is not a claim that every output was rebuilt from wall-clock freshness.
    require_fresh_evidence(root, artifacts, gradle_inputs, "Packaged artifacts")
    for artifact in artifacts:
        data = artifact.read_bytes()
        print(f"SHA256 {digest(data)}  {artifact.relative_to(root)} ({len(data)} bytes)")

    print_build_input_hashes(root, gradle_inputs)
    pipeline_inputs = pipeline_contract_paths(root)
    if not pipeline_inputs:
        raise VerificationError("No CI/container contract inputs found")
    print_pipeline_hashes(root, pipeline_inputs)

    # Keep the historical workflow/document checks, but make their output
    # clearly evidence-only; these checks do not make a stale build current.
    documents = [root / "AGENTS.md", root / "docs/PRODUCTION_REPAIR_PLAN.md"]
    documents += sorted((root / "docs/production").glob("*.md"))
    documents += sorted((root / "session/20261004_025831").glob("*.md"))
    links = 0
    for document in documents:
        for target in re.findall(r"\]\(([^)]+)\)", document.read_text()):
            if target.startswith(("http:", "https:", "mailto:", "#")):
                continue
            local = target.split("#", 1)[0]
            if local:
                if not (document.parent / local).exists():
                    raise VerificationError(
                        f"Broken link in {document.relative_to(root)}: {local}"
                    )
                links += 1
    print(f"PASS {len(documents)} workflow/evidence documents: {links} local links resolve")

    master = (root / "docs/PRODUCTION_REPAIR_PLAN.md").read_text()
    rows = re.findall(
        r"\| \[([ x])\] \| (S\d{2}) \|[^\n]+\| (DONE|ACTIVE|BLOCKED|PENDING|DEFERRED_TESTS) \|",
        master,
    )
    if [row[1] for row in rows] != [f"S{i:02d}" for i in range(26)]:
        raise VerificationError("Master step ordering is invalid")
    if sum(status in ("ACTIVE", "BLOCKED") for _, _, status in rows) > 1:
        raise VerificationError("More than one active/blocked master step")
    if not all((check == "x") == (status == "DONE") for check, _, status in rows):
        raise VerificationError("Master step checkbox/status invariant failed")
    print(f"PASS ordered master step/checkbox invariants: {dict(Counter(status for _, _, status in rows))}")
    print("INFO freshness: input mtime floors and exact hashes verified; no broader freshness claim is made")


if __name__ == "__main__":
    try:
        verify(Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[1])
    except (VerificationError, AssertionError, OSError, KeyError, ValueError) as exc:
        print(f"FAIL artifact verification: {exc}", file=sys.stderr)
        raise SystemExit(1) from exc
