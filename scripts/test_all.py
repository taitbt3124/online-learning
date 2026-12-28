"""Runs every test of the project once and lists all results with PASS or FAIL: python3 scripts/test_all.py [--full]

Needs the running stack with the "logs" profile. The code tests and the browser run in the background while the
API checks go on. "--full" also runs the incident drill, which stops Course Service for about a minute.
The list is saved in build/test-all.txt as well. Exits non-zero when something fails.
"""
import base64
import concurrent.futures
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import urllib.request
import xml.etree.ElementTree as ET

import features
import validation
from checklist import Checklist
from client import BASE, COURSE, Client, eventually, new_user, setting

ROOT = pathlib.Path(__file__).resolve().parent.parent
BROWSER = "mcr.microsoft.com/playwright/python:v1.49.1-noble"
WEB_ROLES = {"student": "Học viên", "late_page": "Chuyển trang nhanh không bị trang cũ ghi đè",
             "instructor": "Giảng viên", "essay_quiz": "Giao, làm và chấm bài tự luận", "admin": "Quản trị"}


def run(*command, seconds=900):
    done = subprocess.run(command, cwd=ROOT, capture_output=True, text=True, timeout=seconds)
    return done.returncode, done.stdout + done.stderr


def code_tests():
    """The clean tasks drop old results, so a build that stops early cannot show them as passed."""
    return run("./gradlew", "cleanTest", "cleanIntegrationTest", "test", "integrationTest", "checkstyleMain",
               "--continue", "--no-build-cache", "--console=plain")


def browser():
    return run("docker", "run", "--rm", "--network", "host", "--env-file", ".env", "-e", "PYTHONDONTWRITEBYTECODE=1",
               "-v", f"{ROOT}:/w:ro", "-w", "/w", BROWSER, "sh", "-c",
               "pip install -q playwright==1.49.1 2>/dev/null && python3 scripts/ui_check.py /tmp/ui")


def tail(text, size=300):
    return " ".join(text.split())[-size:]


def show_code_tests(checklist, code, output):
    checklist.report("Test code", "Biên dịch và kiểm tra quy tắc viết code (Checkstyle)", *(
        ("FAIL", tail(output)) if re.search(r"Task \S+:(compile\S*|checkstyle\S*) FAILED", output) else ("PASS",)))
    shown = 0
    for kind, folder in (("Unit test", "test"), ("Integration test", "integrationTest")):
        for source in sorted(ROOT.glob(f"*/*/src/{folder}/java")):
            module = source.parents[2].name
            if module == "test-support":
                continue
            suites = [ET.parse(path).getroot() for path in source.parents[2].glob(f"build/test-results/{folder}/TEST-*.xml")]
            broken = [f"{case.get('classname').split('.')[-1]}.{case.get('name')}" for suite in suites for case in suite.iter("testcase")
                      if case.find("failure") is not None or case.find("error") is not None]
            total = sum(int(suite.get("tests")) for suite in suites)
            shown += len(broken)
            if not total:
                checklist.report(kind, module, "FAIL", "không có kết quả, test chưa chạy được")
                shown += 1
            else:
                checklist.report(kind, f"{module}: {total - len(broken)}/{total} test đạt", "FAIL" if broken else "PASS", ", ".join(broken)[:400])
    if code and not shown and not checklist.failed:
        checklist.report("Test code", "Gradle", "FAIL", tail(output))


def show_browser(checklist, code, output):
    group = "Giao diện web (trình duyệt tự động)"
    for name, label in WEB_ROLES.items():
        passed = re.search(rf"^PASS {name}$", output, re.M)
        reason = re.search(rf"^FAIL {name} (.*)", output, re.M)
        checklist.report(group, label, "PASS" if passed else "FAIL", "" if passed else reason.group(1) if reason else tail(output))
    clean = "No script errors or failed requests." in output
    checklist.report(group, "Không có lỗi JavaScript hoặc request lỗi", "PASS" if clean else "FAIL",
                     "" if clean else tail(output.rpartition("PASS")[2] or output))


def script(name, *lines):
    """Runs one of the other scripts and returns its output; its last lines explain a failure."""
    def action():
        code, output = run(*(("bash",) if name.endswith(".sh") else ("python3",)), "scripts/" + name, *lines)
        assert code == 0, tail(output)
        return output
    return action


def show_business_cases(checklist):
    group, output = "Quy tắc nghiệp vụ", run("python3", "scripts/business_cases.py")[1]
    cases = re.findall(r"^TC\d+ PASS - (.*)", output, re.M)
    for name in cases:
        checklist.report(group, name, "PASS")
    if "All business cases passed." not in output:
        checklist.report(group, f"Quy tắc thứ {len(cases) + 1} trở đi", "FAIL", tail(output))


def fetch(port_name, default, path, user=None, password=None):
    request = urllib.request.Request(f"http://127.0.0.1:{setting(port_name, default)}/{path}")
    if user:
        request.add_header("Authorization", "Basic " + base64.b64encode(f"{user}:{password}".encode()).decode())
    with urllib.request.urlopen(request, timeout=10) as response:
        return json.loads(response.read())


def targets():
    active = fetch("PROMETHEUS_PORT", "9090", "api/v1/targets")["data"]["activeTargets"]
    down = [t["labels"]["instance"] for t in active if t["health"] != "up"]
    assert active and not down, f"không lấy được số liệu: {down}"


def alert_rules():
    names = [r["name"] for g in fetch("PROMETHEUS_PORT", "9090", "api/v1/rules")["data"]["groups"] for r in g["rules"]]
    assert "ServiceDown" in names and "HighErrorRate" in names, f"chỉ có {names}"


def dashboards():
    found = fetch("GRAFANA_PORT", "3000", "api/search?type=dash-db", setting("GRAFANA_ADMIN_USER", "admin"), setting("GRAFANA_ADMIN_PASSWORD"))
    assert len([d for d in found if d["title"].startswith("Online Learning")]) == 2, [d["title"] for d in found]


def queues():
    found = fetch("RABBIT_UI_PORT", "15672", "api/queues", setting("RABBIT_USER", "learning"), setting("RABBIT_PASSWORD"))
    main = [q for q in found if q["name"].endswith(".events")]
    idle = [q["name"] for q in main if not q.get("consumers")]
    assert main and not idle, f"không có service nhận: {idle}"


def kibana():
    state = fetch("KIBANA_PORT", "5601", "api/status")["status"]["overall"]["state"]
    assert state == "green", state


def trace():
    student = new_user()
    student.post("enrollments", {"courseId": COURSE}, expect=201)
    wanted = {"gateway", *(name + "-service" for name in ("enrollment", "course", "progress", "assessment", "notification"))}
    query = json.dumps({"size": 100, "_source": False, "fields": ["service.name"], "query": {"term": {"correlationId": student.correlation}}})

    def complete():
        code, output = run("docker", "compose", "exec", "-T", "elasticsearch", "curl", "-fsS", "-H", "content-type: application/json",
                           "http://127.0.0.1:9200/learning-logs-*/_search", "-d", query)
        assert code == 0, "Elasticsearch không trả lời: " + tail(output, 150)
        missing = wanted - set(re.findall(r'"service\.name":\["([^"]+)"', output))
        assert not missing, f"thiếu log của {sorted(missing)}"
    eventually(complete)


def web_page():
    assert b"<html" in Client().get(BASE + "/", raw=True).lower()


def main():
    os.chdir(ROOT)
    (ROOT / "build").mkdir(exist_ok=True)
    with open(ROOT / "build/test-all.txt", "w", encoding="utf-8") as file, concurrent.futures.ThreadPoolExecutor(2) as pool:
        checklist = Checklist(file)
        code, web = pool.submit(code_tests), pool.submit(browser) if shutil.which("docker") else None
        checklist.run([("Tính năng: " + group, name, function) for group, name, function in features.LIST.checks])
        checklist.run(validation.LIST.checks)
        show_business_cases(checklist)
        checklist.run([
            ("Phân quyền", "129 phép thử truy cập sai vai trò, sai chủ, chưa đăng nhập", script("authz_cases.py")),
            ("Luồng đầy đủ", "Từ tạo khóa đến chấm bài, qua cả sáu service", script("extended_flow.py")),
            ("Luồng đầy đủ", "Kiểm tra nhanh sau triển khai (smoke test)", script("smoke.py")),
            ("Giám sát và log", "Gateway trả trang web", web_page),
            ("Giám sát và log", "Prometheus thu số liệu từ mọi nguồn", targets),
            ("Giám sát và log", "Prometheus có luật cảnh báo", alert_rules),
            ("Giám sát và log", "Grafana có hai dashboard", dashboards),
            ("Giám sát và log", "RabbitMQ: mọi hàng đợi có service nhận", queues),
            ("Giám sát và log", "Kibana hoạt động", kibana),
            ("Giám sát và log", "Tìm log theo Correlation ID qua gateway và năm service", trace),
            ("Độ tin cậy", "Bất đồng bộ, retry và tự động bù trừ", script("compensation_demo.py"))])
        if web:
            show_browser(checklist, *web.result())
        print("\nĐang chờ test code chạy xong...", flush=True) if not code.done() else None
        show_code_tests(checklist, *code.result())
        if "--full" in sys.argv[1:]:  # last: nothing else may need Course Service meanwhile
            checklist.run([("Độ tin cậy", "Course ngừng: trả 503, bật cảnh báo, khôi phục", script("chaos.sh"))])
        return checklist.finish("mục kiểm tra")


if __name__ == "__main__":
    sys.exit(main())
