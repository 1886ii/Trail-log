/* ============================================================
   题库 / 作答 · 用户端 API 层
   ------------------------------------------------------------
   · GET  /user/problem/daily     今日题目（后端查 task 取 qids → 查题面，一个接口）
   · POST /user/problem/submit    提交作答（幂等：一天一题一条）
   · GET  /user/problem/records   今日作答流水（含题面回查）
   学生端题目 = 今日任务里管理端布置的那些题，由后端单接口直接返回；
   前端不拼 task/today + by_ids 两步，更不拉全库 /list。
   风格同 essayApi/taskApi：fetch + code===200 判定；失败返 ok:false，
   页面据此显示空状态，绝不回落本地演示假数据。

   后端 ProblemListVO / ProblemAttemptVO 的 options/answer/score_points
   是 JSON 字符串（或已解析对象），这里统一 parse 后转成 qbank.js 的
   item 结构，让答题页 / 报告页复用 QB.grade 判分口径 —— 一套判分，两端一致。
   ============================================================ */

import { plain, cut } from './fmt.js';

function good(body) { return !!(body && body.code === 200); }

async function req(path, opt) {
  try {
    const res = await fetch(path, Object.assign({ credentials: 'same-origin' }, opt || {}));
    return await res.json().catch(() => null);
  } catch (e) { return null; }
}

/* JSON 字符串 → 对象；已是对象原样回 */
function parseJSON(v, fallback) {
  if (v == null) return fallback;
  if (typeof v !== 'string') return v;
  try { return JSON.parse(v); } catch (e) { return fallback; }
}

/* 题干配图：后端 problem.photo 是 JSON 字符串（URL 数组 / dataURL 数组）。
   元素可能是裸字符串，或 {src,url,path,caption} 对象。统一成 {src,caption}。
   管理端上传走 /media/problem/img/...（vite 已代理 /media → 9797，正式版单端口同源直取）。 */
function parsePhotos(raw) {
  const v = parseJSON(raw && raw.photo != null ? raw.photo : null, null);
  const arr = Array.isArray(v) ? v : (v == null ? [] : [v]);
  return arr.map((p, i) => {
    if (typeof p === 'string') return { src: p, caption: '图 ' + (i + 1) };
    if (p && typeof p === 'object') {
      const src = p.src || p.url || p.path || '';
      return src ? { src, caption: p.caption || ('图 ' + (i + 1)) } : null;
    }
    return null;
  }).filter(Boolean);
}

/* 后端题型序号/名称 → qbank 内部 type */
function toType(v) {
  const s = String(v || '');
  if (/选择|choice|单选/.test(s)) return 'choice';
  if (/填空|fill|blank/.test(s)) return 'fill_blank';
  if (/材料|material|阅读/.test(s)) return 'material';
  if (/简答|问答|short|解答/.test(s)) return 'short_answer';
  return 'short_answer';
}

/**
 * 后端题目（ProblemListVO / ProblemAttemptVO）→ qbank item 结构。
 * choice: options [{id:'A'..,text}] + answer:[选项id]
 * fill_blank: blanks [{n,label,accept,mode}] + answer '{{1}}...' 占位在题干里
 * short_answer: rubric [{point,keys,score,required}] 从 score_points 解析
 */
export function toQItem(raw, idx) {
  if (!raw) return null;
  const type = toType(raw.problemTypeName || raw.problemType || raw.type);
  const score = +(raw.score || 5);
  const base = {
    id: 'sv' + raw.id, sid: raw.id,    /* sid = 后端数字主键，提交作答时用 */
    ord: (idx != null ? idx + 1 : 1), type,
    score, stem: raw.problem || '', explanation: raw.analysis || '',
    photos: parsePhotos(raw)          /* 题干配图：后端 photo → 前端可渲染的 {src,caption}[] */
  };
  const opts = parseJSON(raw.options, []);
  const ans = raw.answer == null ? '' : String(raw.answer).trim();

  if (type === 'choice') {
    const arr = Array.isArray(opts) ? opts : [];
    const letters = ['A', 'B', 'C', 'D', 'E', 'F'];
    const options = arr.map((o, i) => ({
      id: (typeof o === 'string' ? letters[i] : (o.id || letters[i])),
      text: (typeof o === 'object' ? (o.text || o.label || o.content || '') : o)
    }));
    /* 后端 answer 可能是 'A' / 'AB' / ['A'] / ['o1'] */
    let picked = Array.isArray(ans) ? ans : (ans ? ans.split(/[,，\s]+/) : []);
    picked = picked.map((p) => String(p).trim().toUpperCase());
    return Object.assign(base, { options, answer: picked });
  }

  if (type === 'fill_blank') {
    /* 后端 answer 形如 '{{1}} 答案A {{2}} 答案B' 或纯文本；题干保留 {{n}} 占位 */
    const blanks = [];
    const re = /\{\{(\d+)\}\}\s*([^\{\}]+)/g;
    let m;
    while ((m = re.exec(ans))) {
      blanks.push({ n: +m[1], label: '空' + m[1], accept: [m[2].trim()], mode: 'strict' });
    }
    if (!blanks.length && ans) blanks.push({ n: 1, label: '空1', accept: [ans], mode: 'strict' });
    return Object.assign(base, { blanks });
  }

  /* 简答/材料：score_points 为 [{point|label, keys:[], score, required}] */
  const pts = parseJSON(raw.score_points || raw.scorePoints, []);
  const rubric = (Array.isArray(pts) ? pts : []).map((p) => ({
    point: p.point || p.label || p.name || '',
    keys: Array.isArray(p.keys) ? p.keys : (p.keyword ? [p.keyword] : []),
    score: +(p.score || 0), required: !!p.required
  }));
  return Object.assign(base, { rubric });
}

/* 后端题 → qbank block（题组；后端一题一组，材料题外层为父题 + subProblems 子题） */
export function toQBlock(raw) {
  if (!raw) return null;
  const type = toType(raw.problemTypeName || raw.problemType || raw.type);
  const base = {
    id: 'sv' + raw.id, type,
    subject: raw.subjectName || raw.subject || '',
    kp: raw.knowledgeTagName || raw.kp || '',
    score: +(raw.score || 5)
  };
  if (type === 'material') {
    /* 材料题：后端父题 problem = 材料正文，子题在 subProblems（VO 已批量组装带回）。
       qbank 的 T4 契约 = block.material{title,paragraphs,source} + block.items[子题...]；
       答题页/错题页都读这两个字段，缺 material 会直接渲染不出来。 */
    const text = String(raw.problem || '').trim();
    const paras = text.split(/\n+/).map((s) => s.trim()).filter(Boolean);
    /* 材料题标题 = 材料正文摘要（列表展示的就是它），不是知识点；
       知识点单独放 block.kp，由「q-meta」行展示，两者不能混。 */
    const firstPara = paras[0] || text;
    const material = {
      title: firstPara ? cut(plain(firstPara), 46) : '阅读材料',
      paragraphs: paras.length ? paras : (text ? [text] : []),
      source: raw.source || '',
      photos: parsePhotos(raw)          /* 材料配图（父题 photo） */
    };
    let subs = Array.isArray(raw.subProblems) ? raw.subProblems.filter(Boolean) : [];
    if (!subs.length) {
      /* 后端子题缺失（老数据只有 subProblemIds / 子题被删）→ 兜底一道简答题，防止空 items 崩渲染 */
      subs = [{ id: 'sub-' + raw.id, problem: '请根据以上材料作答。',
                problemTypeName: '简答题', score: raw.score, score_points: raw.score_points || raw.scorePoints }];
    }
    return Object.assign(base, { material, items: subs.map((sp, i) => toQItem(sp, i)) });
  }
  return Object.assign(base, { items: [toQItem(raw, 0)] });
}

/* ---------- 今日题目：后端单接口直接返回（task 表取 qids → 查题面） ---------- */
export async function fetchDailyProblems() {
  const body = await req('/user/problem/daily');
  if (!good(body) || !Array.isArray(body.data)) return { ok: false, list: [] };
  return { ok: true, list: body.data };
}

/* ---------- 把「今日任务布置的题」注入 QB.bank（保持数组引用，所有依赖 QB 的页面自动生效） ----------
   只调后端 GET /user/problem/daily 一个接口：服务端查 task 取 qids → 查题面返回。
   状态用 getBankState() 暴露给页面：
     srv     = 真题已注入（只此状态允许展示题目）
     empty   = 后端明确返回空（今天没发布题/没选题）→ 空状态，不显示 seed 假题
     offline = 后端没连通 → 同样空状态，不拿假题糊弄
   QBANK 的 seed 数据保留在引擎里（错题本反查历史题仍需要），但列表页不渲染它。
   幂等：只查一次（避免重复覆盖用户正在做的草稿）。 */
let bankHydrated = false;
let bankState = 'idle';   // idle | srv | empty | offline
export function getBankState() { return bankState; }

export async function hydrateBank() {
  if (bankHydrated) return bankState === 'srv';
  bankHydrated = true;                       // 先置锁：并发调用只查一次
  const { ok, list } = await fetchDailyProblems();
  if (ok && list.length) {
    const blocks = list.map(toQBlock).filter(Boolean);
    if (blocks.length) {
      const bank = window.QB.bank;
      bank.splice(0, bank.length, ...blocks); // 原地替换，引用不变
      bankState = 'srv';
      return true;
    }
    bankState = 'empty';                      // 后端有响应但没有可用题
    return false;
  }
  bankState = ok ? 'empty' : 'offline';       // 没发布 / 没连通：都不展示假题
  return false;
}

/* ---------- 提交作答（单题） ----------
   服务端判分：客观题（选择/填空/材料选填）直接比对标准答案；
   主观题（简答等）后端按采分点给原型分，AI 判分在后端预留。
   返回 {ok, vo}：vo.result = {ok, score, max, mode, marks/hits/miss, ...}；
   断网/失败 → ok:false，前端回落本地判分（不阻塞作答）。 */
export async function submitAttempt(problemId, submit) {
  if (problemId == null) return { ok: false };
  const body = await req('/user/problem/submit', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ problemId, submit: (typeof submit === 'string' ? submit : JSON.stringify(submit || {})) })
  });
  if (!good(body) || !body.data) return { ok: false };
  return { ok: true, vo: body.data };
}

/* ---------- 整体提交（一次交一个题组的全部小题） ----------
   items = [{problemId, submit}]，服务端批量判分逐题落库。
   返回 {ok, results: [{problemId, typeName, result}]，按 problemId 建索引 map 方便回填。 */
export async function submitAll(items, blockId) {
  const list = (items || []).filter((it) => it && it.problemId != null);
  if (!list.length) return { ok: false, results: [], byId: {} };
  const body = await req('/user/problem/submit_all', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ blockId: blockId || '', items: list })
  });
  if (!good(body) || !Array.isArray(body.data)) return { ok: false, results: [], byId: {} };
  const byId = {};
  body.data.forEach((r) => { if (r && r.problemId != null) byId[r.problemId] = r; });
  return { ok: true, results: body.data, byId };
}

/**
 * 作答流水 VO → 报告页/记录页可直接判分的结构（今日流水与跨天历史共用一套口径）。
 * { key, blockId, subject, kp, item, ans, res, at, from, day }
 */
function toAttemptRows(data) {
  return (data || []).map((r, i) => {
    const item = toQItem(r, i);
    if (!item || !r.submit) return null;
    let sub = parseJSON(r.submit, {});
    if (Array.isArray(sub)) sub = { ans: sub };
    const ans = sub.ans;
    /* 判分优先级：submit 里服务端写回的结果（客观题答案比对 / 主观题采分点，AI 预留）
       → 服务端没判（旧数据/断网残留）再由前端 QB.grade 兜底重算 */
    let res;
    if (sub.ok != null && sub.score != null) {
      res = {
        ok: !!sub.ok, score: +(sub.score || 0), max: +(sub.max || item.score || 0),
        hits: (sub.hits || []).map((h) => (typeof h === 'string' ? { point: h } : h)),
        miss: (sub.miss || []).map((h) => (typeof h === 'string' ? { point: h } : h)),
        mode: sub.mode || '', unanswered: false
      };
    } else {
      try { res = window.QB.grade(item, ans); } catch (e) { return null; }
    }
    const at = r.submitTime ? Date.parse(r.submitTime) : Date.now();
    return {
      key: 'sv' + r.problemId, blockId: 'sv' + r.problemId,
      subject: r.subjectName || sub.subject || '', kp: r.knowledgeTagName || sub.kp || '',
      blockTitle: r.subjectName || '后端题库',
      item, ans, res, at, day: r.submitTime ? String(r.submitTime).slice(0, 10) : '',
      from: sub.from || ''
    };
  }).filter(Boolean);
}

/** 今日作答流水：GET /user/problem/records（今天，服务端按当天聚合） */
export async function fetchTodayAttempts() {
  const body = await req('/user/problem/records');
  if (!good(body) || !Array.isArray(body.data)) return { ok: false, rows: [] };
  return { ok: true, rows: toAttemptRows(body.data) };
}

/** 作答历史：GET /user/problem/history?days=N（跨天，服务端取最近 N 天，含题面）
 *  days=0 表示不限；失败 ok:false，页面显示空状态，绝不回落演示假数据。 */
export async function fetchHistoryAttempts(days) {
  const d = days == null ? 90 : days;
  const body = await req('/user/problem/history?days=' + d);
  if (!good(body) || !Array.isArray(body.data)) return { ok: false, rows: [] };
  return { ok: true, rows: toAttemptRows(body.data) };
}
/* 学习活跃度接口在 lib/taskApi.js（fetchActiveDays，数据源 task_finished 完成任务数） */
