"""Prints a Markdown table with line coverage per module from the JaCoCo XML reports."""
import glob
import re

print("| Module | Lines covered |\n|---|---|")
for path in sorted(glob.glob("*/*/build/reports/jacoco/test/jacocoTestReport.xml")):
    with open(path, encoding="utf-8") as file:
        counters = re.findall(r'<counter type="LINE" missed="(\d+)" covered="(\d+)"/>', file.read())
    if counters:
        missed, covered = map(int, counters[-1])
        print(f"| {path.split('/')[1]} | {100 * covered / (missed + covered):.0f}% ({covered}/{missed + covered}) |")
