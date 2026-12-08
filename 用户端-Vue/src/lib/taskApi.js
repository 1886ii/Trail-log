/* ============================================================
   每日任务 · 用户端 API 层
   ------------------------------------------------------------
   · GET /user/task/today          今天的任务（一人一天一行）
   · GET /user/task/detail?id=     任务详情（只能看自己的）
   ------------------------------------------------------------
   风格同 essayApi.js：fetch + code===200 判定；失败/未发布返回
   ok:false 或 task:null，页面显示空状态，不回落本地演示假数据。
   后端 task.opt = { "任务类型id或名": {任务} }，解析后 items 保序。
   ============================================================ */

function good(body) { return !!(body && body.code === 200); }

/* 后端 item（JSON 对象）→ 页面任务行结构 */
function itemOf(o) {
  if (!o || typeof o !== 'object') return null;
  const inner = (o.opt && typeof o.opt === 'object') ? o.opt : {};
  return {
    tid: o.tid != null ? +o.tid : null,
    title: o.title || o.tname || '任务',
    subject: o.subject || '',
    kp: o.kp || '',
    detail: o.detail || '',
    minutes: +(o.minutes || 0),
    due: o.due || '',
    note: o.note || '',
    done: !!o.done,
    count: +(o.count || 0),
    /* 明细区（点开看细节）：题单/词单/计算等都收在里层 opt */
    opt: inner
  };
}

/* TaskVO → { id, date, items, finishedCount } */
function taskOf(vo) {
  if (!vo || vo.id == null) return null;
  return {
    id: vo.id,
    date: vo.taskTime || '',
    finishedCount: +(vo.finishedCount || 0),
    items: (Array.isArray(vo.items) ? vo.items : []).map(itemOf).filter(Boolean)
  };
}

async function get(path) {
  const res = await fetch(path, { credentials: 'same-origin' });
  return res.json().catch(() => null);
}

/* ---------- 今天的任务 ---------- */
export async function fetchTodayTask() {
  let body = null;
  try { body = await get('/user/task/today'); } catch (e) { return { ok: false, task: null }; }
  if (!good(body)) return { ok: false, task: null };       // 401/403/未发布 → 回落本地
  return { ok: true, task: taskOf(body.data) };
}

/* ---------- 任务详情（后端与 today 同构，详情取 items 全量 + 里层 opt） ---------- */
export async function fetchTaskDetail(id) {
  if (id == null) return { ok: false, task: null };
  let body = null;
  try { body = await get('/user/task/detail?id=' + encodeURIComponent(id)); } catch (e) { return { ok: false, task: null }; }
  if (!good(body) || !body.data) return { ok: false, task: null };
  return { ok: true, task: taskOf(body.data) };
}

/* ---------- 回写每日任务完成情况 ----------
   POST /user/task/finish {taskId, finishedCount}
   finishedCount = 当天已完成条目数（绝对值，后端幂等覆盖不累加）。
   fire-and-forget：断网不影响本地勾选，下次勾选自然重写。 */
export async function finishTask(taskId, finishedCount) {
  if (taskId == null) return { ok: false };
  const body = await get2('/user/task/finish', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ taskId: +taskId, finishedCount: Math.max(0, +(finishedCount || 0)) })
  });
  return { ok: good(body) };
}

async function get2(path, opt) {
  try {
    const res = await fetch(path, Object.assign({ credentials: 'same-origin' }, opt || {}));
    return await res.json().catch(() => null);
  } catch (e) { return null; }
}

/* ---------- 当日完成项集合（跨页共享） ----------
   finished_count 是「当天已完成条目数」的绝对值，DailyView 勾选与
   WordsView 默写全对分属两页，用同一个 localStorage 集合对齐计数：
   xj-finish-<date> = [tid...]。演示模式（无 tid）不写。 */
export function doneTidsPush(dateStr, tid, on) {
  if (tid == null) return -1;
  let list;
  try { list = JSON.parse(localStorage.getItem('xj-finish-' + dateStr) || '[]'); }
  catch (e) { list = []; }
  const arr = Array.isArray(list) ? list.filter((x) => x != null) : [];
  const i = arr.indexOf(+tid);
  if (on && i < 0) arr.push(+tid);
  if (!on && i >= 0) arr.splice(i, 1);
  try { localStorage.setItem('xj-finish-' + dateStr, JSON.stringify(arr)); } catch (e) { /* 忽略 */ }
  return arr.length;
}

export function doneTidsRead(dateStr) {
  try {
    const arr = JSON.parse(localStorage.getItem('xj-finish-' + dateStr) || '[]');
    return Array.isArray(arr) ? arr : [];
  } catch (e) { return []; }
}

/* ---------- 学习活跃度（个人页热力图） ----------
   GET /user/task/active_days?days=182 → [{day:'2026-11-30', cnt:5}, ...]
   数据源 task_finished（完成任务数，不是作答流水）；
   拉回转 Map<'YYYY-MM-DD', n>，页面按天查；失败 ok:false。
   注意：必须是 Map（页面统一用 map.get），不能返回普通对象。 */
export async function fetchActiveDays(days) {
  let body = null;
  try { body = await get('/user/task/active_days?days=' + (days || 182)); } catch (e) { return { ok: false, map: null }; }
  if (!good(body) || !Array.isArray(body.data)) return { ok: false, map: null };
  const map = new Map();
  for (const r of body.data) {
    if (r && r.day) map.set(r.day, Math.max(0, +(r.cnt || 0)));
  }
  return { ok: true, map };
}
