#!/usr/bin/env python3
"""Summarize required V1.5 JVM test suites and fail closed on empty suites."""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


SUITES = {
    "recognition-domain": "test",
    "recognition-runtime": "test",
    "application-core": "testDebugUnitTest",
    "waterlight-renderer": "testDebugUnitTest",
    "recognition-ui": "testDebugUnitTest",
    "recognition-result-components": "testDebugUnitTest",
    "recognition-result-ui": "testDebugUnitTest",
    "magictouch-runtime": "testDebugUnitTest",
    "app": "testDebugUnitTest",
}

# These modules have maintained production-critical unit suites. The Compose-only
# components module currently has no JVM test source; it is reported as NO-SOURCE
# while its business handoff is exercised by recognition-ui integration tests.
REQUIRED_NONEMPTY = {
    "recognition-domain",
    "recognition-runtime",
    "application-core",
    "waterlight-renderer",
    "recognition-ui",
    "recognition-result-ui",
    "magictouch-runtime",
    "app",
}


def parse_suite(module: str, task: str, root: Path, gradle_log: str) -> dict[str, object]:
    xml_files = sorted((root / module / "build" / "test-results").glob("**/TEST-*.xml"))
    cases = 0
    skipped = 0
    failures = 0
    errors = 0
    for xml_path in xml_files:
        try:
            tree = ET.parse(xml_path)
        except ET.ParseError as exc:
            return {
                "module": module,
                "task": f":{module}:{task}",
                "status": "INVALID_XML",
                "xml_files": len(xml_files),
                "error": f"{xml_path}: {exc}",
            }
        for case in tree.iter("testcase"):
            cases += 1
            if case.find("skipped") is not None:
                skipped += 1
            failures += len(case.findall("failure"))
            errors += len(case.findall("error"))

    if not xml_files:
        no_source = re.search(rf"(?m)^> Task :{re.escape(module)}:{re.escape(task)} NO-SOURCE\s*$", gradle_log)
        return {
            "module": module,
            "task": f":{module}:{task}",
            "status": "NO-SOURCE" if no_source else "NOT_RUN",
            "xml_files": 0,
            "tests": 0,
            "executed": 0,
            "skipped": 0,
            "failures": 0,
            "errors": 0,
        }

    status = "FAIL" if failures or errors else ("ZERO_CASES" if cases == 0 else "PASS")
    return {
        "module": module,
        "task": f":{module}:{task}",
        "status": status,
        "xml_files": len(xml_files),
        "tests": cases,
        "executed": cases - skipped,
        "skipped": skipped,
        "failures": failures,
        "errors": errors,
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, default=Path.cwd())
    parser.add_argument("--gradle-log", type=Path, required=True)
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()

    log = args.gradle_log.read_text(encoding="utf-8", errors="replace") if args.gradle_log.exists() else ""
    rows = [parse_suite(module, task, args.root, log) for module, task in SUITES.items()]
    for row in rows:
        if row["module"] in REQUIRED_NONEMPTY and row["status"] in {"NO-SOURCE", "NOT_RUN", "ZERO_CASES"}:
            row["status"] = "FAIL"
            row["error"] = "required production suite produced zero test cases"

    total = {
        key: sum(int(row.get(key, 0)) for row in rows)
        for key in ("tests", "executed", "skipped", "failures", "errors")
    }
    failed = any(row["status"] in {"FAIL", "INVALID_XML", "NOT_RUN", "ZERO_CASES"} for row in rows)
    summary = {
        "status": "FAIL" if failed else "PASS",
        "suites": rows,
        "totals": total,
    }

    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    markdown = [
        "## V1.5 JVM test summary",
        "",
        "| Suite | Result | Tests | Executed | Skipped | Failures | Errors | JUnit XML |",
        "|---|---:|---:|---:|---:|---:|---:|---:|",
    ]
    for row in rows:
        markdown.append(
            f"| `{row['task']}` | {row['status']} | {row.get('tests', 0)} | "
            f"{row.get('executed', 0)} | {row.get('skipped', 0)} | "
            f"{row.get('failures', 0)} | {row.get('errors', 0)} | {row.get('xml_files', 0)} |"
        )
    markdown += [
        "",
        f"**Total:** {total['tests']} tests, {total['executed']} executed, {total['skipped']} skipped, "
        f"{total['failures']} failures, {total['errors']} errors — **{summary['status']}**.",
        "",
    ]
    markdown_text = "\n".join(markdown)
    md_path = args.report.with_suffix(".md")
    md_path.write_text(markdown_text, encoding="utf-8")
    step_summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if step_summary:
        with Path(step_summary).open("a", encoding="utf-8") as stream:
            stream.write(markdown_text)

    print(markdown_text)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
