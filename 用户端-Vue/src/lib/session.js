/* ============================================================
   登录态
   —— 真后端：POST /user/login { account, password, remember }
              → { code, message, data:{ userAccess, account, nickname, avatar, grade }, timestamp }
   —— 会话凭据在服务端下发的 HttpOnly Cookie 里，前端读不到也不存；
      本地只缓存「是谁 + 什么权限档」用于渲染，不作为登录依据
   —— 账号由家长在管理端建档时开好（1 账号 = 1 学生），没有绑定码这一步
   ============================================================ */
import { reactive } from 'vue';
import { stGet, stSet, stDel } from './storage.js';
import { SCORES_KEY } from './scores.js';

const SESSION_KEY  = 'xj-session';
const REMEMBER_KEY = 'xj-remember';

export function getSession() {
  try { return JSON.parse(stGet(SESSION_KEY) || 'null'); } catch (e) { return null; }
}
export function setSession(s) { stSet(SESSION_KEY, JSON.stringify(s)); }
export function clearSession() { stDel(SESSION_KEY); }

/* 全局响应式登录态：顶栏 / 路由守卫 / 个人中心都读这一个来源 */
export const auth = reactive({
  user: getSession(),
  remembered: stGet(REMEMBER_KEY) || ''
});

/**
 * 访客会话：仅用于游客浏览首页记录流。
 * 游客点其他任何功能（导航 / 发布 / 互动按钮）都会被路由守卫送去登录页；
 * 真实登录后这个会话会被覆盖。
 */
export function ensureGuest() {
  if (auth.user) return auth.user;
  const g = {
    account: 'guest', name: '访客', initial: '客',
    role: '未登录 · 游客浏览', perm: 'full', guest: true, loginAt: Date.now()
  };
  setSession(g);
  auth.user = g;
  return g;
}

/* 真实登录 = 有会话且不是访客（路由守卫 / 互动按钮的统一判断口径） */
export function isRealUser() {
  return !!(auth.user && !auth.user.guest);
}

/* ============================================================
   会话失效兜底
   —— 后端会话存在 Tomcat 内存里（application.yaml 只把 Cookie 设成 30 天，
      没有 Spring Session / 持久化），所以**后端一重启，所有旧 Cookie 全失效**。
      而浏览器 30 天内都会带着旧 XJ_SID，本地 localStorage 里也还留着 xj-session，
      于是页面看着「已登录」，接口却一律 401 —— 这正是「之前好好的突然全 401」的成因。
   —— 处理：只要收到 /user/* 的 401，就作废本地登录态降级为访客，并置 expired 标记，
      由页面提示「登录已过期，请重新登录」，而不是继续显示假登录态。
   ============================================================ */
export const authState = reactive({ expired: false });

export function markSessionExpired() {
  const wasReal = isRealUser();
  clearSession();
  stDel(SCORES_KEY);          /* 成绩缓存跨账号，登录态作废时一起清 */
  auth.user = null;
  if (wasReal) authState.expired = true;
  ensureGuest();
}

/* 主动校验会话是否还有效（GET /user/userinfo）。
   用途：信息流接口失败时无法区分「接口自身报错」和「会话已失效」——列表接口
   出错返回的是 code 400（HTTP 200），不会触发 401 自动降级，这时探一枪 userinfo
   就能确定到底是不是登录过期。返回 false 表示已失效并完成降级。 */
export async function verifySession() {
  if (!isRealUser()) return true;
  try {
    const res = await fetch('/user/userinfo', { credentials: 'same-origin' });
    if (res.status === 401) { markSessionExpired(); return false; }
    return true;
  } catch (e) { return true; }
}

/* 全局 fetch 包装：401 自动降级。装一次即可，所有接口（含以后新增的）都受保护 */
export function installAuthGuard() {
  if (window.__xjAuthGuard) return;
  window.__xjAuthGuard = true;
  const raw = window.fetch.bind(window);
  window.fetch = async (...args) => {
    const res = await raw(...args);
    try {
      const a = args[0];
      const url = typeof a === 'string' ? a : (a && a.url) || '';
      /* 登录接口自己失败不在此列；只认 /user/ 下的 401 */
      if (res.status === 401 && /\/user\//.test(url) && !/\/user\/login/.test(url)) {
        markSessionExpired();
      }
    } catch (e) { /* 包装层绝不抛错影响业务 */ }
    return res;
  };
}

/* 后端 userAccess / grade → 顶栏副标题（与 perm.js 档位 label 对齐；内联避免循环依赖）
   grade 编码 1-24：1=一年级上 … 24=高三下（(年级-1)*2 + 学期序），这里只取年级名 */
const ACCESS_ROLE = ['仅看记录', '记录 + 阅读', '除九科外全部', '全部权限'];
const GRADE_NAMES = ['一年级', '二年级', '三年级', '四年级', '五年级', '六年级',
                     '初一', '初二', '初三', '高一', '高二', '高三'];
const GRADE_LABEL = {};
for (let g = 1; g <= 24; g++) GRADE_LABEL[g] = GRADE_NAMES[(g - 1) >> 1];

/**
 * 调后端登录（POST /user/login）。
 * 成功后会话由服务端下发 HttpOnly Cookie，前端拿不到也不需要拿，
 * 只把 userAccess 与展示用字段留在本地缓存里。
 * 返回 { ok:true, access } 或 { ok:false, field:'account'|'password'|'', msg }
 */
export async function login(acc, pwd, remember) {
  const a = String(acc || '').trim();
  if (!a)   return { ok: false, field: 'account',  msg: '请输入账号' };
  if (!pwd) return { ok: false, field: 'password', msg: '请输入密码' };

  let body = null;
  try {
    const res = await fetch('/user/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },   /* 后端靠 @RequestBody 收，非 JSON 直接拒 */
      credentials: 'same-origin',                         /* 开发期经 vite proxy 同源，上线同端口 */
      body: JSON.stringify({ account: a, password: pwd, remember: !!remember })
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, field: '', msg: '网络异常，请检查网络后重试' };
  }

  /* 后端信封：{ code, message, data, timestamp }，200 才是成功 */
  if (!body || body.code !== 200) {
    const code = body && body.code;
    return {
      ok: false,
      field: code === 400 ? 'password' : '',
      msg: (body && body.message) || '登录失败，请稍后再试'
    };
  }

  if (remember) stSet(REMEMBER_KEY, a);
  else          stDel(REMEMBER_KEY);
  auth.remembered = remember ? a : '';

  /* 登录返回即档案最小集：userAccess + account + nickname + avatar + grade。
     任一字段缺失都按输入账号 / 兜底文案处理，不让 null 流进渲染层 */
  const d = body.data || {};
  const access = (typeof d.userAccess === 'number') ? d.userAccess : 3;   /* 漏返回时按全权限兜底，避免误锁 */
  const name = (d.nickname && String(d.nickname).trim()) || a;

  const roleParts = [GRADE_LABEL[d.grade], ACCESS_ROLE[access]].filter(Boolean);
  const user = {
    account: d.account || a,
    name,
    initial: name.slice(0, 1).toUpperCase(),
    avatar: d.avatar || '',                       /* 空则顶栏回落首字母色块 */
    grade: d.grade || null,
    role: roleParts.join(' · ') || '学生',
    userAccess: access,
    loginAt: Date.now()
  };
  setSession(user);
  auth.user = user;
  /* 成绩缓存（xj-scores）按浏览器存、不分账号 —— 换账号登录必须作废，
     否则新用户折线图会先显示上一个账号的跟踪科目（与头像串号同源问题） */
  stDel(SCORES_KEY);
  return { ok: true, access };
}

/* ============================================================
   个人信息：GET /user/userinfo（对齐后端 UserInfoVO 13 字段）
   返回原始字段归一化成前端展示口径：
   gender 1/2 → 男/女；grade 1-24、version 0-8 保持编码（页面自己解码）；
   subjectGoal JSON 字符串 → [{name,on,target}]（解析失败兜底空数组）
   ============================================================ */
const GENDER_LABEL = { 1: '男', 2: '女' };

function normalizeMe(d) {
  let subjects = [];
  if (typeof d.subjectGoal === 'string' && d.subjectGoal) {
    try {
      const arr = JSON.parse(d.subjectGoal);
      if (Array.isArray(arr)) {
        subjects = arr
          .filter((s) => s && s.name)
          .map((s) => ({ name: String(s.name), on: s.on !== false, target: String(s.target ?? '') }));
      }
    } catch (e) { /* subjectGoal 不是合法 JSON：按无目标处理，不让坏数据炸页面 */ }
  }
  return {
    account:   d.account || '',
    nickname:  d.nickname || '',
    realName:  d.realName || '',
    signature: d.signature || '',
    gender:    GENDER_LABEL[d.gender] || '',
    grade:     (typeof d.grade === 'number') ? d.grade : null,
    version:   (typeof d.version === 'number') ? d.version : null,
    subjects,
    dailyCount: (typeof d.dayCount === 'number' && d.dayCount > 0) ? d.dayCount : null,
    school:    d.school || '',
    className: d.className || '',
    avatar:    d.avatar || '',
    activated: !!d.activated
  };
}

export async function fetchMe() {
  let body = null;
  try {
    const res = await fetch('/user/userinfo', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
  if (!body || body.code !== 200 || !body.data) {
    return { ok: false, msg: (body && body.message) || '获取个人信息失败' };
  }
  return { ok: true, data: normalizeMe(body.data) };
}

/* ============================================================
   科目表：GET /user/subject/list → [{id, subjectName}]
   归一化成科目名数组；空表 / 未登录 / 网络异常都按失败处理，
   调用方回落默认九科，界面不缺功能
   ============================================================ */
export async function fetchSubjects() {
  let body = null;
  try {
    const res = await fetch('/user/subject/list', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, list: [] };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, list: [] };
  }
  const list = body.data
    .map((s) => (s && s.subjectName) ? String(s.subjectName) : '')
    .filter(Boolean);
  return { ok: list.length > 0, list };
}

/* ============================================================
   考试成绩：GET /user/exams/list + POST /user/exams/add
   —— 后端一条记录 = 一科一次成绩：examName=科目名（来自科目表）、
      examScore=分数字符串、examTime=LocalDateTime（无全局配置，
      Jackson 默认 ISO 格式 "2026-11-11T00:00:00"）
   —— 折线图口径：按 examTime 的日期分组，一天一条 {name, date, s:{科目:分}}
   —— 后端校验：examName/examScore 非空、examTime 不得晚于当前时间（411=FAIL_TIME）
   ============================================================ */
export async function fetchExams() {
  let body = null;
  try {
    const res = await fetch('/user/exams/list', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, list: [] };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, list: [] };
  }
  const list = body.data.map((x) => ({
    id: x && x.id,
    name: (x && x.examName) ? String(x.examName) : '',
    score: (x && x.examScore != null) ? String(x.examScore) : '',
    date: (x && x.examTime) ? String(x.examTime).slice(0, 10) : ''
  })).filter((x) => x.name && x.date && x.score !== '');
  return { ok: true, list };
}

export async function addExam(name, score, date) {
  let body = null;
  try {
    const res = await fetch('/user/exams/add', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        examName: name,
        examScore: String(score),
        examTime: date + 'T00:00:00'          /* LocalDateTime 默认按 ISO 解析 */
      })
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常，成绩没有保存' };
  }
  if (!body || body.code !== 200) {
    const msg = (body && body.code === 411) ? '考试日期不能是未来的时间'
      : (body && body.message && body.message !== 'fail') ? body.message
      : '保存失败，请稍后再试';
    return { ok: false, msg };
  }
  return { ok: true };
}

/* ============================================================
   记录模块三接口（对齐后端 UserPostTagController / UserMediaController /
   UserPostController）
   ============================================================ */

/* 记录分类：GET /user/post_tag/list → PostTagGetVO[{id, tagName}]
   —— 空 tag 表：Service 返回 null，Controller 会走 fail 分支（后端待修） */
export async function fetchPostTags() {
  let body = null;
  try {
    const res = await fetch('/user/post_tag/list', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, list: [] };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, list: [] };
  }
  const list = body.data
    .map((t) => (t && t.id != null && (t.tagName || t.name))
      ? { id: t.id, name: String(t.tagName || t.name) }
      : null)
    .filter(Boolean);
  return { ok: list.length > 0, list };
}

/* ============================================================
   阅读 · 书目分类 / 书单 / 在读进度
   ------------------------------------------------------------
   契约（后端待补，前端先按此探测，失败回落本地演示书单）：
   ① GET  /user/book_tag/book_tag → [{id, tagName}]（UserBookTagController 已有，失败回落本地演示书单）
   ② POST /user/book/list     body {lastBookId, size, bookTagId} → List<BookVO>
      BookVO = {id, bookName, cover, author, bookTagId, tagName, grade,
                unitName, chapterCount, description}；id desc 游标，hasMore = length === size
   ③ GET  /user/book/reading  → {bookId, bookName, cover, unitName, chapterCount, done} | null
      （后端还没有阅读进度表；null = 没有在读，接口失败 = 探测不了）
   ============================================================ */

/* book 表行 → 卡片模型：字段取舍见 ReadingView 书架卡片注释 */
function normalizeBook(b) {
  if (!b || b.id == null || !b.bookName) return null;
  return {
    id: b.id,
    name: String(b.bookName),
    cover: b.cover || '',
    author: b.author || '匿名',
    tagId: (b.bookTagId != null) ? b.bookTagId : null,
    tagName: b.tagName || '',
    grade: b.grade || 0,                       /* 0 = 不限年级 */
    unitName: b.unitName || '章',
    chapters: b.chapterCount || 0,
    desc: b.description || ''
  };
}

/* 书目分类：GET /user/book_tag/book_tag → [{id, tagName}]（与记录分类 post_tag 同形状、不同资源） */
export async function fetchBookTags() {
  let body = null;
  try {
    const res = await fetch('/user/book_tag/book_tag', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, list: [] };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, list: [] };
  }
  const list = body.data
    .map((t) => (t && t.id != null && (t.tagName || t.name))
      ? { id: t.id, name: String(t.tagName || t.name) }
      : null)
    .filter(Boolean);
  return { ok: list.length > 0, list };
}

/* 书单：POST /user/book/list（游标分页，同 post/list 的用法） */
export async function fetchBookList({ lastId = null, size = 8, tagId = null } = {}) {
  let body = null, status = 0;
  try {
    const res = await fetch('/user/book/list', {
      method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ lastBookId: lastId, size, bookTagId: tagId })
    });
    status = res.status;
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, list: [], msg: '网络异常' };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, list: [], msg: (body && body.message) || ('接口异常（HTTP ' + status + '）') };
  }
  const list = body.data.map(normalizeBook).filter(Boolean);
  return {
    ok: true, list,
    lastId: list.length ? list[list.length - 1].id : lastId,
    hasMore: list.length === size
  };
}

/* 当前在读书籍：GET /user/book/current_read_book
   CurrentReadBookVO = {bookId, chapterId, sortId, bookName, cover, author, tagName,
                        grade, unitName, chapterCount, description, lastReadTime}
   —— 后端无书记录时返回**空对象（全 null）**：统一归一化成 null，别让调用方判 bookName
   —— sortId = 最后读到的章节序号（进度分子）；chapterId = 那一章的 id（续读定位） */
export async function fetchCurrentReadBook() {
  let body = null;
  try {
    const res = await fetch('/user/book/current_read_book', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, book: null, msg: '网络异常' };
  }
  if (!body || body.code !== 200) {
    return { ok: false, book: null, msg: (body && body.message) || '在读书籍获取失败' };
  }
  const d = body.data;
  if (!d || d.bookId == null) return { ok: true, book: null };
  return {
    ok: true,
    book: {
      bookId: d.bookId,
      chapterId: d.chapterId || 0,
      sortId: d.sortId || 0,
      bookName: d.bookName || '',
      cover: d.cover || '',
      author: d.author || '',
      tagName: d.tagName || '',
      grade: d.grade || 0,
      unitName: d.unitName || '章',
      chapterCount: d.chapterCount || 0,
      description: d.description || '',
      lastReadTime: d.lastReadTime || '',
      done: d.done != null ? d.done : null   /* 后端真值：已读完章数；null = 老接口没这个字段 */
    }
  };
}

/* 兼容旧调用：在读进度（reading.done = sortId，口径与章节序号一致） */
export async function fetchReadingProgress() {
  const r = await fetchCurrentReadBook();
  if (!r.ok) return { ok: false, reading: null };
  if (!r.book) return { ok: true, reading: null };
  const b = r.book;
  return {
    ok: true,
    reading: {
      bookId: b.bookId, bookName: b.bookName, cover: b.cover,
      unitName: b.unitName, chapterCount: b.chapterCount,
      done: Math.min(b.sortId, b.chapterCount || b.sortId),
      chapterId: b.chapterId, sortId: b.sortId
    }
  };
}

/* 切换在读：POST /user/book/change_current_read
   ⚠️ 后端 changeCurrentRead(Long bookId) 没有 @RequestBody → **query 参数绑定**，
   发 JSON body 会 400（参数绑定失败）。返回 Boolean */
export async function changeCurrentRead(bookId) {
  try {
    const res = await fetch('/user/book/change_current_read?bookId=' + encodeURIComponent(bookId), {
      method: 'POST', credentials: 'same-origin'
    });
    const body = await res.json().catch(() => null);
    if (!body || body.code !== 200) {
      return { ok: false, msg: (body && body.message) || '切换在读失败' };
    }
    return { ok: true, done: !!body.data };
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
}

/* 记录读完一章：POST /user/book/read_chapter（JSON {bookId, chapterId, sortId}）
   —— user_chapter_read 有 uk_user_chapter(user_id, chapter_id)：重复读同一章后端应
      ON DUPLICATE KEY 处理；没处理会 500（见后端问题清单 #7），前端按失败告警不阻塞阅读 */
export async function markChapterRead({ bookId, chapterId, sortId }) {
  try {
    const res = await fetch('/user/book/read_chapter', {
      method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ bookId, chapterId, sortId })
    });
    const body = await res.json().catch(() => null);
    if (!body || body.code !== 200) {
      return { ok: false, msg: (body && body.message) || '阅读记录提交失败' };
    }
    return { ok: true };
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
}

/* 章节目录（游标分页）：POST /user/chapter/list {bookId, size, lastSortId}（游标是 sort_id，不是 id）
   ChapterGetVO = {id, sortId, title, description, content(列表不查= null),
                   chapter_problem_id(后端 BeanUtils 蛇形拷贝 bug 恒 null), createTime, updateTime}
   显示序号 = 列表下标现算（sort_id 留洞不重排，见 2026-11-13 口径）；
   hasMore = 条数 === size，下一页游标 = 本页最后一条 id（sort_id 与 id 同向单调） */
export async function fetchChapterList({ bookId, lastSortId = null, size = 20 } = {}) {
  let body = null, status = 0;
  try {
    const res = await fetch('/user/chapter/list', {
      method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ bookId, size, lastSortId })
    });
    status = res.status;
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, list: [], msg: '网络异常' };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, list: [], msg: (body && body.message) || ('接口异常（HTTP ' + status + '）') };
  }
  const list = body.data.map((c) => (!c || c.id == null) ? null : ({
    id: c.id,
    sortId: c.sortId != null ? c.sortId : null,
    title: c.title || '',
    desc: c.description || '',
    qid: c.chapter_problem_id || c.chapterProblemId || null,   /* 蛇形/驼峰都兜一下 */
    read: !!c.readState                                          /* 后端逐章下发：true = 已读完 */
  })).filter(Boolean);
  const last = list.length ? list[list.length - 1] : null;
  /* 游标用 sortId（uk_ch(book_id,sort_id) 唯一）；后端 sortId 缺失时退回 id 兜底 */
  return {
    ok: true, list,
    lastId: last ? last.id : null,
    lastSortId: last ? (last.sortId != null ? last.sortId : lastSortId) : lastSortId,
    hasMore: list.length === size
  };
}

/* 章节详情（正文）：GET /user/chapter/get_info?id=
   ChapterInfoVO = {sort_id, book_id, title, description, content, chapter_problem_id}（蛇形字段）
   content 是纯文本，空行分段（段内单换行交给 CSS/模板折叠） */
export async function fetchChapterInfo(id) {
  let body = null;
  try {
    const res = await fetch('/user/chapter/get_info?id=' + encodeURIComponent(id), {
      credentials: 'same-origin'
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, ch: null, msg: '网络异常' };
  }
  if (!body || body.code !== 200 || !body.data) {
    return { ok: false, ch: null, msg: (body && body.message) || '章节获取失败' };
  }
  const d = body.data;
  return {
    ok: true,
    ch: {
      title: d.title || '',
      desc: d.description || '',
      content: d.content || '',
      qid: d.chapter_problem_id || null
    }
  };
}

/* 弹幕列表：GET /user/danmaku/list?bookId=
   DanmakuGetListVO = {id, content, avatar, nickname}（avatar/nickname 由后端 join 用户表填充）
   注意：VO 不带时间 —— 前端 meta 传 '' 显式不显示日期 */
export async function fetchDanmakuList(bookId) {
  try {
    const res = await fetch('/user/danmaku/list?bookId=' + encodeURIComponent(bookId), {
      credentials: 'same-origin'
    });
    const body = await res.json().catch(() => null);
    if (!body || body.code !== 200 || !body.data) {
      return { ok: false, list: [], msg: (body && body.message) || '弹幕获取失败' };
    }
    const list = (body.data || []).map((d) => (!d || d.content == null) ? null : ({
      id: d.id,
      t: String(d.content || ''),
      av: d.avatar || '',
      na: d.nickname || '',
      meta: ''
    })).filter(Boolean);
    return { ok: true, list };
  } catch (e) {
    return { ok: false, list: [], msg: '网络异常' };
  }
}

/* 发弹幕：POST /user/danmaku/add（@RequestBody JSON {bookId, content}）→ Boolean
   后端从登录态取 userId；成功后前端本地 append 快照即可（列表重拉时会带出正式 VO） */
export async function addDanmaku(bookId, content) {
  try {
    const res = await fetch('/user/danmaku/add', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ bookId: bookId, content: content })
    });
    const body = await res.json().catch(() => null);
    if (!body || body.code !== 200) {
      return { ok: false, msg: (body && body.message) || '弹幕发送失败' };
    }
    if (!body.data) return { ok: false, msg: '弹幕未写入' };
    return { ok: true };
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
}

/* 记录图片：POST /user/media/upload（multipart，字段名 file）→ {id, url}
   —— 后端校验 image/* 与 trai.media.save_photo_size，存盘 + media 表入库
   —— 返回的 url 是干净路径 /media/<uuid>.<后缀>，直接进 content_delta / cover */
export async function uploadMedia(file) {
  if (!file) return { ok: false, msg: '没有要上传的图片' };
  if (!/^image\//.test(file.type || '')) return { ok: false, msg: '只能上传图片文件' };
  if (file.size > 8 * 1024 * 1024) return { ok: false, msg: '图片不能超过 8MB' };

  const fd = new FormData();
  fd.append('file', file);

  let body = null;
  try {
    const res = await fetch('/user/media/upload', {
      method: 'POST',
      credentials: 'same-origin',   /* 不设 Content-Type，浏览器自己带 multipart 边界 */
      body: fd
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常，图片没有上传' };
  }
  if (!body || body.code !== 200 || !body.data || !body.data.url) {
    return { ok: false, msg: (body && body.message && body.message !== 'fail')
      ? body.message : '图片上传失败，请重试' };
  }
  return { ok: true, id: body.data.id, url: String(body.data.url) };
}

/* 发布记录：POST /user/post/publish（PostPublishDTO 7 字段）
   —— title / plainText / wordCount>0 后端必填必校验
   —— cover：JSON 列，传 url 数组的 JSON 串（如 '["/media/a.png"]'）；
      没有勾选卡片图传 null（JSON 列插空串 '' 会报 Invalid JSON text）
   —— visibility：0 公开（全部可见）/ 1 仅自己（两档口径 2026-11-12 定，对齐 PostPO 注释）
   —— delta 里图片必须已换成 /media URL（发布页先经 uploadMedia 替换） */
export async function publishPost(form) {
  let body = null;
  try {
    const res = await fetch('/user/post/publish', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        postTagId:    form.postTagId,
        title:        form.title,
        contentDelta: form.contentDelta,
        plainText:    form.plainText,
        wordCount:    form.wordCount,
        cover:        Array.isArray(form.cover) ? JSON.stringify(form.cover) : null,
        visibility:   form.visibility
      })
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常，记录没有发布' };
  }
  if (!body || body.code !== 200) {
    return { ok: false, msg: (body && body.message && body.message !== 'fail')
      ? body.message : '发布失败，内容还留在编辑器里，请重试' };
  }
  return { ok: true };
}

/* ============================================================
   头像：POST /user/avatar（multipart，字段名必须叫 file）
   —— 后端固定存 /media/<account>.png（覆盖写，DB 由建档时预设，接口不更新）
   —— 响应 data = "/media/xj0001.png"。URL 永不变，重复上传要加时间戳破浏览器缓存
   —— 前端传原始 jpg/png 即可，不预压成 webp（后端转码 ImageIO 不认 webp）
   ============================================================ */
export async function uploadAvatar(file) {
  if (!file) return { ok: false, msg: '请先选择图片' };
  if (!/^image\//.test(file.type || '')) return { ok: false, msg: '只能上传图片文件' };
  if (file.size > 5 * 1024 * 1024) return { ok: false, msg: '图片不能超过 5MB' };

  const fd = new FormData();
  fd.append('file', file);

  let body = null;
  try {
    const res = await fetch('/user/avatar', {
      method: 'POST',
      credentials: 'same-origin',   /* 不设 Content-Type，浏览器自己带 multipart 边界 */
      body: fd
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常，请稍后再试' };
  }
  if (!body || body.code !== 200 || !body.data) {
    return { ok: false, msg: (body && body.message) || '头像上传失败' };
  }

  /* 成功：同步会话缓存，顶栏/个人中心立即换新头像。
     时间戳破缓存——文件名恒定，不加的话浏览器继续用旧图 */
  const url = body.data + '?t=' + Date.now();
  if (auth.user && !auth.user.guest) {
    const user = Object.assign({}, auth.user, { avatar: url });
    setSession(user);
    auth.user = user;
  }
  return { ok: true, url };
}

/* ============================================================
   修改资料：POST /user/updateInfo（对齐后端 UserUpdateVO，部分提交）
   —— 编辑页只传改动过的字段；传了的键才编码进 payload：
      gender 男/女/不填 → 1/2/0（0 是合法值）；年级+学期 → 1-24；教材 → 0-8；
      subjectGoal 只含勾选科 [{name,target}] JSON 字符串
   —— 没传的字段后端 <if test="!= null"> 跳过，DB 原值不动
   —— avatar 只在本次上传过新头像时传（干净路径，不带 ?t=）
   ============================================================ */
const VERSIONS = ['人教版', '北师大版', '苏教版', '青岛版（六三制）', '青岛版（五四制）',
                  '西师版', '沪教版', '冀教版', '湘教版'];
const GENDER_CODE = { '男': 1, '女': 2, '不填': 0 };

export async function updateMe(form) {
  /* 部分提交：编辑页只传改动过的字段（undefined 的键不进 payload），
     后端动态 SQL <if test="!= null"> 跳过没传的，DB 原值不动 */
  const payload = {};
  if (form.nickname  !== undefined) payload.nickname  = String(form.nickname).trim();
  if (form.realName  !== undefined) payload.realName  = String(form.realName).trim();
  if (form.gender    !== undefined) payload.gender    = GENDER_CODE[form.gender] ?? 0;
  if (form.signature !== undefined) payload.signature = String(form.signature).trim();
  if (form.grade !== undefined || form.term !== undefined) {
    const gi = GRADE_NAMES.indexOf(form.grade);
    const gradeCode = gi >= 0 ? gi * 2 + (form.term === '下学期' ? 2 : 1) : 0;
    if (gradeCode < 1 || gradeCode > 24) return { ok: false, msg: '年级数据异常，请重新选择' };
    payload.grade = gradeCode;
  }
  if (form.textbook !== undefined) {
    const vi = VERSIONS.indexOf(form.textbook);
    if (vi < 0) return { ok: false, msg: '教材版本数据异常，请重新选择' };
    payload.version = vi;
  }
  if (form.dailyCount !== undefined) {
    const dc = parseInt(form.dailyCount, 10);
    if (!(dc > 0)) return { ok: false, msg: '每日题量数据异常' };
    payload.dayCount = dc;
  }
  if (form.school    !== undefined) payload.school    = String(form.school).trim();
  if (form.className !== undefined) payload.className = String(form.className).trim();
  if (form.subjects  !== undefined) {
    payload.subjectGoal = JSON.stringify(
      form.subjects
        .filter((s) => s && s.name && s.on)
        .map((s) => ({ name: s.name, target: String(s.target ?? '') }))
    );
  }
  if (form.avatarPath) payload.avatar = form.avatarPath;

  if (!Object.keys(payload).length) return { ok: false, msg: '没有需要保存的修改' };

  let body = null, httpStatus = 0;
  try {
    const res = await fetch('/user/updateInfo', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify(payload)
    });
    httpStatus = res.status;
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常，请稍后再试' };
  }
  if (!body || body.code !== 200 || body.data !== true) {
    if (httpStatus === 401) return { ok: false, msg: '登录已过期，请重新登录后再保存', expired: true };
    /* 后端异常兜底时 message 只有 "fail"，别把这种占位文案直接怼给用户 */
    const m = (body && body.message) || '';
    return { ok: false, msg: (!m || m === 'fail') ? '保存失败，请稍后再试' : m };
  }

  /* 成功：同步会话缓存，顶栏昵称/头像立即刷新 */
  if (auth.user && !auth.user.guest) {
    const name = payload.nickname || auth.user.name;
    const nu = Object.assign({}, auth.user, {
      name,
      initial: name.slice(0, 1).toUpperCase(),
      avatar: form.avatarPath ? form.avatarPath + '?t=' + Date.now() : auth.user.avatar
    });
    setSession(nu);
    auth.user = nu;
  }
  return { ok: true };
}

export function signOut() {
  clearSession();
  stDel(SCORES_KEY);            /* 成绩缓存同样跨账号，登出一并作废 */
  auth.user = null;
}

/* ============================================================
   记录流（lastPostId 游标分页）：POST /user/post/list（JSON body）
   —— 后端 @PostMapping + @RequestBody PostGetDTO{lastPostId,size,postTagId}，
      lastPostId/postTagId 可为 null（首页不带游标）
   —— 返回 PostGetVO：avatar/nickname/id/postTagId/tagName/contentDelta/
      title/plainText/wordCount/cover/likeCount/commentCount/createTime/likeState
      （tagName/likeState 后端 todo 中，前端有兜底：tag 按 postTagId 映射、
       likeState 缺省 false，后端补上后无需改前端）
   —— 游标口径：首页 lastPostId 不传；下一页传上一页最后一条的 id；
      hasMore 由前端判 list.length === size
   ============================================================ */
export async function fetchFeedList({ lastId = null, size = 6, tagId = null } = {}) {
  let body = null;
  let status = 0;
  try {
    const res = await fetch('/user/post/list', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify({ lastPostId: lastId, size, postTagId: tagId })
    });
    status = res.status;
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常', status: 0 };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, msg: (body && body.message) || '记录列表获取失败', status };
  }
  return { ok: true, list: body.data };
}

/* ============================================================
   我的记录：POST /user/post/my（JSON body，PostGetMeDTO 同构）
   —— 入参 {lastPostId, size(1–50), postTagId}，只查自己（含仅自己可见）
   —— 出参 PostGetMeVO{avatar, nickname, myPosts[]}：头像昵称只有一份，
      条目里不带 avatar/nickname（调用方合并后再归一化）
   —— 条目字段与首页 PostGetVO 同构，多一个 visibility(0 公开/1 仅自己)
   ============================================================ */
export async function fetchMyPostList({ lastId = null, size = 20, tagId = null } = {}) {
  let body = null;
  let status = 0;
  try {
    const res = await fetch('/user/post/my', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify({ lastPostId: lastId, size, postTagId: tagId })
    });
    status = res.status;
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常', status: 0 };
  }
  const data = (body && body.code === 200) ? body.data : null;
  if (!data || !Array.isArray(data.myPosts)) {
    /* body 解不出 JSON（典型：后端没起，vite 代理 500 的 text/html）时
       message 不可用 —— 把 HTTP 状态拼进文案，页面才知道该喊人起后端 */
    const raw = (body && body.message && body.message !== 'fail') ? body.message : '';
    const why = status === 0 ? '网络异常' : ('接口异常（HTTP ' + status + '）');
    return { ok: false, msg: raw || ('我的记录获取失败 · ' + why), status, unauth: status === 401 };
  }
  return {
    ok: true,
    avatar: data.avatar || '',
    nickname: data.nickname || '',
    list: data.myPosts
  };
}

/* 编辑 / 改可见范围：POST /user/post/update（PostUpdateMyDTO，null 字段不更新）
   —— 只改权限就传 {id, visibility}；visibility：0 公开 / 1 仅自己
   —— cover 是 JSON 数组串；想清空封面必须传 '[]'（传 null 后端当「不改」） */
export async function updateMyPost(form) {
  let body = null;
  try {
    const res = await fetch('/user/post/update', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify({
        id:           form.id,
        postTagId:    form.postTagId != null ? form.postTagId : null,
        contentDelta: form.contentDelta != null ? form.contentDelta : null,
        title:        form.title != null ? form.title : null,
        plainText:    form.plainText != null ? form.plainText : null,
        wordCount:    form.wordCount != null ? form.wordCount : null,
        cover:        form.cover !== undefined ? form.cover : null,
        visibility:   form.visibility != null ? form.visibility : null
      })
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
  const ok = !!(body && body.code === 200 && body.data === true);
  return { ok, msg: ok ? '' : ((body && body.message && body.message !== 'fail') ? body.message : '保存失败') };
}

/* 删除（软删 state=1）：POST /user/post/delete?id= */
export async function deleteMyPost(id) {
  let body = null;
  try {
    const res = await fetch('/user/post/delete?id=' + encodeURIComponent(id), {
      method: 'POST',
      credentials: 'same-origin'
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
  const ok = !!(body && body.code === 200 && body.data === true);
  return { ok, msg: ok ? '' : ((body && body.message && body.message !== 'fail') ? body.message : '删除失败') };
}

/* 点赞 / 取消点赞：POST /user/likes/like | /cancel（参数走 query，非 body） */
export async function likePost(postId) {
  return postLikeAction('/user/likes/like', postId);
}
export async function cancelPostLike(postId) {
  return postLikeAction('/user/likes/cancel', postId);
}
async function postLikeAction(url, postId) {
  let body = null;
  try {
    const res = await fetch(url + '?postId=' + encodeURIComponent(postId), {
      method: 'POST',
      credentials: 'same-origin'
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
  if (!body || body.code !== 200 || body.data !== true) {
    return { ok: false, msg: (body && body.message) || '操作失败' };
  }
  return { ok: true };
}

/* 评论列表：POST /user/comments/get {postId}
   —— CommentsGetVO：id/avatar/nickname/rootId/replyId/replyUserId/content/
      replyCount/createTime/me（me=true=我发的评论，卡片渲染「我」徽标） */
export async function fetchComments(postId) {
  let body = null;
  try {
    const res = await fetch('/user/comments/get', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify({ postId })
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
  if (!body || body.code !== 200 || !Array.isArray(body.data)) {
    return { ok: false, msg: (body && body.message) || '评论获取失败' };
  }
  return { ok: true, list: body.data };
}

/* 发评论：POST /user/comments/comment
   —— rootId=-1 根评论；回复时 rootId=所属根评论 id、replyId=被回复评论 id、
      replyUserId=被回复评论作者 id（两者都必传，后端强校验） */
export async function addComment(postId, rootId, replyId, replyUserId, content) {
  let body = null;
  try {
    const res = await fetch('/user/comments/comment', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify({ postId, rootId, replyId, replyUserId, content })
    });
    body = await res.json().catch(() => null);
  } catch (e) {
    return { ok: false, msg: '网络异常' };
  }
  if (!body || body.code !== 200 || body.data !== true) {
    return { ok: false, msg: (body && body.message) || '评论发送失败' };
  }
  return { ok: true };
}
