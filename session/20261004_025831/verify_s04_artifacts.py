"""Historical compatibility entry point for the canonical artifact checker."""

from pathlib import Path
import runpy


ROOT = Path(__file__).resolve().parents[2]
runpy.run_path(str(ROOT / "scripts/verify_artifacts.py"), run_name="__main__")
