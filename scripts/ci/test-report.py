#!/usr/bin/env python3
"""Short test report for the GitHub job summary.

Usage: test-report.py <gradle-log> <test-results-dir>

Always writes one line with the test counts. When the build failed it adds the Kotlin compile errors
(also as annotations on file and line) and the failed tests with the start of their stack trace;
if neither explains the failure, the end of the log. Standard library only, never fails the step.
"""
import html
import os
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ANSI = re.compile(r"\x1b\[[0-9;]*[A-Za-z]")
# "e: file:///home/runner/work/x/x/src/main/kotlin/A.kt:12:5 Unresolved reference 'foo'."
KOTLIN_ERROR = re.compile(r"^e: (?:file://)?(.+?\.kts?):(\d+):(\d+) (.*)$")
workspace = os.environ.get("GITHUB_WORKSPACE", os.getcwd()).rstrip("/") + "/"


def cell(s):
    return html.escape(s, quote=False).replace("|", "\\|").replace("\n", " ").strip()


def main():
    log_path, results_dir = sys.argv[1], sys.argv[2]
    failed_build = os.environ.get("BUILD_OUTCOME") == "failure"
    try:
        lines = [ANSI.sub("", l.rstrip("\n")) for l in open(log_path, encoding="utf-8", errors="replace")]
    except OSError:
        lines = []

    total = skipped = 0
    failures = []
    for xml in sorted(Path(results_dir).rglob("TEST-*.xml")):
        suite = ET.parse(xml).getroot()
        total += int(suite.get("tests", 0))
        skipped += int(suite.get("skipped", 0))
        for case in suite.iter("testcase"):
            problem = case.find("failure") if case.find("failure") is not None else case.find("error")
            if problem is not None:
                trace = (problem.text or "").strip()
                message = (problem.get("message") or trace.split("\n", 1)[0]).strip()
                failures.append((case.get("classname", "").rsplit(".", 1)[-1], case.get("name", ""), message, trace))

    out = []
    if total:
        icon = "❌" if failures else "✅"
        out.append(f"{icon} **Tests:** {total - len(failures) - skipped} passed, {len(failures)} failed, {skipped} skipped\n")
    elif failed_build:
        out.append("❌ **No tests ran** – the build stopped before them.\n")

    errors = []
    for l in lines:
        m = KOTLIN_ERROR.match(l)
        if m and m.groups() not in errors:
            errors.append(m.groups())
    if errors:
        out += [f"### Compile errors ({len(errors)})", "", "| File | Line | Error |", "|---|---|---|"]
        for path, line, col, msg in errors[:40]:
            path = path[len(workspace):] if path.startswith(workspace) else path
            out.append(f"| `{path}` | {line} | {cell(msg)} |")
            print(f"::error file={path},line={line},col={col},title=Compile error::{msg}")
        out.append("")

    if failures:
        out += [f"### Failed tests ({len(failures)})", ""]
        for cls, name, message, trace in failures[:30]:
            out.append(f"<details><summary><b>{cls}</b> › {cell(name)} — {cell(message[:200])}</summary>\n")
            out += ["```", *trace.splitlines()[:20], "```", "</details>", ""]
            print(f"::error title=Test failed: {cls}::{name}: {message.splitlines()[0][:300] if message else ''}")
        out.append("Full report: artifact `test-results`.\n")

    if failed_build and not errors and not failures:
        out += ["### End of the build log", "", "```", *lines[-60:], "```", ""]

    with open(os.environ.get("GITHUB_STEP_SUMMARY", "/dev/stdout"), "a", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # the report must never hide the real result
        print(f"::warning title=Test report::Could not build the report: {e}")
