"""Runs named checks and prints one PASS, FAIL or SKIP line for each. Shared by the checklist scripts."""
import sys
import time

COLORS = {"PASS": "\033[32m", "FAIL": "\033[31m", "SKIP": "\033[33m"}


class Missing(Exception):
    """An earlier check did not leave the value that this one needs."""


class Shared:
    """Values that one check leaves for later ones."""

    def __getattr__(self, name):
        raise Missing(name)


class Checklist:
    def __init__(self, file=None):
        self.checks, self.count, self.failed = [], {"PASS": 0, "FAIL": 0, "SKIP": 0}, []
        self.group, self.file, self.started = None, file, time.monotonic()

    def check(self, group, name):
        def add(function):
            self.checks.append((group, name, function))
            return function
        return add

    def say(self, line, color=None):
        print(line.replace(color, COLORS[color] + color + "\033[0m", 1) if color and sys.stdout.isatty() else line, flush=True)
        if self.file:
            print(line, file=self.file, flush=True)

    def report(self, group, name, result, reason=""):
        if group != self.group:
            self.say(f"\n{group}")
            self.group = group
        self.count[result] += 1
        number = sum(self.count.values())
        self.say(f"  {result}  {number:3d}. {name}", result)
        if reason:
            self.say(f"             {reason}")
        if result == "FAIL":
            self.failed.append(f"{number}. {name}")

    def run(self, checks=None):
        for group, name, function in self.checks if checks is None else checks:
            try:
                function()
                self.report(group, name, "PASS")
            except Missing:
                self.report(group, name, "SKIP", "một bước trước đó chưa đạt")
            except Exception as error:  # one broken feature must not hide the others
                self.report(group, name, "FAIL", " ".join(f"{type(error).__name__}: {error}".split())[:300])

    def finish(self, what):
        """Prints the totals and returns the exit code."""
        if self.failed:
            self.say("\nCần xem lại:\n" + "\n".join("  " + name for name in self.failed))
        self.say(f"\nTổng {sum(self.count.values())} {what}: {self.count['PASS']} PASS, {self.count['FAIL']} FAIL,"
                 f" {self.count['SKIP']} SKIP ({time.monotonic() - self.started:.0f} giây)")
        return 0 if self.count["PASS"] and not self.count["FAIL"] and not self.count["SKIP"] else 1
