"""Small HTTP client shared by the test scripts. Reads ports and the admin account from the environment or .env."""
import json
import os
import pathlib
import time
import urllib.error
import urllib.request
import uuid

COURSE, LESSON, QUIZ = ("00000000-0000-0000-0000-00000000000" + n for n in "345")
PASSWORD = "Test-" + uuid.uuid4().hex
PDF = b"%PDF-1.4\n1 0 obj <</Type/Catalog/Pages 2 0 R>> endobj\n2 0 obj <</Type/Pages/Count 0/Kids[]>> endobj\n%%EOF\n"


def setting(name, default=None):
    if os.getenv(name):
        return os.environ[name]
    env = pathlib.Path(__file__).resolve().parent.parent / ".env"
    if env.exists():
        for line in env.read_text().splitlines():
            key, _, value = line.partition("=")
            if key.strip() == name and value:
                return value.strip().strip("'\"")
    return default


BASE = os.getenv("BASE_URL") or "http://127.0.0.1:" + setting("WEB_PORT", "8088")
API = BASE + "/api/v1/"


class Status(AssertionError):
    """Unexpected HTTP status."""


class Client:
    """Calls the API as one user. Without a token it is an anonymous caller."""

    def __init__(self, token=None, user=None):
        self.token, self.user = token, user
        self.id = user["id"] if user else None
        self.correlation = None

    def call(self, method, path, body=None, expect=(200, 201, 204), headers=None, raw=False, retries=10):
        data, all_headers = None, dict(headers or {})
        if isinstance(body, bytes):
            data = body
        elif body is not None:
            data = json.dumps(body).encode()
            all_headers["Content-Type"] = "application/json"
        if self.token:
            all_headers["Authorization"] = "Bearer " + self.token
        url = path if path.startswith("http") else API + path
        request = urllib.request.Request(url, data=data, method=method, headers=all_headers)
        try:
            with urllib.request.urlopen(request, timeout=20) as response:
                status, content, self.correlation = response.status, response.read(), response.headers.get("X-Correlation-ID")
        except urllib.error.HTTPError as error:
            status, content, self.correlation = error.code, error.read(), error.headers.get("X-Correlation-ID")
        expected = expect if isinstance(expect, tuple) else (expect,)
        if status == 429 and 429 not in expected and retries:  # Nginx limits sign-ins per address
            time.sleep(1)
            return self.call(method, path, body, expect, headers, raw, retries - 1)
        if status not in expected:
            raise Status(f"{method} {path}: expected {expect}, got {status}: {content[:300].decode(errors='replace')}")
        self.status = status
        if raw:
            return content
        return json.loads(content) if content else None

    def get(self, path, **kw):
        return self.call("GET", path, **kw)

    def pages(self, path):
        """Yields the items of every page of a list."""
        page = 0
        while items := self.get(f"{path}?size=100&page={page}")["items"]:
            yield from items
            page += 1

    def post(self, path, body=None, **kw):
        return self.call("POST", path, {} if body is None else body, **kw)

    def put(self, path, body=None, **kw):
        return self.call("PUT", path, body, **kw)

    def patch(self, path, body=None, **kw):
        return self.call("PATCH", path, body, **kw)

    def delete(self, path, **kw):
        return self.call("DELETE", path, **kw)

    def upload(self, path, fields, field="files", files=(("lesson.pdf", PDF),), **kw):
        boundary = "Learning" + uuid.uuid4().hex
        parts = [f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode() for k, v in fields.items()]
        for name, content in files:
            parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{field}"; filename="{name}"\r\n'
                         "Content-Type: application/octet-stream\r\n\r\n".encode() + content + b"\r\n")
        parts.append(f"--{boundary}--\r\n".encode())
        return self.call("POST", path, b"".join(parts),
                         headers={"Content-Type": "multipart/form-data; boundary=" + boundary}, **kw)

    def submit(self, quiz, answers, key=None, essays=None, **kw):
        return self.post(f"quizzes/{quiz}/submissions", {"answers": answers, "essays": essays or {}},
                         headers={"Idempotency-Key": key or str(uuid.uuid4())}, **kw)


def login(email, password):
    pair = Client().post("auth/login", {"email": email, "password": password})
    return Client(pair["accessToken"], pair["user"])


def admin():
    return login(setting("ADMIN_EMAIL"), setting("ADMIN_PASSWORD"))


def new_user(role="STUDENT", name="Người dùng kiểm thử", by=None):
    """Registers a student; for another role the admin promotes it and the user logs in again."""
    email = f"test-{uuid.uuid4().hex[:12]}@example.com"
    user = Client().post("auth/register", {"email": email, "password": PASSWORD, "fullName": name}, expect=201)
    if role != "STUDENT":
        (by or admin()).patch(f"users/{user['id']}/role", {"role": role})
    return login(email, PASSWORD)


def new_course(teacher, title="Khóa học kiểm thử", publish=True, lessons=1):
    course = teacher.post("courses", {"title": title}, expect=201)["id"]
    chapter = teacher.post(f"courses/{course}/chapters", {"title": "Chương 1", "position": 0}, expect=201)["id"]
    ids = [teacher.upload(f"chapters/{chapter}/lessons", {"title": f"Bài {n}", "content": "Nội dung", "position": n},
                          expect=201)["id"] for n in range(lessons)]
    if publish:
        assert teacher.post(f"courses/{course}/publish")["status"] == "PUBLISHED"
    return course, chapter, ids


def eventually(action, seconds=30):
    """Other services learn about changes from events, so retry until they catch up."""
    deadline = time.monotonic() + seconds
    while True:
        try:
            result = action()
            if result is not False:
                return result
            error = AssertionError("condition not met in time")
        except AssertionError as failure:
            error = failure
        if time.monotonic() > deadline:
            raise error
        time.sleep(0.5)
