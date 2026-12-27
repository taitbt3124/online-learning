"""Prints a Markdown table with the test results per module and suite from the JUnit XML files.

python3 scripts/test_report.py [FOLDER]   (default: the current folder)
"""
import collections
import pathlib
import sys
import xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
rows = collections.defaultdict(lambda: [0, 0, 0, 0.0])
for path in root.glob("*/*/build/test-results/*/TEST-*.xml"):
    suite = ET.parse(path).getroot()
    module, kind = path.relative_to(root).parts[1], path.parent.name
    row = rows[module, "Integration" if kind == "integrationTest" else "Unit"]
    row[0] += int(suite.get("tests"))
    row[1] += int(suite.get("failures")) + int(suite.get("errors"))
    row[2] += int(suite.get("skipped"))
    row[3] += float(suite.get("time"))

print("| Module | Suite | Tests | Failed | Skipped | Seconds |\n|---|---|---|---|---|---|")
for (module, kind), row in sorted(rows.items()):
    print(f"| {module} | {kind} | {row[0]} | {row[1]} | {row[2]} | {row[3]:.1f} |")
total = [sum(row[i] for row in rows.values()) for i in range(4)]
print(f"| **Total** | | **{total[0]}** | **{total[1]}** | **{total[2]}** | **{total[3]:.1f}** |")
