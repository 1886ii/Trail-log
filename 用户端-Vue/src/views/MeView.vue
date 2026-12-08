<script setup>
/* ============================================================
   个人中心
   ------------------------------------------------------------
   资料卡 / 档案明细 / 成长记录 / 成绩曲线 / 活跃热力图 /
   本周报告 / 使用偏好 / 账号与数据。
   成绩曲线是手写 SVG：量程、目标线、涨幅 chips 都跟着视图走。
   ============================================================ */
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue';
import { useRouter } from 'vue-router';
import { auth, getSession, signOut, fetchMe, fetchSubjects, fetchExams, addExam, setSession } from '../lib/session.js';
import { applyTheme, theme, toggleTheme } from '../lib/theme.js';
import {
  readProfile, writeProfile, onSubjects, targetSum,
  pickImage, applyPrefs
} from '../lib/profile.js';
import {
  readScores, writeScores, sortSubjects, scoreGoals, subjColor, isoDate,
  setKnownSubjects, knownSubjects
} from '../lib/scores.js';
import { fetchActiveDays } from '../lib/taskApi.js';

const router = useRouter();

const p = ref(readProfile());
const sess = getSession();
const account = (sess && sess.account) || '—';

/* ---------- 后端个人信息（GET /user/userinfo） ----------
   me = 后端归一化结果；未到达 / 请求失败时所有派生值回落 session + 本地缓存 */
const me = ref(null);

/* ---------- DB 字段解码（对齐 user 表：grade 1-24 编码 / version 0-8） ---------- */
const GRADE_NAMES = ['一年级', '二年级', '三年级', '四年级', '五年级', '六年级',
                     '初一', '初二', '初三', '高一', '高二', '高三'];
const VERSIONS = ['人教版', '北师大版', '苏教版', '青岛版（六三制）', '青岛版（五四制）',
                  '西师版', '沪教版', '冀教版', '湘教版'];
const gradeCode = computed(() => {
  if (me.value && typeof me.value.grade === 'number') return me.value.grade;
  return (sess && typeof sess.grade === 'number') ? sess.grade : 0;
});
const dbGrade = computed(() => (gradeCode.value >= 1 && gradeCode.value <= 24)
  ? GRADE_NAMES[(gradeCode.value - 1) >> 1] : '');
const dbTerm = computed(() => (gradeCode.value >= 1 && gradeCode.value <= 24)
  ? (gradeCode.value % 2 ? '上学期' : '下学期') : '');
/* profile 里的 textbook 是名字；session/后端是 version 编码 —— 展示统一走名字 */
const textbookName = computed(() => {
  const v = (me.value && typeof me.value.version === 'number') ? me.value.version
          : (sess && typeof sess.version === 'number') ? sess.version : null;
  return (v !== null && VERSIONS[v]) ? VERSIONS[v] : p.value.textbook;
});
const genderLabel = computed(() => (me.value && me.value.gender)
  || (p.value.gender === '男' || p.value.gender === '女' ? p.value.gender : ''));
const className = computed(() => (me.value && me.value.className) || p.value.className || '');
const schoolName = computed(() => (me.value && me.value.school) || p.value.school || '');

/* ---------- 资料卡派生 ---------- */
const initial = computed(() => (p.value.nickname || '学').charAt(0));
const displayName = computed(() => (me.value && me.value.nickname) || p.value.nickname || '同学');
/* 头像：后端 me 已到达时以 DB 为准（空即空，回落首字母）；
   me 未到达时登录态用会话头像（会话按账号建，不会跨账号串），
   只有游客才回落本地档案缓存 —— 本地 xj-profile 跨账号共享，登录态不能用 */
const avatarSrc = computed(() => {
  if (me.value) return me.value.avatar || '';
  if (sess && !sess.guest) return sess.avatar || '';
  return p.value.avatar;
});
const avatarFail = ref(false);                    /* 图片加载失败（文件不存在等）→ 回落首字母 */
watch(avatarSrc, () => { avatarFail.value = false; });
const autoSign = computed(() => (dbGrade.value || p.value.grade) + ' · ' + textbookName.value);
const signText = computed(() =>
  (me.value && me.value.signature) || p.value.signature || autoSign.value);
const tags = computed(() => {
  const t = [];
  if (genderLabel.value) t.push(genderLabel.value);
  t.push((dbGrade.value || p.value.grade) + ' ' + (dbTerm.value || p.value.term));
  t.push(textbookName.value);
  if (className.value || schoolName.value) t.push([schoolName.value, className.value].filter(Boolean).join(' · '));
  return t;
});

/* ---------- 我的档案：只展示 user 表里有的字段 ----------
   （subjectGoal/签名等已在 DB；term 并在 grade 编码里；无 大考/作息/单元/进度/重点）
   字段优先取后端 me，请求没到 / 失败时回落本地缓存 */
const rows = computed(() => {
  const m = me.value || {};
  const subjList = (m.subjects && m.subjects.length)
    ? m.subjects.map((s) => ({ name: s.name, on: s.on !== false, target: s.target }))
    : p.value.subjects;
  const prof = { ...p.value, subjects: subjList };
  const onList = onSubjects(prof);              /* 勾选科 = subjectGoal 的 name 集 */
  const goals = onList.filter((s) => parseFloat(s.target) > 0)
    .map((s) => s.name + ' ' + s.target);
  const sum = targetSum(prof);
  return [
    ['登录账号', account],
    ['昵称', m.nickname || p.value.nickname],
    ['真实姓名', m.realName || p.value.realName],
    ['性别', genderLabel.value],
    ['年级 / 学期', (dbGrade.value || p.value.grade) + ' · ' + (dbTerm.value || p.value.term)],
    ['教材版本', textbookName.value],
    ['科目目标', onList.length ? onList.map((s) => s.name).join(' · ') : ''],
    ['各科目标分', goals.length ? goals.join(' · ') : ''],
    ['目标总分', sum ? sum + ' 分' : ''],
    ['每日题量', (m.dailyCount || p.value.dailyCount) + ' 题 / 天'],
    ['学校', schoolName.value],
    ['班级', className.value]
  ];
});

/* ---------- 头像 ---------- */
async function changeAvatar() {
  sheet.value = {
    type: 'avatar',
    title: '更换头像',
    actions: [
      { label: '拍照', run: async () => { const src = await pickImage(true); if (src) saveAvatar(src); } },
      { label: '从相册选择照片', run: async () => { const src = await pickImage(false); if (src) saveAvatar(src); } },
      { label: '恢复默认头像', danger: true, run: () => saveAvatar('') }
    ]
  };
}
function saveAvatar(src) {
  const q = readProfile();
  q.avatar = src || '';
  writeProfile(q);
  p.value = { ...p.value, avatar: q.avatar };
}

/* ---------- 偏好 ---------- */
function setFont(v) {
  const q = readProfile();
  q.fontSize = v;
  writeProfile(q);
  p.value = { ...p.value, fontSize: v };
  applyPrefs(q);
}
function togglePref(key) {
  const q = readProfile();
  q[key] = !q[key];
  writeProfile(q);
  p.value = { ...p.value, [key]: q[key] };
}

/* ---------- 账号动作 ---------- */
function notReady(msg) {
  sheet.value = {
    type: 'msg',
    title: '还没接后端',
    msg,
    actions: [{ label: '知道了', run: () => {} }]
  };
}
function doLogout() {
  signOut();
  router.push({ name: 'login' });
}

/* ============================================================
   成绩曲线
   ============================================================ */
const chartEl = ref(null);
const view = ref('all');
const chartChips = ref([]);
const chartHint = ref('');
const scCount = ref('· 满分 150 分');
const tabs = ref([]);

/* ---------- 后端考试成绩（GET /user/exams/list）----------
   serverExams 非空 = 后端数据已到达，折线图以它为准（DB 权威）；
   null = 没到达 / 请求失败，回落本地缓存（首启后端不可用不炸页面） */
const serverExams = ref(null);

/* 后端记录（一条=一科一次）→ 折线图结构：按日期分组，
   一天一条 {name: 'M月D日', date, s:{科目:分}}；分数解析失败的记录跳过 */
function examsFromList(list) {
  const byDate = {};
  list.forEach((x) => {
    const v = parseFloat(x.score);
    if (isNaN(v) || v < 0) return;
    (byDate[x.date] = byDate[x.date] || {})[x.name] = Math.round(v * 10) / 10;
  });
  return Object.keys(byDate).sort().map((d) => {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(d);
    return {
      name: m ? (+m[2]) + '月' + (+m[3]) + '日' : d,
      date: d,
      s: byDate[d]
    };
  });
}

const X0 = 26, YT = 22, YB = 142;
let X1 = 306;                       /* 右边界随考试次数加宽（横向滑动），见 renderChart */

function X(i, n) { return n <= 1 ? (X0 + X1) / 2 : X0 + i * (X1 - X0) / (n - 1); }
function md(s) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(s || '');
  return m ? (+m[2]) + '/' + (+m[3]) : (s || '');
}
function esc(s) {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}
function valsOf(exams, nm) {
  const out = [];
  exams.forEach((ex) => {
    const v = ex.s ? ex.s[nm] : undefined;
    if (v === undefined || v === null || v === '') return;
    out.push(Number(v));
  });
  return out;
}
function totalOf(ex, subs) {
  let sum = 0, cnt = 0;
  subs.forEach((nm) => {
    const v = ex.s ? ex.s[nm] : undefined;
    if (v === undefined || v === null || v === '') return;
    sum += Number(v); cnt++;
  });
  return cnt ? { sum, cnt } : null;
}

function renderChart() {
  const svgEl = chartEl.value;
  if (!svgEl) return;

  const d = readScores();
  /* 成绩记录以后端为准（serverExams 到达后空数组也用空数组，新用户不再灌演示数据）；
     跟踪科目仍走本地（编辑资料/添加科目维护） */
  const exams = (serverExams.value || d.exams).slice(-6);
  const subs = sortSubjects(d.subjects);
  const n = exams.length;
  const goals = scoreGoals(subs);
  const goalOf = {};
  let goalSum = 0;
  goals.forEach((g) => { goalOf[g.name] = g.value; goalSum += g.value; });

  const isTotal = view.value === 'total';
  const one = (!isTotal && view.value !== 'all') ? view.value : null;

  /* 画布加宽：考试多时每场至少 64px 间距，外层 .chart-scroll 横向滑动；
     不够宽时保持原 332（width:100% 自适应容器） */
  X1 = Math.max(306, X0 + (n > 1 ? (n - 1) * 64 : 0) + 30);
  const W = X1 + 26;

  /* Y 轴量程：默认 60–150；数据落差大/低分时自动扩量程，点不会画出画布外 */
  let dataMin = Infinity, dataMax = -Infinity;
  exams.forEach((ex) => {
    if (isTotal) {
      const t = totalOf(ex, subs);
      if (t) { dataMin = Math.min(dataMin, t.sum); dataMax = Math.max(dataMax, t.sum); }
    } else {
      (one ? [one] : subs).forEach((nm) => {
        const v = ex.s ? ex.s[nm] : undefined;
        if (v === undefined || v === null || v === '') return;
        const num = Number(v);
        dataMin = Math.min(dataMin, num); dataMax = Math.max(dataMax, num);
      });
    }
  });
  const VMAX = isTotal
    ? Math.max(subs.length * 150, dataMax === -Infinity ? 0 : dataMax + 15)
    : Math.max(150, dataMax === -Infinity ? 0 : dataMax + 15);
  const VMIN = isTotal ? 0 : Math.min(60, dataMin === Infinity ? 60 : dataMin - 15);
  const Y = (v) => YB - (v - VMIN) / (VMAX - VMIN) * (YB - YT);

  const ticks = isTotal
    ? [VMAX, Math.round(VMAX * 2 / 3), Math.round(VMAX / 3), 0]
    : (VMIN === 60 && VMAX === 150)
      ? [150, 120, 90, 60]
      : (() => { const st = (VMAX - VMIN) / 3;
          return [VMAX, Math.round(VMIN + 2 * st), Math.round(VMIN + st), VMIN]; })();

  /* 切换器：全部 / 总分 / 各科 */
  tabs.value = [{ k: 'all', t: '全部', dot: '' }, { k: 'total', t: '总分', dot: 'var(--brand)' }]
    .concat(subs.map((nm) => ({ k: nm, t: nm, dot: subjColor(nm) })));

  const out = [];

  ticks.forEach((v) => {
    const y = Y(v).toFixed(1);
    out.push('<line class="grid" x1="' + X0 + '" y1="' + y + '" x2="' + X1 + '" y2="' + y + '"/>');
    out.push('<text class="axis" x="' + (X0 - 5) + '" y="' + (Y(v) + 3.2).toFixed(1) +
      '" text-anchor="end">' + v + '</text>');
  });

  /* 空态：新用户还没跟踪任何科目（填了目标分或点「添加学科」才会出现） */
  if (!subs.length) {
    out.push('<text class="axis" x="166" y="90" text-anchor="middle">' +
      '还没有跟踪的科目 · 在编辑资料填目标分或点「添加」就会出现</text>');
  }

  const lines = [];
  if (isTotal) {
    if (goalSum > 0) lines.push({ value: goalSum, color: 'var(--brand)', text: '总目标 ' + goalSum });
  } else if (one) {
    if (goalOf[one]) lines.push({ value: goalOf[one], color: subjColor(one), text: '目标 ' + goalOf[one] });
  } else {
    goals.forEach((g) => lines.push({ value: g.value, color: subjColor(g.name), text: g.name + ' ' + g.value }));
  }
  lines.forEach((L) => {
    const gy = Y(L.value).toFixed(1);
    out.push('<line class="goal" style="stroke:' + L.color +
      ';opacity:.7;stroke-width:1.2" x1="' + X0 + '" y1="' + gy +
      '" x2="' + X1 + '" y2="' + gy + '"/>');
  });

  exams.forEach((ex, i) => {
    out.push('<text class="axis" x="' + X(i, n).toFixed(1) +
      '" y="160" text-anchor="middle">' + md(ex.date) + '</text>');
  });

  const series = [];
  const hits = [];                     /* 每个数据点：位置 + 悬停文案 + 线色 */
  if (isTotal) {
    const pts = [];
    exams.forEach((ex, i) => {
      const t = totalOf(ex, subs);
      if (!t) return;
      const px = X(i, n), py = Y(t.sum);
      pts.push(px.toFixed(1) + ',' + py.toFixed(1));
      hits.push({ x: px, y: py, tip: '总分 ' + t.sum + ' 分 · ' + t.cnt + ' 科 · ' + ex.name, color: 'var(--brand)' });
    });
    if (pts.length) series.push({ color: 'var(--brand)', pts });
  } else {
    (one ? [one] : subs).forEach((nm) => {
      const pts = [];
      exams.forEach((ex, i) => {
        const v = ex.s ? ex.s[nm] : undefined;
        if (v === undefined || v === null || v === '') return;
        const px = X(i, n), py = Y(Number(v));
        pts.push(px.toFixed(1) + ',' + py.toFixed(1));
        hits.push({ x: px, y: py, tip: nm + ' · ' + ex.name + ' ' + v + ' 分', color: subjColor(nm) });
      });
      if (pts.length) series.push({ color: subjColor(nm), pts });
    });
  }
  series.forEach((s) => {
    if (s.pts.length > 1) {
      out.push('<polyline class="ln" stroke="' + s.color + '" points="' + s.pts.join(' ') + '"/>');
    }
  });
  /* 每个节点都可见 + 可悬停：实心点 + 放大的透明命中区（title 原生提示） */
  hits.forEach((h) => {
    const cx = h.x.toFixed(1), cy = h.y.toFixed(1), tip = esc(h.tip);
    out.push('<circle class="pt" cx="' + cx + '" cy="' + cy + '" r="3.2" fill="' + h.color +
      '"><title>' + tip + '</title></circle>');
    out.push('<circle class="hit" cx="' + cx + '" cy="' + cy + '" r="13">' +
      '<title>' + tip + '</title></circle>');
  });

  /* 目标线标签：贴右端、拥挤时上下错开 */
  const lbls = lines.map((L) => ({ text: L.text, y: Y(L.value), color: L.color }));
  lbls.sort((a, b) => a.y - b.y);
  lbls.forEach((L, i) => {
    const floor = i ? lbls[i - 1].y + 10 : YT + 6;
    if (L.y < floor) L.y = floor;
  });
  lbls.forEach((L) => {
    out.push('<text class="goal-lbl" x="' + X1 + '" y="' + (L.y - 5).toFixed(1) +
      '" text-anchor="end" style="fill:' + L.color + '">' + L.text + '</text>');
  });

  svgEl.innerHTML = out.join('');
  svgEl.setAttribute('viewBox', '0 0 ' + W + ' 168');
  /* 画布加宽时给固定像素宽触发外层滚动；默认宽时交还给 width:100% 自适应 */
  svgEl.style.width = W > 332 ? (W + 'px') : '';
  svgEl.setAttribute('aria-label', isTotal ? '各科总分趋势，满分 ' + VMAX + ' 分'
    : one ? one + '成绩趋势，满分 150 分' : '各科考试成绩趋势，满分 150 分');

  /* 涨幅 / 目标达成 */
  const chips = [];
  function rangeChip(label, arr) {
    if (arr.length < 2) return;
    const diff = Math.round((arr[arr.length - 1] - arr[0]) * 10) / 10;
    if (!diff) return;
    chips.push({ text: label + ' ' + (diff > 0 ? '+' : '') + diff + ' 分', cls: diff > 0 ? 'ok' : '' });
  }
  function gapChip(label, now, goal) {
    const dd = Math.round((now - goal) * 10) / 10;
    chips.push({
      text: dd >= 0 ? label + ' 已达目标 ' + goal + ' 分'
        : label + ' 距目标 ' + goal + ' 还差 ' + Math.abs(dd) + ' 分',
      cls: dd >= 0 ? 'brand' : ''
    });
  }

  if (isTotal) {
    const tAll = [];
    exams.forEach((ex) => { const t = totalOf(ex, subs); if (t) tAll.push(t.sum); });
    rangeChip('总分', tAll);
    if (goalSum > 0 && tAll.length) gapChip('总分', tAll[tAll.length - 1], goalSum);
  } else if (one) {
    const oAll = valsOf(exams, one);
    rangeChip(one, oAll);
    if (goalOf[one] && oAll.length) gapChip(one, oAll[oAll.length - 1], goalOf[one]);
  } else {
    subs.forEach((nm) => rangeChip(nm, valsOf(exams, nm)));
    subs.filter((nm) => {
      const g = goalOf[nm];
      if (!g) return false;
      const v = valsOf(exams, nm);
      return v.length && v[v.length - 1] >= g;
    }).slice(0, 2).forEach((nm) => chips.push({ text: nm + ' 已过目标线', cls: 'brand' }));
  }
  chartChips.value = chips.length ? chips : [{ text: '录两次以上的考试，就能看到涨幅', cls: '' }];

  const lastExam = exams.length ? exams[exams.length - 1] : null;
  const tail = lastExam ? '最近一次：' + lastExam.name + '（' + md(lastExam.date) + '）。' : '';
  if (isTotal) {
    chartHint.value = '总分 = 各科分数相加（缺考的科目自动跳过）。' +
      (goalSum > 0 ? '图中虚线 = 总目标 ' + goalSum + ' 分（各科目标分之和）。'
        : '你还没填各科目标分，填了才会出现总目标线。') + tail;
  } else if (one) {
    chartHint.value = one + ' 满分 150 分。' +
      (goalOf[one] ? '图中虚线 = 这科的目标线 ' + goalOf[one] + ' 分。'
        : '你还没填这科的目标分，填了才会出现目标线。') + tail;
  } else {
    chartHint.value = '图中虚线 = 各科目标线（一门一条，颜色对应科目）：' +
      (goals.length
        ? goals.map((g) => g.name + ' ' + g.value).join(' · ') +
          '，去「编辑资料 → 科目与目标」逐科改。'
        : '暂时没有目标线 —— 去「编辑资料 → 科目与目标」填了目标分，那一科才会出现自己的目标线。') +
      tail;
  }
  scCount.value = (isTotal ? '· 满分 ' + VMAX + ' 分（' + subs.length + ' 科）' : '· 满分 150 分') +
    (exams.length ? ' · 最近 ' + exams.length + ' 次' : '');
}

/* ---------- 顶部分页 ---------- */
function pickView(k) {
  view.value = k;
  nextTick(renderChart);
}

/* ---------- 录入成绩（真链路：每科一条 POST /user/exams/add）----------
   后端一条记录 = 一科一次成绩（examName=科目名、examScore=分数、examTime=日期），
   一次提交多科 = 多条请求；成功后重拉 /user/exams/list 刷新折线图 */
const scoreForm = ref(null);

function openScoreForm() {
  const subs = sortSubjects(readScores().subjects);
  const vals = {};
  subs.forEach((n) => { vals[n] = ''; });
  scoreForm.value = { date: isoDate(new Date()), subs, vals, err: '', busy: false };
}
async function saveScoreForm() {
  const f = scoreForm.value;
  if (!f || f.busy) return;
  const s = {};
  let bad = '', filled = 0;
  f.subs.forEach((n) => {
    const raw = String(f.vals[n] || '').trim();
    if (raw === '') return;
    const v = parseFloat(raw);
    if (isNaN(v) || v < 0 || v > 150) { if (!bad) bad = n; return; }
    s[n] = Math.round(v * 10) / 10;
    filled++;
  });
  if (bad) { f.err = '「' + bad + '」的分数要填 0 – 150 之间的数字。'; return; }
  if (!f.date) { f.err = '选一下考试日期，曲线靠它排序。'; return; }
  if (f.date > isoDate(new Date())) { f.err = '考试日期不能是未来的时间。'; return; }
  if (!filled) { f.err = '至少填一科的分数。'; return; }

  f.err = '';
  f.busy = true;
  const items = Object.keys(s);
  let okN = 0, lastErr = '';
  for (const n of items) {
    const r = await addExam(n, s[n], f.date);
    if (r.ok) okN++; else lastErr = r.msg;
  }
  if (!okN) {
    f.busy = false;
    f.err = lastErr || '保存失败，请稍后再试';
    return;
  }

  scoreForm.value = null;
  toast('已保存 ' + okN + ' 科成绩' + (okN < items.length ? '（' + (items.length - okN) + ' 科没存上）' : ''));
  await loadExams();                      /* 重拉后端成绩刷新曲线 */
  nextTick(renderChart);
}

/* ---------- 添加跟踪科目 ---------- */
function openAddSubject() {
  const d = readScores();
  /* 候选 = 后端科目表（GET /user/subject/list，失败回落九科）里还没跟踪的 */
  const rest = knownSubjects().filter((n) => d.subjects.indexOf(n) < 0);
  if (!rest.length) { toast('所有科目都已经在成绩表里了'); return; }
  sheet.value = {
    type: 'subjects',
    title: '添加要跟踪的科目',
    actions: rest.map((n) => ({
      label: n,
      run: () => {
        const q = readScores();
        if (q.subjects.indexOf(n) < 0) q.subjects.push(n);
        q.subjects = sortSubjects(q.subjects);
        writeScores(q);
        toast('已添加 ' + n);
        nextTick(renderChart);
      }
    }))
  };
}

/* ---------- 轻提示 ---------- */
const toastMsg = ref('');
let toastTimer = null;
function toast(msg) {
  toastMsg.value = msg;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { toastMsg.value = ''; }, 1800);
}

/* ---------- 通用底部弹层 ---------- */
const sheet = ref(null);
function runSheet(a) {
  const act = a;
  sheet.value = null;
  if (act && act.run) act.run();
}

/* ---------- 活跃热力图 ----------
   唯一数据源：GET /user/task/active_days（task_finished 完成任务数）。
   后端没连通 / 没数据 = 全灰 0，不造伪随机演示数据。 */
const heatSrv = ref(null);               /* Map<'YYYY-MM-DD', n> | null */
const streak = ref(0);                   /* 连续打卡：从今天（或昨天）往回数连续有完成的天数 */
const heatLevel = (n) => (!n ? 0 : n <= 2 ? 1 : n <= 4 ? 2 : n <= 6 ? 3 : 4);

function dateKey(dt) {
  const p = (x) => (x < 10 ? '0' + x : '' + x);
  return dt.getFullYear() + '-' + p(dt.getMonth() + 1) + '-' + p(dt.getDate());
}

async function loadHeat() {
  const r = await fetchActiveDays(182);
  if (!(r.ok && r.map)) { heatSrv.value = null; streak.value = 0; return; }
  heatSrv.value = r.map;
  /* 连续天数：今天没完成从昨天起算（今天还没过完，不打断连续） */
  const cur = new Date(); cur.setHours(0, 0, 0, 0);
  if (!r.map.get(dateKey(cur))) cur.setDate(cur.getDate() - 1);
  let s = 0;
  while (r.map.get(dateKey(cur))) { s++; cur.setDate(cur.getDate() - 1); }
  streak.value = s;
}

const heatCells = computed(() => {
  const today = new Date(); today.setHours(0, 0, 0, 0);
  const start = new Date(today);
  start.setDate(start.getDate() - today.getDay() - 25 * 7);

  const fmt = (dt) => dt.getFullYear() + ' 年 ' + (dt.getMonth() + 1) + ' 月 ' + dt.getDate() + ' 日';

  const out = [];
  for (let i = 0; i < 26 * 7; i++) {
    const d = new Date(start);
    d.setDate(start.getDate() + i);
    if (d > today) { out.push({ l: 0, future: true, tip: '' }); continue; }
    const n = heatSrv.value ? (heatSrv.value.get(dateKey(d)) || 0) : 0;
    out.push({
      l: heatLevel(n), future: false,
      tip: fmt(d) + ' · ' + (n === 0 ? '没有完成任务' : '完成 ' + n + (n >= 4 ? '+ 项任务' : ' 项任务'))
    });
  }
  return out;
});

const heatTip = ref({ show: false, text: '', left: 0, top: 0 });
function showHeatTip(e, tip) {
  if (!tip) return;
  const x = e.clientX, y = e.clientY;
  heatTip.value = { show: true, text: tip, left: x, top: y };
  nextTick(() => {
    const el = document.querySelector('.heat-tip');
    if (!el) return;
    const w = el.offsetWidth, h = el.offsetHeight;
    let left = Math.min(Math.max(8, x - w / 2), window.innerWidth - w - 8);
    let top = y - h - 10;
    if (top < 8) top = y + 18;
    heatTip.value = { show: true, text: tip, left, top };
  });
}
function hideHeatTip() { heatTip.value.show = false; }

const themeLabel = computed(() => (theme.value === 'dark' ? '浅色模式' : '深色模式'));

/* ---------- 拉取后端个人信息 ----------
   成功：填充 me + 同步会话缓存（顶栏头像/昵称/年级跟着刷新）；
   失败：静默保留本地缓存展示（首启后端不可用 / SQL 报错都不炸页面） */
async function loadMe() {
  const r = await fetchMe();
  if (!r.ok) { console.warn('[me] /user/userinfo 失败：' + r.msg); return; }
  me.value = r.data;

  const u = getSession();
  if (u && !u.guest) {
    const name = (r.data.nickname && r.data.nickname.trim()) || u.name;
    const nu = {
      ...u,
      name,
      initial: name.slice(0, 1).toUpperCase(),
      avatar: r.data.avatar || '',                  /* DB 空就清掉会话缓存里的旧头像，不许沿用 */
      grade: (typeof r.data.grade === 'number') ? r.data.grade : u.grade
    };
    setSession(nu);
    auth.user = nu;
  }
  rebuildSubjects();                 /* me 到达 → 目标分科可用，补一次科目重建 */
}

onMounted(() => {
  applyTheme(theme.value);
  applyPrefs(p.value);
  nextTick(renderChart);
  loadMe();
  loadSubjects();
  loadExams();
  loadHeat();
});

/* 科目表：进页拉一次（GET /user/subject/list），整体替换跟踪科目的候选与排序
   基准；失败静默回落默认九科。成功后重画折线图（新用户填了目标分才会出现） */
async function loadSubjects() {
  const r = await fetchSubjects();
  if (!r.ok) { console.warn('[me] /user/subject/list 失败：回落默认九科'); return; }
  setKnownSubjects(r.list);
  nextTick(renderChart);
}

/* 跟踪科目以 DB 为权威重建（覆盖本地 xj-scores 缓存 —— 缓存按浏览器存、
   不分账号，换账号后会残留上一个账号的科目）：
   科目集 = 目标分科（me.subjects，me 未到达时回落本地 profile）∪ 后端成绩科目 */
function rebuildSubjects() {
  if (!serverExams.value) return;                 /* 成绩没到不重建（数据不全） */
  const src = me.value ? (me.value.subjects || []) : (p.value.subjects || []);
  const goalNames = src
    .filter((s) => s && s.name && (me.value ? s.on !== false : true) && parseFloat(s.target) > 0)
    .map((s) => s.name);
  const names = [];
  serverExams.value.forEach((ex) => Object.keys(ex.s).forEach((k) => names.push(k)));
  const merged = sortSubjects(goalNames.concat(names));
  const d = readScores();
  if (merged.join(',') !== d.subjects.join(',')) {
    d.subjects = merged;
    writeScores(d);
    nextTick(renderChart);
  }
}

/* 考试成绩：进页拉一次（GET /user/exams/list），成功后折线图以后端为准；
   失败静默回落本地缓存 */
async function loadExams() {
  const r = await fetchExams();
  if (!r.ok) { console.warn('[me] /user/exams/list 失败：暂用本地成绩数据'); return; }
  serverExams.value = examsFromList(r.list);
  rebuildSubjects();
  nextTick(renderChart);
}
onBeforeUnmount(() => {
  clearTimeout(toastTimer);
  document.body.classList.remove('fs-small', 'fs-large');
});
</script>

<template>
  <div>
    <!-- 资料卡 -->
    <section class="pf-card reveal">
      <div class="pf-ava">
        <span v-if="!avatarSrc || avatarFail" class="avatar">{{ initial }}</span>
        <img v-else :src="avatarSrc" alt="头像" @error="avatarFail = true">
        <button class="pf-ava-cam" type="button" title="更换头像" aria-label="更换头像" @click="changeAvatar">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"
               stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M4 8.2c0-1 .8-1.9 1.9-1.9h1.7l1.2-1.8h6.4l1.2 1.8h1.7c1 0 1.9.8 1.9 1.9v8.6c0 1-.8 1.9-1.9 1.9H5.9c-1 0-1.9-.8-1.9-1.9z"/>
            <circle cx="12" cy="12.3" r="3.4"/>
          </svg>
        </button>
      </div>

      <div class="pf-main">
        <p class="pf-name">
          <span>{{ displayName }}</span>
          <span v-if="me && !me.activated" class="chip warn">待激活</span>
          <span v-else-if="streak > 0" class="chip brand">连续 {{ streak }} 天</span>
        </p>
        <p class="pf-sign">{{ signText }}</p>
        <div class="pf-tags">
          <span v-for="t in tags" :key="t" class="chip">{{ t }}</span>
        </div>
      </div>

      <RouterLink class="btn-ghost pf-edit" :to="{ name: 'meEdit' }">编辑资料</RouterLink>
    </section>

    <!-- 我的档案 -->
    <section class="section reveal">
      <h2 class="section-title">我的档案 <span class="count">· 与管理端建档同一套字段</span></h2>
      <div class="panel">
        <dl class="pf-lines">
          <template v-for="r in rows" :key="r[0]">
            <dt>{{ r[0] }}</dt><dd>{{ r[1] || '—' }}</dd>
          </template>
        </dl>
      </div>
    </section>

    <!-- 成长记录 -->
    <section id="growth" class="section reveal">
      <h2 class="section-title">成长记录 <span class="count">· 数据会说话</span></h2>
      <div class="stat-row cols-2">
        <div class="stat">
          <p class="stat-num"><b>{{ streak }}</b><i>天</i></p>
          <p class="stat-lbl">连续打卡</p>
        </div>
        <div class="stat">
          <p class="stat-num"><b>—</b><i>%</i></p>
          <p class="stat-lbl">任务完成率</p>
        </div>
      </div>
    </section>

    <!-- 成绩进步路线 -->
    <section id="score" class="section reveal">
      <h2 class="section-title">成绩进步路线 <span class="count">{{ scCount }}</span></h2>
      <div class="panel">
        <div class="sc-tools">
          <div class="sc-tabs" role="tablist" aria-label="切换查看方式">
            <button v-for="t in tabs" :key="t.k" class="sc-tab" :class="{ on: view === t.k }"
                    type="button" role="tab" :aria-selected="view === t.k" @click="pickView(t.k)">
              <i v-if="t.dot" class="sc-dot" :style="{ background: t.dot }"></i>{{ t.t }}
            </button>
          </div>
          <div class="sc-tools-r">
            <button class="btn-ghost sc-sm" type="button" @click="openAddSubject">＋ 添加科目</button>
            <button class="btn-brand sc-sm" type="button" @click="openScoreForm">录入成绩</button>
          </div>
        </div>

        <div class="chart-scroll">
          <svg ref="chartEl" class="chart" viewBox="0 0 332 168" role="img"
               aria-label="各科考试成绩趋势，满分 150 分"></svg>
        </div>

        <div class="chips" style="margin-top:14px">
          <span v-for="c in chartChips" :key="c.text" class="chip" :class="c.cls">{{ c.text }}</span>
        </div>
        <p class="pf-hint">{{ chartHint }}</p>
      </div>
    </section>

    <!-- 学习活跃度 -->
    <section class="section reveal">
      <h2 class="section-title">学习活跃度
        <span class="count">· 每格一天，绿色越深当天作答越多</span>
      </h2>
      <div class="panel">
        <div class="heat-wrap">
          <div class="heat" role="img" aria-label="最近半年每天的学习活跃度热力图">
            <i v-for="(c, i) in heatCells" :key="i" :data-l="c.l"
               :data-future="c.future ? '1' : null"
               @mouseover="showHeatTip($event, c.tip)"
               @mousemove="showHeatTip($event, c.tip)"
               @mouseout="hideHeatTip"></i>
          </div>
        </div>
        <div class="heat-legend">
          <span>少</span>
          <i style="background:var(--heat-0)"></i>
          <i style="background:var(--heat-1)"></i>
          <i style="background:var(--heat-2)"></i>
          <i style="background:var(--heat-3)"></i>
          <i style="background:var(--heat-4)"></i>
          <span>多</span>
        </div>
      </div>
    </section>

    <!-- 本周报告 -->
    <section class="section reveal">
      <h2 class="section-title">本周报告 <span class="count">· 10 月 5 日 – 10 月 11 日</span></h2>
      <div class="panel">
        <div class="rep-bar">
          <p class="rep-hint">把这一周做成一张海报，发给家长或存下来</p>
          <button class="btn-ghost rep-btn" type="button" @click="router.push({ name: 'poster' })">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
                 stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <rect x="3.4" y="4.6" width="17.2" height="14.8" rx="2.6"/>
              <path d="M3.4 15.4l4.6-4.2 4 3.6 3.2-2.8 5.4 4.6"/>
              <circle cx="9" cy="9.4" r="1.4"/>
            </svg>
            生成海报
          </button>
        </div>

        <div class="row">
          <div class="row-ico ok">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
                 stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M4.2 16.6 9.7 11l3.6 3.6 6.5-6.6"/><path d="M15.2 8h4.6v4.6"/>
            </svg>
          </div>
          <div class="row-main">
            <p class="row-title">数学正确率从 74% 升到 80%</p>
            <p class="row-meta">主要来自一元二次方程的巩固，这个知识点已经可以少练了</p>
          </div>
        </div>

        <div class="row">
          <div class="row-ico warn">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
                 stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M12 4.6 20 19H4z"/><path d="M12 10v4"/><path d="M12 16.4h.01"/>
            </svg>
          </div>
          <div class="row-main">
            <p class="row-title">几何证明连续两周没动过</p>
            <p class="row-meta">掌握度停在 48%，建议下周把它的比重调高</p>
          </div>
        </div>

        <div class="row">
          <div class="row-ico">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
                 stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M12 3.4c3 3.1 5.4 5.4 5.4 8.6a5.4 5.4 0 0 1-10.8 0c0-1.4.5-2.6 1.4-3.7.4 1 .9 1.7 1.7 2.1-.3-2.6.7-5.1 2.3-7z"/>
            </svg>
          </div>
          <div class="row-main">
            <p class="row-title">连续 7 天没断，但三次拖到 21:30 之后</p>
            <p class="row-meta">建议把开始时间提到 20:00，睡前的正确率明显更低</p>
          </div>
        </div>
      </div>
    </section>

    <!-- 使用偏好 -->
    <section class="section reveal">
      <h2 class="section-title">使用偏好</h2>
      <div class="panel">
        <div class="row">
          <div class="row-main">
            <p class="row-title">外观</p>
            <p class="row-meta">右上角圆钮也能切</p>
          </div>
          <button class="btn-ghost" type="button" @click="toggleTheme($event)">{{ themeLabel }}</button>
        </div>

        <div class="row">
          <div class="row-main">
            <p class="row-title">字体大小</p>
            <p class="row-meta">屏幕上字小的时候可以调大</p>
          </div>
          <div class="pf-seg">
            <button v-for="v in ['小', '标准', '大']" :key="v" type="button"
                    :class="{ on: p.fontSize === v }" @click="setFont(v)">{{ v }}</button>
          </div>
        </div>

        <div class="row">
          <div class="row-main">
            <p class="row-title">单词朗读</p>
            <p class="row-meta">单词卡上的喇叭自动发声</p>
          </div>
          <button class="pf-sw" :class="{ on: p.readAloud }" type="button" role="switch"
                  :aria-checked="p.readAloud ? 'true' : 'false'" aria-label="单词朗读"
                  @click="togglePref('readAloud')"></button>
        </div>

        <div class="row">
          <div class="row-main">
            <p class="row-title">每日提醒</p>
            <p class="row-meta">到开始时间提醒你今天还有题没做</p>
          </div>
          <button class="pf-sw" :class="{ on: p.notify }" type="button" role="switch"
                  :aria-checked="p.notify ? 'true' : 'false'" aria-label="每日提醒"
                  @click="togglePref('notify')"></button>
        </div>
      </div>
    </section>

    <!-- 账号与数据 -->
    <section class="section reveal">
      <h2 class="section-title">账号与数据</h2>
      <div class="panel">
        <div class="row">
          <div class="row-main">
            <p class="row-title">登录名</p>
            <p class="row-meta">家长在管理端建档时开好的账号</p>
          </div>
          <span class="chip">{{ account }}</span>
        </div>

        <div class="row">
          <div class="row-main">
            <p class="row-title">账号状态</p>
            <p class="row-meta">首次登录后自动激活</p>
          </div>
          <span class="chip" :class="me && !me.activated ? 'warn' : 'ok'">
            {{ me && !me.activated ? '待激活' : '已激活' }}
          </span>
        </div>

        <div class="row">
          <div class="row-main">
            <p class="row-title">家长账号</p>
            <p class="row-meta">家长能看到你的学习报告；忘了密码让家长在管理端重置</p>
          </div>
          <span class="chip ok">已关联</span>
        </div>

        <div class="row">
          <div class="row-main">
            <p class="row-title">导出学习数据</p>
            <p class="row-meta">导出为表格，随时带走</p>
          </div>
          <button class="btn-ghost" type="button"
                  @click="notReady('「导出学习数据」原型阶段还没接，正式版会导出成表格。')">导出</button>
        </div>
      </div>
    </section>

    <section class="section reveal">
      <button class="btn-ghost danger full" type="button" @click="doLogout">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
             stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M15 8.4V6.2A1.7 1.7 0 0 0 13.3 4.5H6.2A1.7 1.7 0 0 0 4.5 6.2v11.6a1.7 1.7 0 0 0 1.7 1.7h7.1a1.7 1.7 0 0 0 1.7-1.7v-2.2"/>
          <path d="M9.4 12h10.1"/><path d="M16.9 9.2 19.7 12l-2.8 2.8"/>
        </svg>
        退出登录
      </button>
    </section>

    <!-- 热力图提示：必须 teleport 到 body —— 根 div 带 transform（入场动画），
         留在里面会让 position:fixed 相对它定位，提示框偏到屏幕外 -->
    <Teleport to="body">
      <div v-if="heatTip.show" class="heat-tip on"
           :style="{ left: heatTip.left + 'px', top: heatTip.top + 'px' }">{{ heatTip.text }}</div>
    </Teleport>

    <!-- 轻提示 -->
    <Teleport to="body">
      <div v-if="toastMsg" class="toast on">{{ toastMsg }}</div>
    </Teleport>

    <!-- 底部动作弹层 -->
    <Teleport to="body">
      <div v-if="sheet" class="sheet-mask" @click.self="sheet = null">
        <div class="sheet" role="dialog" aria-modal="true">
          <p class="sheet-title">{{ sheet.title }}</p>
          <button v-for="(a, i) in sheet.actions" :key="i" class="sheet-btn" :class="{ danger: a.danger }"
                  type="button" @click="runSheet(a)">{{ a.label }}</button>
          <button class="sheet-btn sheet-cancel" type="button" @click="sheet = null">取消</button>
        </div>
      </div>
    </Teleport>

    <!-- 录入成绩 -->
    <Teleport to="body">
      <div v-if="scoreForm" class="sheet-mask" @click.self="scoreForm = null">
        <div class="sheet sheet-form" role="dialog" aria-modal="true">
          <p class="sheet-title">录入考试成绩 · 满分 150</p>
          <div class="sf-body">
            <div class="sf-row">
              <label for="sfDate">考试日期</label>
              <input id="sfDate" v-model="scoreForm.date" class="pf-input" type="date">
            </div>
            <div v-for="n in scoreForm.subs" :key="n" class="sf-row">
              <label><i class="sc-dot" :style="{ background: subjColor(n) }"></i>{{ n }}</label>
              <input v-model="scoreForm.vals[n]" class="pf-input sf-score" type="number"
                     min="0" max="150" inputmode="numeric" placeholder="0 – 150">
            </div>
          </div>
          <p v-if="scoreForm.err" class="sf-err">{{ scoreForm.err }}</p>
          <button class="btn-brand sf-save" type="button" :disabled="scoreForm.busy"
                  @click="saveScoreForm">{{ scoreForm.busy ? '保存中…' : '保存这次成绩' }}</button>
          <button class="sheet-btn sheet-cancel" type="button" @click="scoreForm = null">取消</button>
        </div>
      </div>
    </Teleport>
  </div>
</template>
