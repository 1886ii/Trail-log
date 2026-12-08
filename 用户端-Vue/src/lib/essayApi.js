/* ============================================================
   作文模块 · 用户端 API 层
   ------------------------------------------------------------
   · GET  /user/essay/list             作文任务列表
   · GET  /user/essay/detail?essayId=  作文详情（题目+我的作答）
   · POST /user/essay/submit           提交作文（AI 审核 TODO 占位）
   · GET  /user/essay/featured         佳作库
   ------------------------------------------------------------
   风格同 session.js：fetch + code===200 判定；作文任务/佳作墙失败都返回空
   列表（不回落任何演示数据，空 = 空状态）。
   归一化函数把后端 VO 转成页面既有结构，Vue 模板改动最小。
   ============================================================ */

function good(body) { return !!(body && body.code === 200); }

/* ---------- 任务列表 ---------- */
export async function fetchEssayTasks() {
  let body = null;
  try {
    const res = await fetch('/user/essay/list', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) { return { ok: false, list: [] }; }
  if (!good(body) || !Array.isArray(body.data)) return { ok: false, list: [] };
  const list = body.data.map(taskOf).filter(Boolean);
  return { ok: true, list };
}

function taskOf(vo) {
  if (!vo || vo.essayId == null) return null;
  return {
    id: 'e' + vo.essayId,
    essayId: vo.essayId,
    problemId: vo.problemId,
    title: vo.title || '',
    subject: vo.subjectName || '',
    genre: '',
    meta: vo.minWords ? ('不少于 ' + vo.minWords + ' 字') : '',
    due: vo.dueTime ? ('截止 ' + vo.dueTime) : '',
    step: vo.step || 1,
    score: vo.score || 0,
    state: vo.state || 'todo',
    closed: !!vo.closed
  };
}

/* ---------- 作文详情 ---------- */
export async function fetchEssayDetail(essayId) {
  if (!essayId) return { ok: false, detail: null };
  let body = null;
  try {
    const res = await fetch('/user/essay/detail?essayId=' + encodeURIComponent(essayId),
      { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) { return { ok: false, detail: null }; }
  if (!good(body) || !body.data) return { ok: false, detail: null };
  return { ok: true, detail: detailOf(body.data) };
}

function splitLines(s) {
  if (!s) return [];
  return String(s).split(/[\n\r；;]/).map((x) => x.trim()).filter(Boolean);
}
function pointsOf(s) {
  if (!s) return [];
  try {
    const arr = JSON.parse(s);
    if (Array.isArray(arr)) return arr.map(String).filter(Boolean);
  } catch (e) { /* 非 JSON 按文本行拆 */ }
  return splitLines(s);
}
function dueState(state) {
  if (state === 'done') return 'done';
  if (state === 'audit') return 'submitted';
  if (state === 'closed') return 'closed';   // 到点自动结束：未提交且已截止
  return 'open';
}

function detailOf(vo) {
  const pts = pointsOf(vo.scorePoints);
  const need = vo.minWords || 0;
  return {
    real: true,
    essayId: vo.essayId,
    problemId: vo.problemId,
    title: vo.title || '',
    subject: vo.subjectName || '',
    genre: '',
    unit: '字',
    need,
    prompt: {
      lead: vo.title || '',
      pointsTitle: '写作要求：',
      points: pts,
      notes: vo.analysis || ''
    },
    req: {
      words: need ? ('不少于 ' + need + ' 字') : '不限',
      minutes: '—',
      focus: ''
    },
    due: {
      state: dueState(vo.state),
      label: vo.dueTime || '',
      note: vo.state === 'closed' ? '已截止 · 本次作文已结束' : ''
    },
    guide: vo.enableGuide ? pts.map((p) => [p, '']) : [],
    // 已截止且未提交：进入只读写作页（看题但不能提交），不走结果页
    closed: vo.state === 'closed',
    start: vo.state === 'todo' || vo.state === 'closed' ? 'write' : 'result',
    audit: vo.state === 'done' ? 'ok' : 'wait',
    score: vo.score || 0,
    mySubmit: vo.submit,
    aiScore: vo.aiScore || 0,
    aiComment: vo.aiComment || '',
    rescore: vo.rescore || 0,
    recomment: vo.recomment || ''
  };
}

/* ---------- 提交（AI 审核 TODO 占位） ---------- */
export async function submitEssay(essayId, submit) {
  let body = null;
  try {
    const res = await fetch('/user/essay/submit', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ essayId, submit })
    });
    body = await res.json().catch(() => null);
  } catch (e) { return { ok: false }; }
  // TODO(AI 审核)：后端落库后由 Spring AI 评阅并回写 ai_score/ai_comment；前端提交即进入「AI 评阅中」。
  return { ok: good(body), recordId: body && body.data };
}

/* ---------- 佳作库（唯一数据源：GET /user/essay/featured；失败/无数据 = 空列表，不回落本地范文） ---------- */
export async function fetchFeatured() {
  let body = null;
  try {
    const res = await fetch('/user/essay/featured', { credentials: 'same-origin' });
    body = await res.json().catch(() => null);
  } catch (e) { return { ok: false, list: [] }; }
  if (!good(body) || !Array.isArray(body.data)) return { ok: false, list: [] };
  return { ok: true, list: body.data.map(workOf).filter(Boolean) };
}

function workOf(vo) {
  if (!vo || vo.id == null) return null;
  const tags = Array.isArray(vo.tags) ? vo.tags : [];
  const content = vo.content || '';
  return {
    id: 'f' + vo.id,
    title: vo.title || '',
    cat: vo.cat || (tags[0] || '佳作'),
    by: vo.author || '',
    time: (vo.createTime || '').slice(0, 10),
    score: vo.wordCount || 0,
    excerpt: content.replace(/\s+/g, ' ').slice(0, 90),
    note: vo.recommend || '',
    full: content.split(/\n+/).filter(Boolean),
    tags
  };
}
