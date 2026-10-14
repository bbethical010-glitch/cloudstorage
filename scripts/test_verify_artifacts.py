"""Negative-case tests for the S19 artifact verifier."""

from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

import struct
from verify_artifacts import (
    VerificationError,
    verify_asset_archive,
    verify_distribution_prerequisites,
    verify_elf_16kb_alignment,
    verify_junit_evidence,
    verify_manifest_privacy,
)


def make_mock_elf64(p_align: int) -> bytes:
    header = bytearray(b"\x7fELF\x02\x01" + b"\x00" * 10)
    header += b"\x00" * 16
    header += struct.pack("<Q", 64)  # e_phoff
    header += struct.pack("<Q", 0)   # e_shoff
    header += struct.pack("<I", 0)   # e_flags
    header += struct.pack("<H", 64)  # e_ehsize
    header += struct.pack("<H", 56)  # e_phentsize
    header += struct.pack("<H", 1)   # e_phnum
    header += struct.pack("<HHH", 0, 0, 0)
    ph = bytearray(struct.pack("<I", 1))  # PT_LOAD
    ph += struct.pack("<I", 5)            # p_flags
    ph += struct.pack("<Q", 0)            # p_offset
    ph += struct.pack("<Q", 0)            # p_vaddr
    ph += struct.pack("<Q", 0)            # p_paddr
    ph += struct.pack("<Q", 120)          # p_filesz
    ph += struct.pack("<Q", 120)          # p_memsz
    ph += struct.pack("<Q", p_align)      # p_align
    return bytes(header + ph)


class VerifyArtifactsNegativeTests(unittest.TestCase):
    def test_missing_evidence_fails_closed(self) -> None:
        with self.assertRaises(VerificationError):
            verify_junit_evidence([], "browser Playwright tests")

    def test_failed_evidence_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            report = Path(directory) / "failed.xml"
            report.write_text(
                '<testsuite tests="1" failures="1" errors="0" skipped="0">'
                '<testcase><failure>boom</failure></testcase></testsuite>'
            )
            with self.assertRaises(VerificationError):
                verify_junit_evidence([report], "app JVM tests")

    def test_skipped_evidence_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            report = Path(directory) / "skipped.xml"
            report.write_text(
                '<testsuite tests="1" failures="0" errors="0" skipped="1">'
                '<testcase><skipped /></testcase></testsuite>'
            )
            with self.assertRaises(VerificationError):
                verify_junit_evidence([report], "relay JVM tests")

    def test_contradictory_aggregate_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            report = Path(directory) / "contradictory.xml"
            report.write_text(
                '<testsuite tests="1" failures="0" errors="0" skipped="0">'
                '<testcase><failure>boom</failure></testcase></testsuite>'
            )
            with self.assertRaises(VerificationError):
                verify_junit_evidence([report], "browser Playwright tests")

    def test_aggregate_without_cases_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            report = Path(directory) / "empty.xml"
            report.write_text('<testsuite tests="1" failures="0" errors="0" skipped="0" />')
            with self.assertRaises(VerificationError):
                verify_junit_evidence([report], "app JVM tests")

    def test_mismatched_embedded_assets_fail_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            archive_path = Path(directory) / "app.apk"
            with ZipFile(archive_path, "w") as archive:
                archive.writestr("assets/web/index.html", b"old")
            with self.assertRaises(VerificationError):
                verify_asset_archive(
                    archive_path,
                    ("assets/web/",),
                    {"index.html": b"current"},
                )

    def test_prohibited_manifest_permission_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            manifest = root / "app/src/main/AndroidManifest.xml"
            manifest.parent.mkdir(parents=True)
            manifest.write_text(
                '<manifest><uses-permission android:name="android.permission.READ_MEDIA_IMAGES" /></manifest>'
            )
            with self.assertRaises(VerificationError):
                verify_manifest_privacy(root)

    def test_misaligned_64bit_elf_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            apk_path = Path(directory) / "bad.apk"
            with ZipFile(apk_path, "w") as archive:
                archive.writestr("lib/arm64-v8a/libtest.so", make_mock_elf64(p_align=4096))
            with self.assertRaises(VerificationError) as ctx:
                verify_elf_16kb_alignment(apk_path)
            self.assertIn("PT_LOAD segment alignment 4096 < 16384", str(ctx.exception))

    def test_aligned_64bit_elf_passes(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            apk_path = Path(directory) / "good.apk"
            with ZipFile(apk_path, "w") as archive:
                archive.writestr("lib/arm64-v8a/libtest.so", make_mock_elf64(p_align=16384))
            verified = verify_elf_16kb_alignment(apk_path)
            self.assertEqual(len(verified), 1)
            self.assertIn("16 KB aligned", verified[0])

    def test_missing_distribution_pages_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            pages = root / "github-pages"
            pages.mkdir()
            with self.assertRaises(VerificationError) as ctx:
                verify_distribution_prerequisites(root)
            self.assertIn("Missing required distribution page", str(ctx.exception))

    def test_malformed_assetlinks_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            pages = root / "github-pages"
            pages.mkdir()
            for page in ("index.html", "privacy/index.html", "support/index.html", "deletion/index.html", "terms/index.html", "join/index.html"):
                p = pages / page
                p.parent.mkdir(parents=True, exist_ok=True)
                title = "Privacy Policy" if "privacy" in page else ("Support & Security" if "support" in page else ("Data & Account Deletion" if "deletion" in page else ("Terms of Service" if "terms" in page else ("Easy Storage Cloud Invite" if "join" in page else "EASY STORAGE CLOUD"))))
                p.write_text(f"<h1>{title}</h1>")
            al = pages / ".well-known/assetlinks.json"
            al.parent.mkdir(parents=True, exist_ok=True)
            al.write_text("invalid json")
            with self.assertRaises(VerificationError) as ctx:
                verify_distribution_prerequisites(root)
            self.assertIn("Malformed assetlinks.json", str(ctx.exception))


if __name__ == "__main__":
    unittest.main()
