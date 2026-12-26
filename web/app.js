const view = document.querySelector('#view');
const nav = document.querySelector('#navigation');
const identity = document.querySelector('#identity');
let users = [], current = null, renderVersion = 0, pendingMessage = '';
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
async function api(path, body, method, headers = {}) {
  let response;
  try { response = await fetch('/api/' + path, {
    method: method || (body === undefined ? 'GET' : 'POST'),
    headers: { ...(body === undefined ? {} : {'Content-Type':'application/json'}), ...headers },
    body: body === undefined ? undefined : JSON.stringify(body)
  }); } catch { throw Error('Mất kết nối. Vui lòng kiểm tra kết nối và thử lại.'); }
  const raw = await response.text();
  let data = null;
  try { data = raw ? JSON.parse(raw) : null; } catch { /* Non-JSON response */ }
  if (!response.ok) throw Error(data?.detail || data?.message ||
    ({400:'Dữ liệu nhập chưa hợp lệ.',404:'Không tìm thấy dữ liệu.',409:'Dữ liệu đang xung đột.',503:'Dịch vụ tạm thời chưa sẵn sàng.'}[response.status]) ||
    `Không thể xử lý yêu cầu (${response.status})`);
  return data;
}
async function uploadLesson(course, form) {
  let response;
  try { response = await fetch('/api/course/' + course + '/lessons', {method:'POST', body:form}); }
  catch { throw Error('Mất kết nối. Vui lòng thử lại.'); }
  const data = await response.json().catch(() => null);
  if (!response.ok) throw Error(data?.detail || 'Không thể lưu bài học và tài liệu.');
  return data;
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
function menu(path) {
  const groups = [
    ['Khám phá', [['home','Tổng quan'],['courses','Danh mục khóa học']]],
    ['Học viên', [['enrollments','Khóa đã ghi danh'],['progress','Tiến độ học'],['results','Kết quả kiểm tra'],['notifications','Thông báo']]],
    ['Giảng viên', [['teaching','Quản lý khóa học'],['create-course','Tạo khóa học'],['create-quiz','Tạo bài kiểm tra'],['grading','Chấm tự luận'],['statistics','Thống kê lớp']]],
    ['Quản trị viên', [['statistics','Thống kê hệ thống']]],
    ['Hồ sơ demo', [['profile','Chọn hồ sơ'],['create-profile','Tạo hồ sơ']]]
  ];
  nav.innerHTML = groups.map(([title, items]) => {
    const active = items.some(([id]) => path === id);
    return `<details class="menu-group" ${active || title === 'Khám phá' ? 'open' : ''}>
      <summary>${title}</summary>` + items.map(([id,label]) =>
      `<a href="#${id}" class="${path === id ? 'active' : ''}" ${path === id ? 'aria-current="page"' : ''}>${icon(id)}<span>${label}</span></a>`).join('') + '</details>';
  }).join('');
  const name = current?.name || 'Chọn hồ sơ';
  identity.innerHTML = `<span class="avatar">${e(name.trim().charAt(0).toUpperCase())}</span>
    <span class="identity-text"><strong>${e(name)}</strong><small>${e(current?.role === 'TEACHER' ? 'Giảng viên' : current ? 'Học viên' : 'Hồ sơ demo')}</small></span><span class="chevron">⌄</span>`;
}
async function loadUsers() {
  users = await api('user');
  const selected = sessionStorage.getItem('demoUser');
  current = users.find(u => u.id === selected) || users.find(u => u.role === 'STUDENT') || null;
}
function needUser() {
  if (current) return false;
  view.innerHTML = heading('Chọn hồ sơ demo') + card(link('profile','Chọn hồ sơ'));
  return true;
}
function courseCards(courses) {
  return courses.length ? `<div class="grid course-grid">${courses.map(c =>
    `<article class="card course-card"><div class="course-cover">${icon('courses')}<span>KHÓA HỌC</span></div>
    <div class="course-body"><span class="tag">${e(c.status === 'PUBLISHED' ? 'Đã xuất bản' : 'Bản nháp')}</span>
    <h2>${e(c.title)}</h2><p>Giảng viên · ${e(users.find(u => u.id === c.instructor)?.name || 'Chưa rõ')}</p>
    <div class="card-footer">${link('course/' + c.id,'Xem khóa học','button secondary')}</div></div></article>`
  ).join('')}</div>` : empty('Chưa có khóa học.');
}
async function home() {
  const items = [
    ['courses','Khám phá khóa học','Xem nội dung và ghi danh.'],
    ['enrollments','Không gian học','Mở các khóa đã ghi danh.'],
    ['progress','Theo dõi tiến độ','Xem số bài đã hoàn thành.'],
    ['results','Kết quả kiểm tra','Xem các bài đã nộp.'],
    ['notifications','Thông báo','Theo dõi hoạt động học tập.'],
    ['teaching','Không gian giảng viên','Quản lý nội dung và bài kiểm tra.']
  ];
  const tiles = items.map(([id,title,desc]) => card(
    '<div class="tile-icon">' + icon(id) + '</div><h2>' + e(title) + '</h2><p>' + e(desc) + '</p>' + link(id,'Mở màn hình','button text-button')
  )).join('');
  view.innerHTML = hero('KHÔNG GIAN HỌC TẬP','Mỗi ngày một bước tiến mới',
    'Khám phá khóa học, theo dõi tiến độ và quản lý nội dung trong cùng một không gian.',
    link('courses','Khám phá khóa học','button hero-button')) +
    '<div class="section-title"><div><span class="eyebrow">ĐIỀU HƯỚNG</span><h2>Không gian của bạn</h2></div></div>' +
    '<div class="grid">' + tiles + '</div>';
}
async function catalog() {
  const courses = await api('course');
  view.innerHTML = heading('Danh mục khóa học','Xem từng khóa để đọc thông tin và ghi danh.') + courseCards(courses.filter(c => c.status === 'PUBLISHED'));
}
async function courseView(id) {
  const [c, lessons, chapters, quizzes] = await Promise.all([
    api('course/' + id), api('course/' + id + '/lessons'), api('course/' + id + '/chapters'),
    api('assessment/quizzes?courseId=' + id)
  ]);
  view.innerHTML = heading(c.title, 'Thông tin khóa học') +
    card(`<span class="tag">${e(c.status)}</span><h2>Nội dung khóa</h2>` +
      (chapters.length ? chapters.map(ch => `<div class="row"><strong>${e(ch.title)}</strong>` +
        lessons.filter(l => l.chapterId === ch.id).map(l => `<p>• ${e(l.title)}</p>`).join('') + '</div>').join('') : '') +
      lessons.filter(l => !l.chapterId).map(l => `<div class="row">${e(l.title)}</div>`).join('') +
      `<div class="actions"><button data-action="enroll" data-id="${e(id)}">Ghi danh</button>${link('learn/' + id,'Vào bài học','button secondary')}</div>`) +
    card('<h2>Bài kiểm tra</h2>' + (quizzes.length ? quizzes.map(q => `<div class="row">${link('quiz/' + q.id,q.title,'') }</div>`).join('') : empty('Chưa có quiz.')));
}
async function enrollments() {
  if (needUser()) return;
  const rows = await api('enrollment/student/' + current.id);
  const courses = await api('course');
  view.innerHTML = heading('Khóa đã ghi danh','Chọn khóa để tiếp tục học.') + (rows.length ?
    rows.map(r => card(`<span class="tag">${e(r.status)}</span><h2>${e(courses.find(c => c.id === r.courseId)?.title || r.courseId)}</h2>
    <div class="actions">${r.status !== 'CANCELLED' ? link('learn/' + r.courseId,'Mở bài học') : link('course/' + r.courseId,'Xem khóa')}
    ${r.status === 'ACTIVE' ? `<button class="secondary" data-action="cancel" data-id="${e(r.courseId)}">Hủy ghi danh</button>` : ''}</div>`)).join('')
    : card(empty('Bạn chưa ghi danh khóa nào.') + link('courses','Khám phá khóa học')));
}
async function learn(id) {
  if (needUser()) return;
  const [c, lessons, completed] = await Promise.all([api('course/' + id),api('course/' + id + '/lessons'),api('progress/' + current.id)]);
  const done = new Set(completed.map(p => p.lessonId));
  view.innerHTML = heading(c.title,'Bài học') + (lessons.length ? lessons.map(l => card(
    `<span class="tag">${done.has(l.id) ? 'Đã hoàn thành' : 'Chưa hoàn thành'}</span><h2>${e(l.title)}</h2>
    <p class="content">${e(l.content)}</p><button data-action="complete" data-id="${e(l.id)}" data-course="${e(id)}">Hoàn thành bài</button>`
  )).join('') : empty('Chưa có bài học.')) + link('course/' + id,'Xem bài kiểm tra','button secondary');
}
async function progress() {
  if (needUser()) return;
  const rows = await api('enrollment/student/' + current.id);
  const active = rows.filter(r => r.status !== 'CANCELLED');
  const courses = await api('course');
  const summaries = await Promise.all(active.map(r => api('progress/' + current.id + '/courses/' + r.courseId)));
  view.innerHTML = heading('Tiến độ học','Theo dõi mức hoàn thành theo từng khóa.') +
    (summaries.length ? summaries.map(s => card(`<h2>${e(courses.find(c => c.id === s.courseId)?.title)}</h2>
    <p>${s.completed}/${s.total} bài · ${s.percent.toFixed(0)}%</p><progress max="100" value="${s.percent}"></progress>
    <div class="actions">${link('learn/' + s.courseId,'Tiếp tục học','button secondary')}</div>`)).join('') : empty('Chưa có tiến độ.'));
}
async function results() {
  if (needUser()) return;
  const rows = await api('assessment/submissions/student/' + current.id);
  view.innerHTML = heading('Kết quả kiểm tra','Danh sách các bài quiz nhiều câu đã nộp.') +
    (rows.length ? rows.map(r => card(`<h2>${r.status === 'PENDING' ? 'Chờ chấm tự luận' : e(r.score) + ' điểm'}</h2><p class="muted">Mã bài nộp · ${e(r.id)}</p>
      <div class="actions">${link('quiz/' + r.quizId,'Xem quiz','button secondary')}${link('submission/' + r.id,'Xem tự luận và nhận xét','button text-button')}</div>`)).join('') : empty('Chưa có kết quả.'));
}
async function submission(id, grading = false) {
  const essays = await api('assessment/submissions/' + id + '/essays');
  view.innerHTML = heading(grading ? 'Chấm bài tự luận' : 'Bài tự luận và nhận xét') +
    (essays.length ? essays.map(q => card(`<h2>${e(q.question)}</h2><p class="content">${e(q.answer)}</p>
      ${q.score !== null ? `<p>Điểm: ${q.score}/100</p><p>Nhận xét: ${e(q.feedback)}</p>` :
      grading ? `<form data-question="${e(q.questionId)}"><label>Điểm (0–100)<input name="score" type="number" min="0" max="100" required></label>
      <label>Nhận xét<textarea name="feedback" required maxlength="2000"></textarea></label><button>Lưu điểm</button></form>` : empty('Đang chờ chấm.')} `)).join('') : empty('Bài nộp không có câu tự luận.'));
  view.querySelectorAll('form[data-question]').forEach(form => bindSubmit(form, async event => {
    const f = new FormData(form);
    await api('assessment/submissions/' + id + '/essays/' + form.dataset.question,
      {score:Number(f.get('score')),feedback:f.get('feedback')},'PATCH');
    await refreshWith('Đã lưu điểm và nhận xét.');
  }));
}
async function grading() {
  const rows = await api('assessment/submissions/pending');
  view.innerHTML = heading('Chấm tự luận','Danh sách bài nộp đang chờ chấm.') + (rows.length ?
    rows.map(r => card(`<h2>${e(users.find(u => u.id === r.studentId)?.name || r.studentId)}</h2>
      <p>Mã bài nộp · ${e(r.id)}</p>${link('grade/' + r.id,'Chấm bài','button secondary')}`)).join('') : empty('Không có bài chờ chấm.'));
}
async function statistics(id) {
  const courses = await api('course');
  view.innerHTML = heading('Thống kê','Tổng quan khóa học, tài khoản và kết quả lớp học.') +
    `<div class="stats"><div class="stat"><div><small>Khóa học</small><strong>${courses.length}</strong></div></div>
    <div class="stat"><div><small>Tài khoản</small><strong>${users.length}</strong></div></div>
    <div class="stat"><div><small>Học viên</small><strong>${users.filter(u => u.role === 'STUDENT').length}</strong></div></div></div>` +
    card(`<label>Chọn lớp<select id="stats-course"><option value="">Chọn khóa học</option>
      ${courses.map(c => `<option value="${e(c.id)}" ${c.id === id ? 'selected' : ''}>${e(c.title)}</option>`).join('')}</select></label>`);
  view.querySelector('#stats-course').onchange = event => go(event.target.value ? 'statistics/' + event.target.value : 'statistics');
  if (!id) return;
  const [roster, progress, lessons, scores] = await Promise.all([
    api('enrollment/course/' + id),api('progress/courses/' + id + '/stats'),
    api('course/' + id + '/lessons'),api('assessment/courses/' + id + '/results')]);
  const name = user => e(users.find(u => u.id === user)?.name || user);
  view.insertAdjacentHTML('beforeend',card(`<h2>Danh sách lớp</h2><p>${roster.length} học viên</p>
    ${roster.map(r => {
      const completed = progress.find(p => p.userId === r.userId)?.completed || 0;
      const percent = lessons.length ? Math.round(100 * completed / lessons.length) : 0;
      return `<div class="row"><strong>${name(r.userId)}</strong><p>${completed}/${lessons.length} bài, ${percent}%</p>
        <progress max="100" value="${percent}"></progress></div>`;
    }).join('') || empty('Lớp chưa có học viên.')}`) +
    card(`<h2>Điểm quiz</h2>${scores.map(s => `<div class="row">${name(s.studentId)} ·
      ${s.status === 'PENDING' ? 'Chờ chấm' : e(s.score) + ' điểm'}</div>`).join('') || empty('Chưa có bài nộp.')}`));
}
async function notifications() {
  if (needUser()) return;
  const rows = await api('notification/' + current.id);
  view.innerHTML = heading('Thông báo','Hoạt động ghi danh, hoàn thành và chấm điểm.') +
    (rows.length ? rows.map(n => card(`<span class="tag">${n.read ? 'Đã đọc' : 'Chưa đọc'}</span><p>${e(n.message)}</p>
    ${n.read ? '' : `<button data-action="read" data-id="${e(n.eventId)}">Đánh dấu đã đọc</button>`}`)).join('') : empty('Chưa có thông báo.'));
}
async function quiz(id) {
  if (needUser()) return;
  const q = await api('assessment/quizzes/' + id);
  view.innerHTML = heading(q.title,'Chọn một đáp án cho mỗi câu hỏi.') +
    card(`<form id="submit-quiz">${q.questions.map((question,i) => `<fieldset><legend>${i+1}. ${e(question.question)}</legend>
    ${question.type === 'ESSAY' ? `<label>Bài tự luận<textarea name="essay${i}" required maxlength="20000"></textarea></label>` :
    question.options.map((opt,j) => `<label class="choice"><input type="radio" name="q${i}" value="${j}" required>${e(opt)}</label>`).join('')}</fieldset>`).join('')}
    <button>Nộp bài</button></form><div id="quiz-result"></div>`);
  const key = crypto.randomUUID();
  bindSubmit(view.querySelector('form'), async event => {
    event.preventDefault();
    const form = new FormData(event.target);
    const answers = q.questions.map((question,i) => question.type === 'ESSAY' ? null : Number(form.get('q' + i)));
    const essays = Object.fromEntries(q.questions.flatMap((question,i) =>
      question.type === 'ESSAY' ? [[question.id,form.get('essay' + i)]] : []));
    try {
      const result = await api('assessment/quizzes/' + id + '/submissions', {studentId:current.id, answers, essays}, 'POST', {'Idempotency-Key':key});
      view.querySelector('#quiz-result').innerHTML = `<div class="message">${result.status === 'PENDING' ? 'Đã nộp, chờ chấm tự luận.' : 'Kết quả · ' + result.score + ' điểm'}</div>` + link('results','Xem kết quả');
      event.target.dataset.submitted = 'true';
      event.target.querySelectorAll('input,button').forEach(el => el.disabled = true);
      notice('Đã nộp bài kiểm tra.');
    } catch (err) { notice(err.message,true); }
  });
}
async function teaching() {
  if (needUser()) return;
  const courses = (await api('course')).filter(c => c.instructor === current.id);
  const drafts = courses.filter(c => c.status === 'DRAFT').length;
  view.innerHTML = hero('KHÔNG GIAN GIẢNG VIÊN','Quản lý khóa học',
    'Tạo nội dung, tổ chức bài học và xây dựng bài kiểm tra cho học viên.',
    link('create-course','+ Tạo khóa học','button hero-button') + link('create-quiz','Tạo bài kiểm tra','button hero-outline')) +
    `<div class="stats">
      <div class="stat"><div class="tile-icon">${icon('courses')}</div><div><small>Tổng khóa học</small><strong>${courses.length}</strong></div></div>
      <div class="stat"><div class="tile-icon amber">${icon('create-course')}</div><div><small>Bản nháp</small><strong>${drafts}</strong></div></div>
      <div class="stat"><div class="tile-icon mint">${icon('enrollments')}</div><div><small>Đã xuất bản</small><strong>${courses.length - drafts}</strong></div></div>
    </div>
    <div class="section-title"><div><span class="eyebrow">THƯ VIỆN</span><h2>Khóa học của bạn</h2></div><span class="count">${courses.length} khóa</span></div>` +
    (courses.length ? `<div class="grid course-grid">${courses.map(c =>
      `<article class="card course-card"><div class="course-cover">${icon('courses')}<span>KHÓA HỌC</span></div>
      <div class="course-body"><span class="tag">${c.status === 'DRAFT' ? 'Bản nháp' : 'Đã xuất bản'}</span><h2>${e(c.title)}</h2>
      <div class="actions">${c.status === 'DRAFT' ? link('edit/' + c.id,'Thêm nội dung','button secondary') +
      `<button data-action="publish" data-id="${e(c.id)}">Xuất bản</button>` : link('create-quiz/' + c.id,'Tạo quiz','button secondary')}
      ${link('course/' + c.id,'Chi tiết','button text-button')}</div></div></article>`
    ).join('')}</div>` : card(empty('Chưa có khóa học cho hồ sơ này.') + link('create-course','Tạo khóa học')));
}
function createCourse() {
  if (needUser()) return;
  view.innerHTML = heading('Tạo khóa học','Khóa mới được lưu ở trạng thái bản nháp.') +
    card(`<form id="create-course"><label>Tên khóa học<input name="title" required maxlength="200"></label>
    <button>Tạo bản nháp</button></form>`);
  bindSubmit(view.querySelector('form'), async event => {
    event.preventDefault();
    try {
      const c = await api('course',{title:new FormData(event.target).get('title'),instructor:current.id});
      go('edit/' + c.id,'Đã tạo bản nháp khóa học.');
    } catch (err) { notice(err.message,true); }
  });
}
async function edit(id) {
  const [c, chapters, lessons] = await Promise.all([api('course/' + id),api('course/' + id + '/chapters'),api('course/' + id + '/lessons')]);
  const materials = await Promise.all(lessons.map(l => api('course/' + id + '/lessons/' + l.id + '/materials')));
  view.innerHTML = heading('Nội dung bản nháp',c.title) +
    card('<h2>Chương</h2>' + chapters.map(ch => `<div class="row">${e(ch.title)}</div>`).join('') +
      `<form id="add-chapter"><label>Tên chương<input name="title" required maxlength="200"></label><button>Thêm chương</button></form>`) +
    card('<h2>Bài học</h2>' + lessons.map((l,i) => `<div class="row"><strong>${e(l.title)}</strong>
      <p>${materials[i].length ? materials[i].map(m => e(m.name)).join(', ') : 'Chưa có tài liệu'}</p></div>`).join('') +
      `<form id="add-lesson"><label>Chương<select name="chapterId"><option value="">Không thuộc chương</option>
      ${chapters.map(ch => `<option value="${e(ch.id)}">${e(ch.title)}</option>`).join('')}</select></label>
      <label>Tên bài<input name="title" required maxlength="200"></label><label>Nội dung<textarea name="content" required maxlength="20000"></textarea></label>
      <label>Tài liệu bắt buộc<input type="file" name="files" accept=".ppt,.pptx,.pdf,.mp4,.webm" multiple required></label><button>Thêm bài học</button></form>`) +
    `<div class="actions"><button data-action="publish" data-id="${e(id)}">Xuất bản khóa</button>${link('teaching','Về quản lý','button secondary')}</div>`;
  bindSubmit(view.querySelector('#add-chapter'), async event => {
    event.preventDefault();
    try { await api('course/' + id + '/chapters',{title:new FormData(event.target).get('title'),position:chapters.length}); await refreshWith('Đã thêm chương.'); }
    catch (err) { notice(err.message,true); }
  });
  bindSubmit(view.querySelector('#add-lesson'), async event => {
    event.preventDefault();
    const source = new FormData(event.target);
    const f = new FormData();
    f.append('title',source.get('title')); f.append('content',source.get('content'));
    if (source.get('chapterId')) f.append('chapterId',source.get('chapterId'));
    f.append('position',String(lessons.length));
    for (const file of source.getAll('files')) f.append('files',file);
    try { await uploadLesson(id,f); await refreshWith('Đã thêm bài học và tài liệu.'); }
    catch (err) { notice(err.message,true); }
  });
}
async function createQuiz(id) {
  if (needUser()) return;
  const courses = (await api('course')).filter(c => c.instructor === current.id && c.status === 'PUBLISHED');
  const questionFields = () => `<fieldset class="question"><legend>Câu hỏi</legend>
    <label>Loại câu hỏi<select name="type"><option value="MCQ">Trắc nghiệm</option><option value="ESSAY">Tự luận</option></select></label>
    <label>Nội dung<input name="question" required maxlength="2000"></label><label>Đáp án A<input name="a" required maxlength="500"></label>
    <label>Đáp án B<input name="b" required maxlength="500"></label><label>Đáp án đúng<select name="correct"><option value="0">A</option><option value="1">B</option></select></label></fieldset>`;
  view.innerHTML = heading('Tạo bài kiểm tra','Mỗi câu có hai lựa chọn trong biểu mẫu demo.') + (courses.length ?
    card(`<form id="create-quiz"><label>Khóa học<select name="courseId">${courses.map(c =>
      `<option value="${e(c.id)}" ${c.id === id ? 'selected' : ''}>${e(c.title)}</option>`).join('')}</select></label>
      <label>Tên quiz<input name="title" required maxlength="200"></label><div id="questions">${questionFields()}</div>
      <button type="button" class="secondary" id="add-question">Thêm câu hỏi</button><button>Lưu quiz</button></form>`) :
    empty('Cần có khóa đã xuất bản gắn với hồ sơ này.'));
  const form = view.querySelector('form');
  if (!form) return;
  form.querySelector('#add-question').onclick = () => form.querySelector('#questions').insertAdjacentHTML('beforeend',questionFields());
  form.addEventListener('change', event => {
    if (event.target.name !== 'type') return;
    const essay = event.target.value === 'ESSAY';
    event.target.closest('.question').querySelectorAll('[name="a"],[name="b"],[name="correct"]').forEach(input => {
      input.closest('label').hidden = essay; input.disabled = essay;
    });
  });
  bindSubmit(form, async event => {
    event.preventDefault();
    const questions = [...form.querySelectorAll('.question')].map(q => ({
      question:q.querySelector('[name=question]').value,
      type:q.querySelector('[name=type]').value,
      options:q.querySelector('[name=type]').value === 'ESSAY' ? [] : [q.querySelector('[name=a]').value,q.querySelector('[name=b]').value],
      correctIndex:q.querySelector('[name=type]').value === 'ESSAY' ? null : Number(q.querySelector('[name=correct]').value)
    }));
    const f = new FormData(form);
    try {
      await api('assessment/quizzes',{courseId:f.get('courseId'),title:f.get('title'),questions});
      go('teaching','Đã tạo bài kiểm tra.');
    } catch (err) { notice(err.message,true); }
  });
}
function profile() {
  view.innerHTML = heading('Chọn hồ sơ demo','Hồ sơ dùng để chọn dữ liệu trình diễn trên máy này.') +
    card(`<form id="profile"><label>Hồ sơ<select name="user">${users.map(u =>
      `<option value="${e(u.id)}" ${u.id === current?.id ? 'selected' : ''}>${e(u.name)} · ${e(u.role)}</option>`).join('')}</select></label>
      <button>Chuyển hồ sơ</button></form>` + link('create-profile','Tạo hồ sơ mới','button secondary'));
  bindSubmit(view.querySelector('form'), event => {
    event.preventDefault();
    const id = new FormData(event.target).get('user');
    sessionStorage.setItem('demoUser',id);
    current = users.find(u => u.id === id);
    go('home','Đã chuyển hồ sơ demo.');
  });
}
function createProfile() {
  view.innerHTML = heading('Tạo hồ sơ demo','Tạo hồ sơ học viên hoặc giảng viên để chạy các luồng nghiệp vụ.') +
    card(`<form><label>Họ tên<input name="name" required maxlength="120"></label>
    <label>Vai trò<select name="role"><option value="STUDENT">Học viên</option><option value="TEACHER">Giảng viên</option></select></label>
    <button>Tạo hồ sơ</button></form>`);
  bindSubmit(view.querySelector('form'), async event => {
    event.preventDefault();
    const f = new FormData(event.target);
    try {
      const u = await api('user',{name:f.get('name'),role:f.get('role')});
      sessionStorage.setItem('demoUser',u.id);
      await loadUsers();
      go('home','Đã tạo hồ sơ demo.');
    } catch (err) { notice(err.message,true); }
  });
}
view.addEventListener('click', async event => {
  const button = event.target.closest('button[data-action]');
  if (!button) return;
  if (!current) { go('profile'); return; }
  const {action,id,course} = button.dataset;
  button.disabled = true;
  try {
    if (action === 'enroll') {
      await api('enrollment',{userId:current.id,courseId:id});
      go('enrollments','Ghi danh thành công.');
    } else if (action === 'cancel') {
      await api('enrollment/' + current.id + '/' + id,undefined,'DELETE'); await refreshWith('Đã hủy ghi danh.');
    } else if (action === 'complete') {
      await api('progress',{userId:current.id,courseId:course,lessonId:id}); await refreshWith('Đã hoàn thành bài học.');
    } else if (action === 'read') {
      await api('notification/' + id + '/read?user=' + current.id,undefined,'PATCH'); await refreshWith('Đã đánh dấu thông báo đã đọc.');
    } else if (action === 'publish') {
      await api('course/' + id + '/publish',{}); go('teaching','Đã xuất bản khóa học.');
    }
  } catch (err) { notice(err.message,true); }
  finally { button.disabled = false; }
});
async function render() {
  const version = ++renderVersion;
  const [path = 'home', id] = (location.hash.slice(1) || 'home').split('/');
  menu(path);
  view.innerHTML = '<p>Đang tải…</p>';
  const routes = {home,courses:catalog,course:courseView,enrollments,learn,progress,results,notifications,quiz,
    grading,grade:id => submission(id,true),submission:id => submission(id,false),statistics,
    teaching,'create-course':createCourse,edit,'create-quiz':createQuiz,profile,'create-profile':createProfile};
  try {
    if (!routes[path]) { go('home'); return; }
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
loadUsers().then(render).catch(err => { menu(''); view.innerHTML = heading('Không thể kết nối'); notice(err.message,true); });
