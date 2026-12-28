const view = document.querySelector('#view');
const nav = document.querySelector('#navigation');
const identity = document.querySelector('#identity');
const logoutButton = document.querySelector('#logout');
let current = null, renderVersion = 0, pendingMessage = '';
const escapeHtml = value => String(value ?? '').replace(/[&<>"']/g, c => ({
  '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'
}[c]));
const e = escapeHtml;
const link = (path, text, cls = 'button') => `<a class="${cls}" href="#${e(path)}">${e(text)}</a>`;
const empty = text => `<p class="empty">${e(text)}</p>`;
const heading = (title, subtitle = '') => `<div class="page-heading"><span class="eyebrow">ONLINE LEARNING</span><h1>${e(title)}</h1><p>${e(subtitle)}</p></div>`;
const card = html => `<section class="card">${html}</section>`;
const icons = {
  home:'<path d="m3 10 9-7 9 7v10H5V10"/><path d="M9 20v-7h6v7"/>',
  courses:'<path d="M4 5h7a3 3 0 0 1 3 3v12a4 4 0 0 0-4-2H4z"/><path d="M14 8a3 3 0 0 1 3-3h3v13h-3a4 4 0 0 0-3 2"/>',
  enrollments:'<rect x="4" y="5" width="16" height="15" rx="3"/><path d="M8 3v4m8-4v4M8 12l3 3 5-5"/>',
  progress:'<path d="M4 19h16M7 16v-4m5 4V7m5 9V4"/>',
  results:'<rect x="5" y="4" width="14" height="17" rx="2"/><path d="M8 9h8m-8 4h5m-5 4h7"/>',
  notifications:'<path d="M18 9a6 6 0 0 0-12 0c0 6-2 7-3 8h18c-1-1-3-2-3-8Zm-8 11a2 2 0 0 0 4 0"/>',
  teaching:'<rect x="4" y="4" width="16" height="12" rx="2"/><path d="M8 20l3-4m5 4-3-4M8 9h8"/>',
  'create-course':'<path d="M5 5h11v15H5zM8 9h5m-5 4h3m7-5v8m-4-4h8"/>',
  'create-quiz':'<path d="M8 5h10v15H6V7a2 2 0 0 1 2-2Zm2-2h5v4h-5zM9 12l2 2 4-4"/>',
  profile:'<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
  'create-profile':'<circle cx="9" cy="8" r="4"/><path d="M2 20a7 7 0 0 1 12-5m5-5v8m-4-4h8"/>',
  arrow:'<path d="M5 12h14m-6-6 6 6-6 6"/>'
};
const icon = name => `<svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${icons[name] || icons.courses}</svg>`;
const hero = (label, title, description, actions = '') => `<section class="hero">
  <div class="hero-copy"><span class="hero-label"><i></i>${e(label)}</span><h1>${e(title)}</h1><p>${e(description)}</p>
  ${actions ? `<div class="actions">${actions}</div>` : ''}</div>
  <img class="hero-art" src="/learning-art.svg" alt="" aria-hidden="true">
</section>`;
const go = (path, message = '') => {
  pendingMessage = message;
  if (location.hash === '#' + path) render(); else location.hash = path;
};
async function refreshWith(message) { pendingMessage = message; await render(); }
// Tokens live in sessionStorage: closing the tab ends the session on this device.
const session = {
  read() { try { return JSON.parse(sessionStorage.getItem('session')) || null; } catch { return null; } },
  save(pair) { sessionStorage.setItem('session', JSON.stringify(pair)); current = pair.user; },
  clear() { sessionStorage.removeItem('session'); current = null; }
};
let refreshing = null;
// Several requests can fail at once when the token expires; they share one refresh because it is single-use.
function refreshSession() {
  refreshing ??= (async () => {
    const response = await fetch('/api/v1/auth/refresh', {method:'POST', headers:{'Content-Type':'application/json'},
      body:JSON.stringify({refreshToken:session.read()?.refreshToken})});
    if (response.ok) session.save(await response.json());
    else if (response.status === 401 || response.status === 400) session.clear();
    return response.ok;
  })().catch(() => false).finally(() => { refreshing = null; });
  return refreshing;
}
const errors = {400:'Dữ liệu nhập chưa hợp lệ.',401:'Vui lòng đăng nhập lại.',403:'Bạn không có quyền thực hiện.',404:'Không tìm thấy dữ liệu.',
  409:'Dữ liệu đang xung đột.',413:'Tệp vượt quá dung lượng cho phép.',429:'Thao tác quá nhanh, vui lòng thử lại sau.',503:'Dịch vụ tạm thời chưa sẵn sàng.'};
const never = () => new Promise(() => {});
async function api(path, body, method, headers = {}, retried = false) {
  // A page reads its data before it draws. Once another page has opened, the late answer is dropped, so the old page never draws.
  const version = renderVersion, reading = !method && (body === undefined || path === 'users/lookup');
  const outdated = () => reading && version !== renderVersion;
  const token = path.startsWith('auth/') ? null : session.read()?.accessToken;
  const form = body instanceof FormData;
  let response;
  try { response = await fetch('/api/v1/' + path, {
    method: method || (body === undefined ? 'GET' : 'POST'),
    headers: { ...(body === undefined || form ? {} : {'Content-Type':'application/json'}), ...(token ? {Authorization:'Bearer ' + token} : {}), ...headers },
    body: body === undefined ? undefined : form ? body : JSON.stringify(body)
  }); } catch { throw Error('Mất kết nối. Vui lòng kiểm tra kết nối và thử lại.'); }
  if (response.status === 401 && token) {
    if (!retried && await refreshSession()) return outdated() ? never() : api(path, body, method, headers, true);
    if (!session.read()) go('login','Phiên đăng nhập đã hết hạn.');
  }
  const raw = await response.text();
  if (outdated()) return never();
  let data = null;
  try { data = raw ? JSON.parse(raw) : null; } catch { /* Non-JSON response */ }
  if (!response.ok) {
    const error = Error(data?.detail || errors[response.status] || `Không thể xử lý yêu cầu (${response.status})`);
    error.status = response.status;
    throw error;
  }
  return data;
}
// Follows pages up to a limit, for screens that need the whole list.
async function all(path, limit = 1000) {
  const items = [];
  for (let page = 0; items.length < limit; page++) {
    const data = await api(path + (path.includes('?') ? '&' : '?') + 'size=100&page=' + page);
    items.push(...data.items);
    if (!data.items.length || items.length >= data.total) break;
  }
  return items;
}
async function names(ids) {
  const unique = [...new Set(ids)].slice(0,200);
  const rows = unique.length ? await api('users/lookup',{ids:unique}) : [];
  return id => rows.find(u => u.id === id)?.fullName || id;
}
function notice(message, error = false) {
  let box = document.querySelector('#feedback');
  if (!box) { box = document.createElement('div'); box.id = 'feedback'; document.body.append(box); }
  box.className = 'message' + (error ? ' error' : '');
  box.setAttribute('role', error ? 'alert' : 'status');
  box.textContent = message;
  clearTimeout(notice.timer);
  notice.timer = setTimeout(() => box.remove(), error ? 8000 : 5000);
}
function bindSubmit(form, handler) {
  form.addEventListener('input', event => {
    const input = event.target;
    if (input.matches('input[required],textarea[required]')) {
      input.setCustomValidity(input.value && !input.value.trim() ? 'Không được chỉ nhập khoảng trắng.' : '');
    }
  });
  form.onsubmit = async event => {
    event.preventDefault();
    if (form.dataset.busy) return;
    for (const input of form.querySelectorAll('input[required],textarea[required]')) {
      input.setCustomValidity(!input.value.trim() ? 'Vui lòng nhập nội dung.' : '');
      if (!input.reportValidity()) return;
    }
    form.dataset.busy = 'true';
    const buttons = [...form.querySelectorAll('button:not([type="button"])')];
    buttons.forEach(b => b.disabled = true);
    try { await handler(event); } catch (err) { notice(err.message,true); }
    finally { delete form.dataset.busy; if (!form.dataset.submitted) buttons.forEach(b => b.disabled = false); }
  };
}
const roleNames = {STUDENT:'Học viên',INSTRUCTOR:'Giảng viên',ADMIN:'Quản trị viên'};
const menus = {
  STUDENT:[['home','Tổng quan'],['courses','Khám phá khóa học'],['enrollments','Khóa của tôi'],['progress','Tiến độ học'],['results','Kết quả kiểm tra'],['notifications','Thông báo']],
  INSTRUCTOR:[['home','Tổng quan'],['teaching','Khóa tôi dạy'],['create-course','Tạo khóa học'],['create-quiz','Tạo bài kiểm tra'],['grading','Chấm bài'],['statistics','Thống kê'],['notifications','Thông báo']],
  ADMIN:[['home','Tổng quan'],['users','Người dùng'],['all-courses','Tất cả khóa học'],['grading','Chấm bài'],['statistics','Thống kê hệ thống']]
};
const shared = ['course','learn','submission','profile'];
const allowed = {
  STUDENT:[...menus.STUDENT.map(m => m[0]),...shared,'quiz'],
  INSTRUCTOR:[...menus.INSTRUCTOR.map(m => m[0]),...shared,'edit','grade'],
  ADMIN:[...menus.ADMIN.map(m => m[0]),...shared,'grade']
};
const statusNames = {DRAFT:'Bản nháp',PUBLISHED:'Đã xuất bản',ACTIVE:'Đang học',COMPLETED:'Đã hoàn thành',CANCELLED:'Đã hủy',PENDING_GRADING:'Chờ chấm',GRADED:'Đã chấm'};
const tag = status => `<span class="tag">${e(statusNames[status] || status)}</span>`;
function menu(path) {
  nav.innerHTML = (menus[current?.role] || [['login','Đăng nhập'],['register','Đăng ký']]).map(([id,label]) =>
    `<a href="#${id}" class="${path === id ? 'active' : ''}" ${path === id ? 'aria-current="page"' : ''}>${icon(icons[id] ? id : 'profile')}<span>${label}</span></a>`).join('');
  const name = current?.fullName || 'Đăng nhập';
  identity.href = current ? '#profile' : '#login';
  logoutButton.hidden = !current;
  identity.innerHTML = `<span class="avatar">${e(name.trim().charAt(0).toUpperCase())}</span>
    <span class="identity-text"><strong>${e(name)}</strong><small>${e(roleNames[current?.role] || 'Khách')}</small></span>`;
}
function login() {
  view.innerHTML = heading('Đăng nhập','Dùng email và mật khẩu của bạn.') +
    card(`<form><label>Email<input name="email" type="email" autocomplete="username" required></label>
    <label>Mật khẩu<input name="password" type="password" autocomplete="current-password" required></label>
    <button>Đăng nhập</button></form><p>Chưa có tài khoản? ${link('register','Đăng ký','')}</p>`);
  bindSubmit(view.querySelector('form'), async event => {
    const f = new FormData(event.target);
    session.save(await api('auth/login',{email:f.get('email'),password:f.get('password')}));
    go('home','Đăng nhập thành công.');
  });
}
function register() {
  view.innerHTML = heading('Đăng ký học viên','Quản trị viên cấp quyền giảng viên sau khi đăng ký.') +
    card(`<form><label>Họ tên<input name="fullName" autocomplete="name" required maxlength="120"></label>
    <label>Email<input name="email" type="email" autocomplete="username" required maxlength="254"></label>
    <label>Mật khẩu (từ 8 ký tự)<input name="password" type="password" autocomplete="new-password" required minlength="8" maxlength="72"></label>
    <button>Tạo tài khoản</button></form><p>Đã có tài khoản? ${link('login','Đăng nhập','')}</p>`);
  bindSubmit(view.querySelector('form'), async event => {
    const f = Object.fromEntries(new FormData(event.target));
    await api('auth/register',f);
    session.save(await api('auth/login',{email:f.email,password:f.password}));
    go('home','Đã tạo tài khoản.');
  });
}
function courseCards(courses) {
  return courses.length ? `<div class="grid course-grid">${courses.map(c =>
    `<article class="card course-card"><div class="course-cover">${icon('courses')}<span>KHÓA HỌC</span></div>
    <div class="course-body">${tag(c.status)}<h2>${e(c.title)}</h2><p>Giảng viên · ${e(c.instructorName || 'Chưa rõ')}</p>
    <div class="card-footer">${link('course/' + c.id,'Xem khóa học','button secondary')}</div></div></article>`
  ).join('')}</div>` : empty('Chưa có khóa học.');
}
const descriptions = {
  courses:'Xem nội dung và ghi danh.',enrollments:'Mở các khóa đã ghi danh.',progress:'Xem số bài đã hoàn thành.',results:'Xem các bài đã nộp.',
  notifications:'Theo dõi hoạt động học tập.',teaching:'Quản lý nội dung khóa học.','create-course':'Bắt đầu một bản nháp mới.',
  'create-quiz':'Trắc nghiệm và tự luận.',grading:'Bài tự luận đang chờ chấm.',statistics:'Số liệu lớp học và điểm.',
  users:'Phân quyền và khóa tài khoản.','all-courses':'Gồm cả bản nháp.'
};
function home() {
  const items = menus[current.role].filter(([id]) => id !== 'home');
  view.innerHTML = hero('KHÔNG GIAN ' + roleNames[current.role].toUpperCase(),'Xin chào, ' + current.fullName,
    'Khám phá khóa học, theo dõi tiến độ và quản lý nội dung trong cùng một không gian.',
    link(items[0][0],items[0][1],'button hero-button')) +
    '<div class="grid">' + items.map(([id,title]) => card('<div class="tile-icon">' + icon(icons[id] ? id : 'profile') + '</div><h2>' + e(title) +
      '</h2><p>' + e(descriptions[id]) + '</p>' + link(id,'Mở màn hình','button text-button'))).join('') + '</div>';
}
async function catalog() {
  view.innerHTML = heading('Khám phá khóa học','Xem từng khóa để đọc thông tin và ghi danh.') + courseCards(await all('courses'));
}
async function allCourses() {
  view.innerHTML = heading('Tất cả khóa học','Mọi khóa trong hệ thống, gồm cả bản nháp.') + courseCards(await all('courses/all'));
}
async function courseView(id) {
  const student = current.role === 'STUDENT';
  const {course:c, chapters, lessons} = await api('courses/' + id);
  const enrollment = student ? (await api('enrollments/me')).find(r => r.courseId === id && r.status !== 'CANCELLED') : null;
  const canOpen = student ? !!enrollment : current.role === 'ADMIN' || c.instructorId === current.id;
  const quizzes = canOpen && c.status === 'PUBLISHED' ? await api('quizzes?courseId=' + id) : null;
  const titles = rows => rows.map(l => `<p>• ${e(l.title)}</p>`).join('');
  view.innerHTML = heading(c.title, 'Giảng viên · ' + (c.instructorName || 'Chưa rõ')) +
    card(`${tag(c.status)}${c.description ? `<p class="content">${e(c.description)}</p>` : ''}<h2>Nội dung khóa</h2>` +
      chapters.map(ch => `<div class="row"><strong>${e(ch.title)}</strong>${titles(lessons.filter(l => l.chapterId === ch.id))}</div>`).join('') +
      titles(lessons.filter(l => !l.chapterId)) +
      `<div class="actions">${student && !enrollment ? `<button data-action="enroll" data-id="${e(id)}">Ghi danh</button>` : ''}
      ${canOpen ? link('learn/' + id,'Vào bài học','button secondary') : ''}</div>`) +
    card('<h2>Bài kiểm tra</h2>' + (quizzes === null ? empty('Ghi danh để xem bài kiểm tra.') : quizzes.length ? quizzes.map(q =>
      `<div class="row">${student ? link('quiz/' + q.id,q.title,'') : e(q.title)} · ${q.questionCount} câu</div>`).join('') : empty('Chưa có bài kiểm tra.')));
}
async function enrollments() {
  const [rows, courses] = await Promise.all([api('enrollments/me'),all('courses')]);
  view.innerHTML = heading('Khóa của tôi','Chọn khóa để tiếp tục học.') + (rows.length ?
    rows.map(r => card(`${tag(r.status)}<h2>${e(courses.find(c => c.id === r.courseId)?.title || r.courseId)}</h2>
    <div class="actions">${r.status !== 'CANCELLED' ? link('learn/' + r.courseId,'Mở bài học') : link('course/' + r.courseId,'Xem khóa')}
    ${r.status === 'ACTIVE' ? `<button class="secondary" data-action="cancel" data-id="${e(r.id)}">Hủy ghi danh</button>` : ''}</div>`)).join('')
    : card(empty('Bạn chưa ghi danh khóa nào.') + link('courses','Khám phá khóa học')));
}
async function learn(id) {
  const student = current.role === 'STUDENT';
  const [outline, progress] = await Promise.all([api('courses/' + id),student ? api('progress/courses/' + id) : null]);
  const lessons = await Promise.all(outline.lessons.map(l => api('lessons/' + l.id)));
  const done = new Set(progress?.completedLessonIds);
  view.innerHTML = heading(outline.course.title,'Bài học') + (lessons.length ? lessons.map(l => card(
    `${student ? `<span class="tag">${done.has(l.id) ? 'Đã hoàn thành' : 'Chưa hoàn thành'}</span>` : ''}<h2>${e(l.title)}</h2>
    <p class="content">${e(l.content)}</p>${l.materials.map(m =>
      `<div class="row">${e(m.name)} · ${(m.size / 1048576).toFixed(1)} MB <button class="secondary" data-action="material" data-id="${e(m.id)}" data-format="${e(m.format)}">Mở tài liệu</button><div></div></div>`).join('')}
    ${student && !done.has(l.id) ? `<div class="actions"><button data-action="complete" data-id="${e(l.id)}">Hoàn thành bài</button></div>` : ''}`
  )).join('') : empty('Chưa có bài học.')) + link('course/' + id,'Xem bài kiểm tra','button secondary');
}
async function progress() {
  const [rows, courses] = await Promise.all([api('enrollments/me'),all('courses')]);
  const summaries = await Promise.all(rows.filter(r => r.status !== 'CANCELLED').map(r => api('progress/courses/' + r.courseId)));
  view.innerHTML = heading('Tiến độ học','Theo dõi mức hoàn thành theo từng khóa.') +
    (summaries.length ? summaries.map(s => card(`<h2>${e(courses.find(c => c.id === s.courseId)?.title || s.courseId)}</h2>
    <p>${s.completed}/${s.total} bài · ${s.percent.toFixed(0)}%</p><progress max="100" value="${s.percent}"></progress>
    <div class="actions">${link('learn/' + s.courseId,'Tiếp tục học','button secondary')}</div>`)).join('') : empty('Chưa có tiến độ.'));
}
const when = value => new Date(value).toLocaleString('vi-VN');
async function results() {
  const rows = await api('submissions/me');
  view.innerHTML = heading('Kết quả kiểm tra','Các bài đã nộp, mới nhất trước.') +
    (rows.length ? rows.map(r => card(`${tag(r.status)}<h2>${r.score === null ? 'Chờ chấm tự luận' : e(r.score) + ' điểm'}</h2><p>Nộp lúc ${e(when(r.submittedAt))}</p>
      <div class="actions">${link('submission/' + r.id,'Xem bài tự luận và nhận xét','button text-button')}</div>`)).join('') : empty('Chưa có kết quả.'));
}
async function submission(id, grading = false) {
  const {submission:s, essays} = await api('submissions/' + id);
  const score = s.score === null ? 'Chưa có điểm' : s.score + ' điểm';
  const [name, quiz] = grading ? await Promise.all([names([s.studentId]),api('quizzes/' + s.quizId)]) : [];
  view.innerHTML = heading(grading ? 'Chấm bài tự luận' : 'Bài tự luận và nhận xét',
    grading ? `${name(s.studentId)} · ${quiz.title} · ${score}` : score) +
    (!essays.length ? empty('Bài nộp không có câu tự luận.') : grading ? card(`<form>${essays.map((q,i) => `<fieldset><legend>${e(q.question)}</legend>
      <p class="content">${e(q.answer)}</p><label>Điểm (0–100)<input name="score${i}" type="number" min="0" max="100" value="${q.score ?? ''}" required></label>
      <label>Nhận xét<textarea name="feedback${i}" required maxlength="2000">${e(q.feedback)}</textarea></label></fieldset>`).join('')}<button>Lưu điểm</button></form>`) :
      essays.map(q => card(`<h2>${e(q.question)}</h2><p class="content">${e(q.answer)}</p>
        ${q.score === null ? empty('Đang chờ chấm.') : `<p>Điểm: ${q.score}/100</p><p>Nhận xét: ${e(q.feedback)}</p>`}`)).join(''));
  const form = view.querySelector('form');
  if (form) bindSubmit(form, async () => {
    const f = new FormData(form);
    await api('submissions/' + id + '/grade',{grades:essays.map((q,i) => ({questionId:q.questionId,score:Number(f.get('score' + i)),feedback:f.get('feedback' + i)}))},'PUT');
    go('grading','Đã lưu điểm và nhận xét.');
  });
}
const myCourses = async () => (current.role === 'ADMIN' ? await all('courses/all') : await api('courses/mine')).filter(c => c.status === 'PUBLISHED');
async function grading() {
  const quizzes = (await Promise.all((await myCourses()).map(c => api('quizzes?courseId=' + c.id)))).flat();
  const rows = (await Promise.all(quizzes.map(async q => (await all('quizzes/' + q.id + '/submissions?status=PENDING_GRADING')).map(s => ({...s,title:q.title}))))).flat();
  const name = await names(rows.map(r => r.studentId));
  view.innerHTML = heading('Chấm bài','Các bài nộp có câu tự luận đang chờ chấm.') + (rows.length ?
    rows.map(r => card(`<h2>${e(name(r.studentId))}</h2><p>${e(r.title)} · nộp lúc ${e(when(r.submittedAt))}</p>${link('grade/' + r.id,'Chấm bài','button secondary')}`)).join('')
    : empty('Không có bài chờ chấm.'));
}
const stat = (label, value) => `<div class="stat"><div><small>${e(label)}</small><strong>${e(value)}</strong></div></div>`;
async function statistics(id) {
  const admin = current.role === 'ADMIN';
  const [totals, courses, accounts] = await Promise.all([api('courses/stats'),myCourses(),admin ? api('users/stats') : null]);
  view.innerHTML = heading(admin ? 'Thống kê hệ thống' : 'Thống kê lớp học') +
    `<div class="stats">${stat('Khóa học',totals.courses)}${stat('Đã xuất bản',totals.published)}${stat('Bài học',totals.lessons)}
    ${accounts ? Object.entries(accounts.byRole).map(([role,count]) => stat(roleNames[role] || role,count)).join('') : ''}</div>` +
    card(`<label>Chọn lớp<select id="stats-course"><option value="">Chọn khóa học</option>
      ${courses.map(c => `<option value="${e(c.id)}" ${c.id === id ? 'selected' : ''}>${e(c.title)}</option>`).join('')}</select></label>`);
  view.querySelector('#stats-course').onchange = event => go(event.target.value ? 'statistics/' + event.target.value : 'statistics');
  if (!id) return;
  const [counts, report, quizzes] = await Promise.all([api('enrollments/courses/' + id + '/stats'),api('progress/courses/' + id + '/report'),api('quizzes?courseId=' + id)]);
  const [name, scores] = await Promise.all([names(report.learners.map(l => l.studentId)),Promise.all(quizzes.map(q => api('quizzes/' + q.id + '/stats')))]);
  view.insertAdjacentHTML('beforeend',card(`<h2>Tiến độ lớp</h2><p>${counts.active} đang học · ${counts.completed} hoàn thành · ${counts.cancelled} đã hủy · trung bình ${report.averagePercent.toFixed(0)}%</p>
    ${report.learners.map(l => `<div class="row"><strong>${e(name(l.studentId))}</strong><p>${l.completed}/${report.totalLessons} bài, ${l.percent.toFixed(0)}%</p>
      <progress max="100" value="${l.percent}"></progress></div>`).join('') || empty('Lớp chưa có học viên.')}`) +
    card(`<h2>Điểm kiểm tra</h2>${quizzes.map((q,i) => `<div class="row"><strong>${e(q.title)}</strong><p>${scores[i].submissions} bài nộp · ${scores[i].pending} chờ chấm ·
      ${scores[i].average === null ? 'chưa có điểm' : `trung bình ${scores[i].average.toFixed(1)} (thấp nhất ${scores[i].lowest}, cao nhất ${scores[i].highest})`}</p></div>`).join('') || empty('Chưa có bài kiểm tra.')}`));
}
async function notifications() {
  const rows = (await api('notifications/me?size=100')).items;
  view.innerHTML = heading('Thông báo','Mới nhất trước.') +
    (rows.length ? rows.map(n => card(`<span class="tag">${n.read ? 'Đã đọc' : 'Chưa đọc'}</span><p>${e(n.message)}</p><p class="muted">${e(when(n.createdAt))}</p>
    ${n.read ? '' : `<button data-action="read" data-id="${e(n.id)}">Đánh dấu đã đọc</button>`}`)).join('') : empty('Chưa có thông báo.'));
}
async function quiz(id) {
  const q = await api('quizzes/' + id);
  view.innerHTML = heading(q.title,'Trả lời đủ các câu hỏi rồi nộp bài.') +
    card(`<form>${q.questions.map((question,i) => `<fieldset><legend>${i+1}. ${e(question.question)}</legend>
    ${question.type === 'ESSAY' ? `<label>Bài tự luận<textarea name="essay${i}" required maxlength="20000"></textarea></label>` :
    question.options.map((opt,j) => `<label class="choice"><input type="radio" name="q${i}" value="${j}" required><b>${letter(j)}</b><span>${e(opt)}</span></label>`).join('')}</fieldset>`).join('')}
    <button>Nộp bài</button></form><div id="quiz-result"></div>`);
  let key = crypto.randomUUID?.() ?? '10000000-1000-4000-8000-100000000000'.replace(/[018]/g, c => (+c ^ crypto.getRandomValues(new Uint8Array(1))[0] & 15 >> +c / 4).toString(16));
  bindSubmit(view.querySelector('form'), async event => {
    const form = new FormData(event.target);
    const answers = q.questions.map((question,i) => question.type === 'ESSAY' ? null : Number(form.get('q' + i)));
    const essays = Object.fromEntries(q.questions.flatMap((question,i) => question.type === 'ESSAY' ? [[question.id,form.get('essay' + i)]] : []));
    const result = await api('quizzes/' + id + '/submissions',{answers,essays},'POST',{'Idempotency-Key':key});
    view.querySelector('#quiz-result').innerHTML = `<div class="message">${result.score === null ? 'Đã nộp, chờ chấm tự luận.' : 'Kết quả · ' + result.score + ' điểm'}</div>` + link('results','Xem kết quả');
    event.target.dataset.submitted = 'true';
    event.target.querySelectorAll('input,textarea,button').forEach(el => el.disabled = true);
    notice('Đã nộp bài kiểm tra.');
  });
}
async function teaching() {
  const courses = await api('courses/mine');
  const drafts = courses.filter(c => c.status === 'DRAFT').length;
  view.innerHTML = heading('Khóa tôi dạy','Tạo nội dung, tổ chức bài học và xây dựng bài kiểm tra.') +
    `<div class="actions">${link('create-course','+ Tạo khóa học')}${link('create-quiz','Tạo bài kiểm tra','button secondary')}</div>
    <div class="stats">${stat('Tổng khóa học',courses.length)}${stat('Bản nháp',drafts)}${stat('Đã xuất bản',courses.length - drafts)}</div>` +
    (courses.length ? `<div class="grid course-grid">${courses.map(c =>
      `<article class="card course-card"><div class="course-cover">${icon('courses')}<span>KHÓA HỌC</span></div>
      <div class="course-body">${tag(c.status)}<h2>${e(c.title)}</h2>
      <div class="actions">${c.status === 'DRAFT' ? link('edit/' + c.id,'Thêm nội dung','button secondary') +
      `<button data-action="publish" data-id="${e(c.id)}">Xuất bản</button>` : link('create-quiz/' + c.id,'Tạo quiz','button secondary') + link('statistics/' + c.id,'Thống kê','button text-button')}
      ${link('course/' + c.id,'Chi tiết','button text-button')}</div></div></article>`
    ).join('')}</div>` : card(empty('Bạn chưa có khóa học.')));
}
function createCourse() {
  view.innerHTML = heading('Tạo khóa học','Khóa mới được lưu ở trạng thái bản nháp.') +
    card(`<form><label>Tên khóa học<input name="title" required maxlength="200"></label>
    <label>Mô tả (không bắt buộc)<textarea name="description" maxlength="5000"></textarea></label><button>Tạo bản nháp</button></form>`);
  bindSubmit(view.querySelector('form'), async event => {
    const c = await api('courses',Object.fromEntries(new FormData(event.target)));
    go('edit/' + c.id,'Đã tạo bản nháp khóa học.');
  });
}
async function edit(id) {
  const {course:c, chapters, lessons} = await api('courses/' + id);
  view.innerHTML = heading('Nội dung bản nháp',c.title) +
    card('<h2>Chương</h2>' + chapters.map(ch => `<div class="row">${e(ch.title)}</div>`).join('') +
      `<form id="add-chapter"><label>Tên chương<input name="title" required maxlength="200"></label><button>Thêm chương</button></form>`) +
    card('<h2>Bài học</h2>' + lessons.map(l => `<div class="row"><strong>${e(l.title)}</strong>
      <button class="secondary" data-action="delete-lesson" data-id="${e(l.id)}">Xóa</button></div>`).join('') +
      (chapters.length ? `<form id="add-lesson"><label>Chương<select name="chapterId">
      ${chapters.map(ch => `<option value="${e(ch.id)}">${e(ch.title)}</option>`).join('')}</select></label>
      <label>Tên bài<input name="title" required maxlength="200"></label><label>Nội dung<textarea name="content" required maxlength="20000"></textarea></label>
      <label>Tài liệu bắt buộc (PDF, PPT, PPTX, MP4, WebM, tối đa 100 MB)<input type="file" name="files" accept=".ppt,.pptx,.pdf,.mp4,.webm" multiple required></label><button>Thêm bài học</button></form>` : empty('Thêm chương trước khi thêm bài học.'))) +
    `<div class="actions"><button data-action="publish" data-id="${e(id)}">Xuất bản khóa</button>${link('teaching','Về quản lý','button secondary')}</div>`;
  bindSubmit(view.querySelector('#add-chapter'), async event => {
    await api('courses/' + id + '/chapters',{title:new FormData(event.target).get('title'),position:chapters.length});
    await refreshWith('Đã thêm chương.');
  });
  const form = view.querySelector('#add-lesson');
  if (form) bindSubmit(form, async () => {
    const f = new FormData(form), chapter = f.get('chapterId');
    f.delete('chapterId'); f.append('position',String(lessons.length));
    await api('chapters/' + chapter + '/lessons',f);
    await refreshWith('Đã thêm bài học và tài liệu.');
  });
}
const letter = index => String.fromCharCode(65 + index);
const quizLimits = {questions:100,minOptions:2,maxOptions:10,startOptions:4};
let radioGroups = 0;
function optionField(group) {
  return `<div class="option"><label class="choice"><input type="radio" name="${group}" required><b></b></label>
    <input name="option" required maxlength="500"><button type="button" class="secondary" data-remove=".option">Xóa</button></div>`;
}
function questionField(type) {
  const essay = type === 'ESSAY', group = 'correct' + radioGroups++;
  return `<fieldset class="question" data-type="${type}" data-group="${group}"><legend></legend>
    <label>Nội dung câu hỏi<textarea name="question" required maxlength="2000"></textarea></label>
    ${essay ? '<p class="muted">Học viên nhập bài viết. Bạn cho điểm và nhận xét ở mục Chấm bài.</p>' :
      `<p class="muted">Đánh dấu vào đáp án đúng. Lựa chọn không dùng thì xóa.</p><div class="options">${optionField(group).repeat(quizLimits.startOptions)}</div>`}
    <div class="actions">${essay ? '' : '<button type="button" class="secondary" data-add-option>Thêm lựa chọn</button>'}
      <button type="button" class="secondary" data-remove=".question">Xóa câu</button></div></fieldset>`;
}
/** Numbers questions and options again, and switches off the buttons that would break a limit. */
function renumber(form) {
  const questions = [...form.querySelectorAll('.question')];
  questions.forEach((question,i) => {
    question.querySelector('legend').textContent = `Câu ${i + 1} · ${question.dataset.type === 'ESSAY' ? 'Tự luận' : 'Trắc nghiệm'}`;
    question.querySelector('[data-remove=".question"]').disabled = questions.length === 1;
    const options = [...question.querySelectorAll('.option')];
    options.forEach((option,j) => {
      option.querySelector('b').textContent = letter(j);
      option.querySelector('[type=radio]').setAttribute('aria-label',`Đáp án đúng là ${letter(j)}`);
      option.querySelector('[name=option]').setAttribute('aria-label',`Lựa chọn ${letter(j)}`);
      option.querySelector('button').setAttribute('aria-label',`Xóa lựa chọn ${letter(j)}`);
      option.querySelector('button').disabled = options.length <= quizLimits.minOptions;
    });
    const add = question.querySelector('[data-add-option]');
    if (add) add.disabled = options.length >= quizLimits.maxOptions;
  });
  form.querySelectorAll('[data-add-question]').forEach(button => { button.disabled = questions.length >= quizLimits.questions; });
}
function readQuestion(question, index) {
  const text = question.querySelector('[name=question]').value;
  if (question.dataset.type === 'ESSAY') return {question:text,type:'ESSAY',options:[],correctIndex:null};
  const inputs = [...question.querySelectorAll('[name=option]')], seen = new Set();
  for (const input of inputs) {
    const value = input.value.trim().toLowerCase();
    if (seen.has(value)) {
      input.setCustomValidity('Lựa chọn này bị trùng.');
      input.reportValidity();
      throw Error(`Câu ${index + 1}: các lựa chọn phải khác nhau.`);
    }
    seen.add(value);
  }
  return {question:text,type:'MCQ',options:inputs.map(input => input.value),
    correctIndex:[...question.querySelectorAll('[type=radio]')].findIndex(radio => radio.checked)};
}
async function createQuiz(id) {
  const courses = await myCourses();
  view.innerHTML = heading('Tạo bài kiểm tra','Trộn được câu trắc nghiệm và câu tự luận trong một bài.') + (courses.length ?
    card(`<form><label>Khóa học<select name="courseId">${courses.map(c =>
      `<option value="${e(c.id)}" ${c.id === id ? 'selected' : ''}>${e(c.title)}</option>`).join('')}</select></label>
      <label>Tên quiz<input name="title" required maxlength="200"></label><div id="questions">${questionField('MCQ')}</div>
      <div class="actions"><button type="button" class="secondary" data-add-question="MCQ">+ Thêm câu trắc nghiệm</button>
      <button type="button" class="secondary" data-add-question="ESSAY">+ Thêm câu tự luận</button></div><button>Lưu quiz</button></form>`) :
    empty('Cần có khóa đã xuất bản.'));
  const form = view.querySelector('form');
  if (!form) return;
  renumber(form);
  form.addEventListener('click', event => {
    const button = event.target.closest('button[type=button]');
    if (!button) return;
    const {addQuestion,remove} = button.dataset;
    if (addQuestion) {
      const list = form.querySelector('#questions');
      list.insertAdjacentHTML('beforeend',questionField(addQuestion));
      list.lastElementChild.querySelector('textarea').focus();
    } else if (remove) button.closest(remove).remove();
    else {
      const question = button.closest('.question'), list = question.querySelector('.options');
      list.insertAdjacentHTML('beforeend',optionField(question.dataset.group));
      list.lastElementChild.querySelector('[name=option]').focus();
    }
    clearDuplicates();
    renumber(form);
  });
  // Changing or removing one option can resolve a duplicate that was reported on another one.
  const clearDuplicates = () => form.querySelectorAll('[name=option]').forEach(input => input.setCustomValidity(''));
  form.addEventListener('input',clearDuplicates);
  bindSubmit(form, async () => {
    const questions = [...form.querySelectorAll('.question')].map(readQuestion);
    const f = new FormData(form);
    await api('quizzes',{courseId:f.get('courseId'),title:f.get('title'),questions});
    go('teaching','Đã tạo bài kiểm tra.');
  });
}
async function users(page = 0) {
  page = Number(page) || 0;
  const data = await api('users?size=20&page=' + page);
  view.innerHTML = heading('Người dùng',data.total + ' tài khoản. Vai trò mới có hiệu lực ở lần làm mới phiên kế tiếp.') +
    data.items.map(u => card(`<h2>${e(u.fullName)}</h2><p>${e(u.email || 'Hồ sơ cũ, không đăng nhập được')} · ${u.enabled ? 'Đang hoạt động' : 'Đã khóa'}</p>
      ${u.id === current.id ? empty('Tài khoản của bạn.') : `<div class="actions"><select data-role="${e(u.id)}" aria-label="Vai trò">${Object.entries(roleNames).map(([role,label]) =>
        `<option value="${role}" ${u.role === role ? 'selected' : ''}>${label}</option>`).join('')}</select>
      <button class="secondary" data-action="status" data-id="${e(u.id)}" data-enabled="${!u.enabled}">${u.enabled ? 'Khóa' : 'Mở khóa'}</button></div>`}`)).join('') +
    `<div class="actions">${page > 0 ? link('users/' + (page - 1),'Trang trước','button secondary') : ''}${(page + 1) * 20 < data.total ? link('users/' + (page + 1),'Trang sau','button secondary') : ''}</div>`;
  view.querySelectorAll('select[data-role]').forEach(select => select.onchange = async () => {
    try { await api('users/' + select.dataset.role + '/role',{role:select.value},'PATCH'); notice('Đã đổi vai trò.'); }
    catch (err) { notice(err.message,true); await render(); }
  });
}
function profile() {
  view.innerHTML = heading('Hồ sơ',current.email + ' · ' + roleNames[current.role]) +
    card(`<form id="name"><label>Họ tên<input name="fullName" required maxlength="120" value="${e(current.fullName)}"></label><button>Lưu</button></form>`) +
    card(`<h2>Đổi mật khẩu</h2><form id="password"><label>Mật khẩu hiện tại<input name="oldPassword" type="password" autocomplete="current-password" required></label>
      <label>Mật khẩu mới<input name="newPassword" type="password" autocomplete="new-password" minlength="8" maxlength="72" required></label><button>Đổi mật khẩu</button></form>`) +
    card('<button class="secondary" data-action="logout">Đăng xuất</button>');
  bindSubmit(view.querySelector('#name'), async event => {
    const user = await api('users/me',Object.fromEntries(new FormData(event.target)),'PATCH');
    session.save({...session.read(),user});
    await refreshWith('Đã lưu hồ sơ.');
  });
  bindSubmit(view.querySelector('#password'), async event => {
    await api('users/me/password',Object.fromEntries(new FormData(event.target)),'PUT');
    session.clear();
    go('login','Đã đổi mật khẩu. Vui lòng đăng nhập lại.');
  });
}
const actions = {
  enroll: async ({id}) => { await api('enrollments',{courseId:id}); go('enrollments','Ghi danh thành công.'); },
  cancel: async ({id}) => { await api('enrollments/' + id,undefined,'DELETE'); await refreshWith('Đã hủy ghi danh.'); },
  complete: async ({id}) => { await api('progress/lessons/' + id + '/complete',undefined,'PUT'); await refreshWith('Đã hoàn thành bài học.'); },
  read: async ({id}) => { await api('notifications/' + id + '/read',undefined,'PATCH'); await refreshWith('Đã đánh dấu thông báo đã đọc.'); },
  publish: async ({id}) => { await api('courses/' + id + '/publish',{}); go('teaching','Đã xuất bản khóa học.'); },
  'delete-lesson': async ({id}) => { if (!confirm('Xóa bài học và tài liệu?')) return; await api('lessons/' + id,undefined,'DELETE'); await refreshWith('Đã xóa bài học.'); },
  status: async ({id,enabled}) => { await api('users/' + id + '/status',{enabled:enabled === 'true'},'PATCH'); await refreshWith('Đã cập nhật tài khoản.'); },
  material: async ({id,format}, button) => {
    const {url} = await api('materials/' + id + '/url');
    button.nextElementSibling.innerHTML = ['mp4','webm'].includes(format) ? `<video controls preload="metadata" width="100%" src="${e(url)}"></video>` :
      `<a href="${e(url)}" target="_blank" rel="noopener">${format === 'pdf' ? 'Xem trong tab mới' : 'Tải về'}</a>`;
  },
  logout: async () => {
    const refreshToken = session.read()?.refreshToken;
    session.clear();
    go('login','Đã đăng xuất.');
    await api('auth/logout',{refreshToken});
  }
};
logoutButton.onclick = () => actions.logout().catch(err => notice(err.message,true));
view.addEventListener('click', async event => {
  const button = event.target.closest('button[data-action]');
  if (!button) return;
  button.disabled = true;
  try { await actions[button.dataset.action](button.dataset,button); }
  catch (err) { notice(err.message,true); }
  finally { button.disabled = false; }
});
const routes = {home,courses:catalog,course:courseView,enrollments,learn,progress,results,notifications,quiz,grading,
  grade:id => submission(id,true),submission:id => submission(id),statistics,teaching,'create-course':createCourse,edit,
  'create-quiz':createQuiz,users,'all-courses':allCourses,profile,login,register};
async function render() {
  const version = ++renderVersion;
  const [path = 'home', id] = (location.hash.slice(1) || 'home').split('/');
  const guest = path === 'login' || path === 'register';
  if (!current && !guest) { go('login'); return; }
  if (current && (guest || !allowed[current.role]?.includes(path))) { go('home'); return; }
  menu(path);
  view.innerHTML = '<p>Đang tải…</p>';
  try {
    await routes[path](id);
    if (version === renderVersion && pendingMessage) {
      notice(pendingMessage);
      pendingMessage = '';
    }
  } catch (err) {
    pendingMessage = '';
    if (version === renderVersion) { view.innerHTML = heading('Không thể tải màn hình'); notice(err.message,true); }
  }
}
window.addEventListener('hashchange',render);
(async () => {
  current = session.read()?.user || null;
  if (current) {
    // Picks up a role changed by an admin since the last visit.
    try {
      const user = await api('users/me'), changed = user.role !== current.role;
      session.save({...session.read(),user});
      if (changed) await refreshSession();
    } catch { current = session.read()?.user || null; }
  }
  await render();
})();
