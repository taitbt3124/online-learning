"""Drives the web UI in headless Chromium as student, instructor and admin. Fails on script errors or 4xx/5xx answers.

  docker run --rm --network host --env-file .env -v "$PWD:/w" -w /w mcr.microsoft.com/playwright/python:v1.49.1-noble \\
    sh -c 'pip install -q playwright==1.49.1 && python3 scripts/ui_check.py OUTPUT_FOLDER'
"""
import os
import sys
import time
import uuid

from playwright.sync_api import expect, sync_playwright

base = f"http://127.0.0.1:{os.environ.get('WEB_PORT', '8088')}"
out = sys.argv[1] if len(sys.argv) > 1 else "build/ui"
os.makedirs(out, exist_ok=True)
demo = os.environ.get("DEMO_USERS_PASSWORD", "")
problems = []


def session(browser, role):
    page = browser.new_context(viewport={"width": 1280, "height": 860}).new_page()
    page.on("pageerror", lambda error: problems.append(f"{role}: {error}"))
    page.on("console", lambda message: message.type == "error" and problems.append(f"{role}: console {message.text}"))
    page.on("response", lambda answer: answer.status >= 400 and problems.append(f"{role}: {answer.status} {answer.url}"))
    page.on("dialog", lambda dialog: dialog.accept())
    page.goto(base)
    return page


def go(page, route):
    page.goto(f"{base}/#{route}")
    loaded(page)


def loaded(page):
    page.wait_for_timeout(150)  # the hashchange handler has to start first
    expect(page.locator("main")).not_to_contain_text("Đang tải…")
    expect(page.locator("main h1, main h2, main form").first).to_be_visible()


def login(page, email, password):
    go(page, "login")
    page.fill("input[name=email]", email)
    page.fill("input[name=password]", password)
    page.click("main form button")
    expect(page.locator("#navigation a").nth(2)).to_be_visible()


def visit_menu(page, role):
    for href in page.eval_on_selector_all("#navigation a", "links => links.map(a => a.getAttribute('href'))"):
        go(page, href.lstrip("#"))
        assert len(page.inner_text("main").strip()) > 20, f"{role}: {href} is empty"
        page.screenshot(path=f"{out}/{role}-{href.strip('#').replace('/', '-')}.png")
        print(f"  {role} {href}")


def student(browser):
    page = session(browser, "student")
    email = f"ui-{uuid.uuid4().hex[:8]}@example.com"
    go(page, "register")
    page.fill("input[name=fullName]", "Học viên giao diện")
    page.fill("input[name=email]", email)
    page.fill("input[name=password]", "mat-khau-thu-1")
    page.click("main form button")
    expect(page.locator("#navigation a").nth(2)).to_be_visible()
    course = "00000000-0000-0000-0000-000000000003"
    go(page, f"course/{course}")
    page.click("[data-action=enroll]")
    expect(page.locator("[data-action=enroll]")).to_have_count(0)
    time.sleep(1)
    go(page, f"learn/{course}")
    page.locator("[data-action=material]").first.click()
    with page.expect_popup() as popup:
        page.locator("main a[target=_blank]").first.click()
    popup.value.close()
    page.locator("[data-action=complete]").first.click()
    expect(page.locator("[data-action=complete]")).to_have_count(0)
    go(page, "quiz/00000000-0000-0000-0000-000000000005")
    page.locator("main input[type=radio]").first.check()
    page.click("main form button")
    expect(page.locator("#quiz-result")).not_to_be_empty()
    page.screenshot(path=f"{out}/student-quiz.png")
    time.sleep(1)
    visit_menu(page, "student")
    page.click("#logout")
    expect(page.locator("input[name=email]")).to_be_visible()
    expect(page.locator("#logout")).to_be_hidden()


def instructor(browser):
    page = session(browser, "instructor")
    login(page, "instructor@demo.local", demo)
    go(page, "create-course")
    page.fill("input[name=title]", "Khóa tạo từ giao diện")
    page.click("main form button")
    page.fill("#add-chapter input[name=title]", "Chương 1")
    page.click("#add-chapter button")
    page.fill("#add-lesson input[name=title]", "Bài 1")
    if page.locator("#add-lesson textarea").count():
        page.fill("#add-lesson textarea", "Nội dung bài học")
    page.set_input_files("#add-lesson input[type=file]", {"name": "bai-1.pdf", "mimeType": "application/pdf", "buffer": b"%PDF-1.4\n%%EOF\n"})
    page.click("#add-lesson button")
    expect(page.locator("[data-action=delete-lesson]")).to_have_count(1)
    page.screenshot(path=f"{out}/instructor-edit.png")
    page.click("[data-action=publish]")
    loaded(page)
    visit_menu(page, "instructor")


def admin(browser):
    page = session(browser, "admin")
    login(page, os.environ["ADMIN_EMAIL"], os.environ["ADMIN_PASSWORD"])
    visit_menu(page, "admin")


failed = False
with sync_playwright() as playwright:
    chromium = playwright.chromium.launch()
    for flow in (student, instructor, admin):
        try:
            flow(chromium)
            print("PASS", flow.__name__)
        except Exception as error:  # report every role, then fail
            failed = True
            print("FAIL", flow.__name__, str(error)[:600])
print("\n".join(problems) or "No script errors or failed requests.")
sys.exit(1 if failed or problems else 0)
