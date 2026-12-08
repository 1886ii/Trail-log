<script setup>
/* ============================================================
   阅读（在读 / 书架 两个视图）
   ------------------------------------------------------------
   纸质书伴读：只管「读了没」—— 打卡推进度，读完一本出现留言墙。
   书目与状态在 lib/books.js（BOOKS / RD，同一份 localStorage）。
   弹幕墙是命令式 DOM 算法，见 lib/danmaku.js。
   ============================================================ */
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue';
import { useRouter, useRoute } from 'vue-router';
import { BOOKS, RD, SRV, srvRegister } from '../lib/books.js';
import { fetchBookTags, fetchBookList, fetchCurrentReadBook, changeCurrentRead,
         fetchChapterList, fetchDanmakuList, addDanmaku, markChapterRead, auth } from '../lib/session.js';
import { stGetJSON } from '../lib/storage.js';
import { renderWall, appendWall } from '../lib/danmaku.js';
import { FX } from '../lib/fx.js';

const router = useRouter();
const route = useRoute();

/* ---------- 状态 ---------- */
const S = RD.load();
const view = ref('reading');            /* reading | shelf */
const tocPage = ref(1);
const PAGE_SIZE = 20;

/* 让 S 的读写驱动视图：用 bump 计数代替深响应（RD 是纯对象操作） */
const bump = ref(0);
const touch = () => { bump.value++; };

/* BOOK：本地演示书或服务端书（SRV['sv'+id]）；刷新后 SRV 未重新注册前可能为 null，
   模板里 hero/目录都要判空兜底 */
const isSvCur = computed(() => { bump.value; return /^sv/.test(String(S.cur)); });
const BOOK = computed(() => { bump.value; return BOOKS[S.cur] || SRV[S.cur] || null; });
const BP = computed(() => { bump.value; return S.books[S.cur]; });
const curCh = computed(() => { bump.value; return RD.curChapter(S); });
const streak = computed(() => { bump.value; return RD.streak(S.checkins); });
const isToday = computed(() => { bump.value; return !!S.checkins[RD.dstr(new Date())]; });

/* ---------- 新用户判定：有没有「在读」 ----------
   口径（按优先级）：
   ① 后端 /user/book/reading 返回在读（bookId + done）→ 有在读
   ② 接口探测不了（未实现/未登录）→ 回落本地：有任何打卡、或当前书已读 > 0 → 有在读
   都没有 = 新用户，在读页不渲染打卡 hero，改渲染「选书引导」 */
const hasServerReading = ref(false);
const noReading = computed(() => {
  bump.value;
  if (hasServerReading.value) return false;
  if (S.picked) return false;                 /* 用户明确选过书：不再引导，直接给打卡 hero */
  if (Object.keys(S.checkins).length) return false;
  const bp = S.books[S.cur];
  return !bp || bp.done === 0;
});

/* ---------- 轻提示 ---------- */
const toastMsg = ref('');
let toastTimer = 0;
function toast(msg) {
  toastMsg.value = msg;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { toastMsg.value = ''; }, 2200);
}

/* ---------- 目录（本地书分页浏览；服务端书走 /user/chapter/list 游标加载更多） ---------- */
const tocPages = computed(() => Math.ceil(BOOK.value.total / PAGE_SIZE));

/* 服务端章节目录：游标 lastSortId 加载更多（章节分页不用下拉刷新） */
const svTocRows = ref([]);
const svTocLoading = ref(false);
const svTocMore = ref(false);
const svTocReady = ref(false);
const svTocErr = ref('');
let svTocCursor = null;

/* 在读指针（来自 /user/book/current_read_book）：chapterId = 最后读完的那一章。
   提前声明：下面的 svRows / svReadCount / pct 都依赖它（computed 惰性，但 pct 会被 watch 立即求值） */
const srvLastChId = ref(0);
/* 后端 /current_read_book 下发的 done = 已读完章数（真值，来自 user_chapter_read 的 count）。
   前端自己数 readState 只是兜底：目录没加载全时数不全 */
const srvDone = ref(0);

async function loadSvToc(first) {
  const b = BOOK.value;
  if (!b || !isSvCur.value || svTocLoading.value) return;
  svTocLoading.value = true;
  const r = await fetchChapterList({
    bookId: b.sid, lastSortId: first ? null : svTocCursor, size: PAGE_SIZE
  });
  svTocLoading.value = false;
  if (!r || !r.ok) {
    if (first) { svTocReady.value = true; svTocErr.value = (r && r.msg) || '章节加载失败'; }
    return;
  }
  svTocErr.value = '';
  svTocMore.value = !!r.hasMore;
  svTocCursor = r.lastSortId;
  svTocRows.value = first ? r.list : svTocRows.value.concat(r.list);
  svTocReady.value = true;
}

const tocRows = computed(() => {
  const B = BOOK.value, bp = BP.value;
  const pages = tocPages.value;
  const page = Math.min(Math.max(1, tocPage.value), pages);
  const start = (page - 1) * PAGE_SIZE + 1;
  const end = Math.min(B.total, page * PAGE_SIZE);
  const rows = [];
  for (let n = start; n <= end; n++) {
    const u = B.units[n - 1] || { t: '第 ' + n + ' ' + B.unitName, b: '' };
    const ask = B.qEnabled && B.asks && B.asks[n];
    rows.push({
      n,
      t: u.t,
      b: u.b,
      done: n <= bp.done,
      cur: n === curCh.value && bp.done < B.total,
      dot: ask ? (bp.answers[n] ? 'ok' : 'warn') : ''
    });
  }
  return { rows, start, end, page };
});

/* 服务端目录行：显示序号 = 下标 + 1（sort_id 留洞不重排，前端不露洞）
   ⚠️ 打勾一律用后端下发的 readState（逐章真值）。
   不能用「章节 sortId <= 指针 sortId」推断——那只说明「读到过这个位置」，
   读第 2 章会把第 1 章也算成已读；删过章还会错位 */
const svRows = computed(() => {
  const bp = BP.value || { done: 0, answers: {} };
  const total = BOOK.value ? BOOK.value.total : 0;
  const markCh = srvLastChId.value || 0;
  const finishedAll = !!total && doneShown.value >= total;
  return svTocRows.value.map((c, i) => ({
    n: i + 1, t: c.title || ('第 ' + (i + 1) + ' ' + (BOOK.value ? BOOK.value.unitName : '章')), b: c.desc,
    done: !!c.read || (!!markCh && c.id === markCh),   /* read 是后端真值；指针那一章也一定已读（补刚落库的竞态） */
    cur: !!markCh && c.id === markCh && !finishedAll,
    dot: c.qid ? (bp.answers[i + 1] ? 'ok' : 'warn') : ''
  }));
});

/* 服务端书「已读章数」：优先用后端 done（真值）；拿不到时数已加载目录里 readState=true 的条数 */
const svReadCount = computed(() => {
  let cnt = 0;
  for (const c of svTocRows.value) if (c.read) cnt++;
  return Math.max(srvDone.value || 0, cnt);
});
/* 对外展示的「已读 N 章」：本地书用本地进度，服务端书用上面统计出的真值 */
const doneShown = computed(() => (isSvCur.value ? svReadCount.value : ((BP.value && BP.value.done) || 0)));

/* ---------- 进度环 ---------- */
const pct = computed(() => {
  const B = BOOK.value, bp = BP.value;
  if (!B || !B.total || !bp) return 0;
  return Math.min(100, Math.round(doneShown.value / B.total * 100));
});
const ringEl = ref(null);
function syncRing() {
  if (ringEl.value && FX && FX.ring) FX.ring(ringEl.value, pct.value);
}
watch(pct, () => nextTick(syncRing));

/* 模板统一入口：本地 / 服务端共用一套行渲染 */
const tocList = computed(() => (isSvCur.value ? svRows.value : tocRows.value.rows));

const tocSub = computed(() => {
  const B = BOOK.value, bp = BP.value;
  if (!B || !bp) return '';
  if (isSvCur.value) {
    return '· 已读 ' + doneShown.value + ' / ' + (B.total || svTocRows.value.length) + ' ' + B.unitName +
      ' · 点篇目进入阅读';
  }
  return '· 已读 ' + bp.done + ' / ' + B.total + ' ' + B.unitName + ' · 点篇目进入阅读';
});

/* 最近 7 天小条 + 本月打卡次数 */
const strip7 = computed(() => {
  const out = [];
  const d = new Date();
  d.setDate(d.getDate() - 6);
  for (let i = 0; i < 7; i++) {
    out.push(!!S.checkins[RD.dstr(d)]);
    d.setDate(d.getDate() + 1);
  }
  return out;
});
const stripTxt = computed(() => {
  const now = new Date();
  let mc = 0;
  Object.keys(S.checkins).forEach((k) => {
    const p = k.split('-');
    if (+p[0] === now.getFullYear() && +p[1] === now.getMonth() + 1) mc++;
  });
  return '连续 ' + streak.value + ' 天 · 本月 ' + mc + ' 次打卡';
});

function gotoPage(p) {
  if (p < 1 || p > tocPages.value) return;
  tocPage.value = p;
}
function openUnit(n) {
  if (isSvCur.value && BOOK.value) {
    router.push({ name: 'read', query: { ch: n, bid: BOOK.value.sid } });
  } else {
    router.push({ name: 'read', query: { ch: n } });
  }
}

/* 继续阅读：在读书籍给了 chapterId 就按 id 直进 —— 目录默认只拉 20 章，
   指针可能在后面，拿显示序号会指错章；没有指针才回落到「下一章」 */
function continueRead() {
  const B = BOOK.value;
  if (isSvCur.value && B && srvLastChId.value) {
    router.push({ name: 'read', query: { bid: B.sid, cid: srvLastChId.value } });
    return;
  }
  openUnit(curCh.value);
}
function scrollToToc() {
  const el = document.getElementById('toc');
  if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
}

/* ---------- 打卡面板 ---------- */
const panelOpen = ref(false);
const pendingCh = ref(1);
const pendingMin = ref(0);

function openPanel() {
  if (panelOpen.value) { panelOpen.value = false; return; }
  pendingCh.value = curCh.value;
  pendingMin.value = 0;
  panelOpen.value = true;
}
function step(d) {
  const max = BOOK.value.total || Infinity;   /* 服务端书 chapterCount 缺省时不设上限 */
  pendingCh.value = Math.min(max, Math.max(curCh.value, pendingCh.value + d));
}
function pickMin(m) {
  pendingMin.value = pendingMin.value === m ? 0 : m;
}
const btnCheckinEl = ref(null);

/* 打卡 / 读完 → 同步后端阅读记录（只对服务端书）。
   chapterId/sortId 必须取目录里的真值（后端 sort_id 留洞，不能拿显示序号当 sortId） */
function pushReadChapter(n) {
  if (!isSvCur.value) return;
  const B = BOOK.value;
  if (!B || !B.sid) return;
  const c = svTocRows.value[n - 1];
  if (!c || !c.id) return;            /* 目录还没加载到这一章：跳过（不传伪造 sortId） */
  markChapterRead({ bookId: B.sid, chapterId: c.id, sortId: c.sortId || n }).then((r) => {
    if (!r.ok) console.warn('[read] 阅读记录提交失败：', r.msg);
  });
}

function saveCheckin() {
  RD.checkin(S, pendingCh.value, pendingMin.value);
  pushReadChapter(pendingCh.value);
  panelOpen.value = false;
  touch();
  if (FX && FX.burstFrom && btnCheckinEl.value) FX.burstFrom(btnCheckinEl.value, 14);
  toast(pendingCh.value >= BOOK.value.total
    ? '打卡成功 · 全书读完了！'
    : '打卡成功 · ' + BOOK.value.unitName + ' ' + pendingCh.value + ' 已读');
}

/* ---------- 书架：服务端书单 + 分类筛选 + 游标分页 ----------
   接口失败 / 书单为空 → 回落本地演示书单（ BOOKS），页面永不空白。
   卡片字段取舍（book 表 12 列）：
     展示   cover（无则首字母书脊）/ bookName / author / tagName(分类 chip) /
            chapterCount+unitName(共 N 章) / description(两行截断) /
            grade>0 才显示年级 chip / 本地阅读进度（在读/读到 x%/未开始）
     不展示 create_time·update_time(无信息量) / state(过滤条件) /
            bookTagId(以 tagName 呈现) / grade=0(「不限」是噪音) / id(内部主键) */
const SHELF_SIZE = 8;                   /* 书单每页条数 */
const PULL_TH = 64;                     /* 松手刷新阈值 px（与首页一致） */
const GRADE_CN = ['一', '二', '三', '四', '五', '六', '七', '八', '九'];

const shelfTab = ref('全部');
const bookTags = ref([]);               /* [{id, name}] 接口分类 */
const serverBooks = ref([]);            /* 服务端书目（归一化后） */
const serverOk = ref(false);            /* true = 书架走服务端数据 */
const shelfLoaded = ref(false);
const shelfMore = ref(false);
const shelfLoading = ref(false);
const shelfRefreshing = ref(false);
const coverBad = ref({});               /* cover url → true（加载失败回落书脊） */
let shelfCursor = null;

const shelfTabs = computed(() => (serverOk.value
  ? ['全部'].concat(bookTags.value.map((t) => t.name))
  : []));
const curBookTagId = computed(() => {
  const t = bookTags.value.find((o) => o.name === shelfTab.value);
  return (t && t.id != null) ? t.id : null;
});

function gradeTxt(g) {
  if (g >= 10) return '高' + '一二三'[g - 10];          /* 10/11/12 = 高一/高二/高三 */
  return g > 0 ? (GRADE_CN[g - 1] || g) + '年级' : '';
}

/* 服务端书 → 卡片。进度一律取服务端书自己的本地条目（S.books['sv'+id]），
   不再借「同名演示书」的进度/正文 —— 后端有真书目后同名书必须走服务端（否则换书永远不写后端） */
function serverCard(b) {
  bump.value;
  const key = 'sv' + b.id;
  const bp = S.books[key];
  const total = b.chapters || 0;
  const done = bp ? bp.done : 0;
  const p = total ? Math.round(Math.min(done, total) / total * 100) : 0;
  /* 「在读」必须用户真选过（S.picked）—— 新用户默认 cur 只是初始值，别拿它标「在读」 */
  const cur = key === String(S.cur) && S.picked;
  return {
    key: 's' + b.id, sid: b.id, localKey: null,
    cover: b.cover, coverBad: !!coverBad.value[b.cover],
    initial: b.name.charAt(0),
    name: b.name, author: b.author,
    tag: b.tagName || '', gradeTxt: gradeTxt(b.grade),
    meta: '共 ' + (total || '—') + ' ' + b.unitName,
    desc: b.desc,
    pct: p, cur,
    state: cur ? ('在读 · ' + p + '%')
      : (p >= 100 ? '已读完 · 点开回看' : (done > 0 ? '读到 ' + p + '% · 续读' : '未开始 · 点开开读'))
  };
}

/* 本地演示书 → 卡片（回落态，形状与 serverCard 一致） */
const localCards = computed(() => {
  bump.value;
  return Object.keys(BOOKS).map((id) => {
    const B = BOOKS[id], b = S.books[id];
    const p = Math.round(b.done / B.total * 100);
    return {
      key: 'l' + id, localKey: id,
      cover: '', coverBad: false,
      initial: B.title.charAt(0),
      name: B.title, author: B.author,
      tag: B.tag || '', gradeTxt: '',
      meta: '共 ' + B.total + ' ' + B.unitName,
      desc: (B.units && B.units[0] && B.units[0].b) || '',
      pct: p, cur: (id === S.cur) && S.picked,
      state: ((id === S.cur) && S.picked) ? ('在读 · ' + p + '%')
        : (p >= 100 ? '已读完 · 点开回看' : (b.done > 0 ? '读到 ' + p + '% · 续读' : '未开始 · 点开开读'))
    };
  });
});

const shelfCards = computed(() => (serverOk.value
  ? serverBooks.value.map(serverCard)
  : localCards.value));
const shelfNote = computed(() => (serverOk.value
  ? '书单来自管理端 · 分类筛选 + 下拉刷新'
  : '演示书单（书目接口暂无数据）· 点书即可切换在读'));

/* ---------- 3D 书架（抖音式立体书架，2026-11-24） ----------
   只换渲染层：数据仍是 shelfCards（服务端书单/分类/分页全部复用）。
   不满意 → 把 SHELF_3D 改 false，旧 .shelf-grid 卡片列表原样回来 */
const SHELF_3D = false;                  /* 2026-11-24 3D 版试过不满意，回退旧卡片列表；要再试改 true */
const hoverKey = ref('');                /* 悬停/聚焦的书：抽出的第二来源（在读书常驻抽出） */

/* 每本书的高低厚薄按序号稳定生成（i*系数取余，不随机，刷新不变脸） */
function b3Style(i, c) {
  const out = c.cur || hoverKey.value === c.key;
  return {
    '--h': (156 + ((i * 23) % 5) * 8) + 'px',     /* 156..188 高低错落（温和） */
    '--th': (30 + ((i * 13) % 3) * 6) + 'px',     /* 30..42 厚薄不一 */
    '--cw': 'var(--b3-cw, 76px)',
    '--ry': (out ? -34 : (-58 - ((i * 11) % 3) * 6)) + 'deg',  /* 站立书 -58/-64/-70 抖音式参差；抽出转正露封面 */
    '--z': String(i + 1)
  };
}
/* 书架下方信息行：优先显示悬停的书，没有就停在在读那本 */
const infoCard = computed(() => {
  const cs = shelfCards.value;
  return cs.find((c) => c.key === hoverKey.value) || cs.find((c) => c.cur) || null;
});

async function loadShelf(first) {
  const r = await fetchBookList({
    lastId: first ? null : shelfCursor, size: SHELF_SIZE, tagId: curBookTagId.value
  });
  if (!r || !r.ok) {
    if (first) serverOk.value = false;      /* 接口不通 → 本地演示书单接管 */
    return false;
  }
  serverOk.value = true;
  shelfMore.value = !!r.hasMore;
  if (first) { serverBooks.value = r.list; shelfCursor = r.lastId; }
  else { serverBooks.value = serverBooks.value.concat(r.list); shelfCursor = r.lastId; }
  return true;
}

async function refreshShelf() {
  if (shelfRefreshing.value) return;
  shelfRefreshing.value = true;
  try { await loadShelf(true); } finally { shelfRefreshing.value = false; }
}

async function shelfLoadMore() {
  if (shelfLoading.value || shelfRefreshing.value || !serverOk.value || !shelfMore.value) return;
  shelfLoading.value = true;
  try { await loadShelf(false); } finally { shelfLoading.value = false; }
}

/* 分类切换：服务端模式重拉第一页；本地模式没有真分类，不出 tab */
watch(shelfTab, () => { if (serverOk.value && shelfLoaded.value) refreshShelf(); });

/* --- 书架下拉刷新手势 + 触底加载（与首页同一套实现） --- */
const shelfWrapEl = ref(null);
const shelfSentinelEl = ref(null);
const shelfPullY = ref(0);
const shelfPullPhase = ref('idle');     /* idle | pulling | ready | refreshing */
const shelfPullStyle = computed(() => ({ height: shelfPullY.value + 'px' }));
const shelfPullText = computed(() => ({
  pulling: '下拉刷新', ready: '松手刷新', refreshing: '正在刷新…'
}[shelfPullPhase.value] || '下拉刷新'));

let shelfPullStartY = 0;
let shelfPullOn = false;

function shelfTouchStart(e) {
  if (!serverOk.value || shelfRefreshing.value) return;
  if (document.scrollingElement.scrollTop > 0) return;
  shelfPullStartY = e.touches[0].clientY;
  shelfPullOn = true;
}
function shelfTouchMove(e) {
  if (!shelfPullOn || shelfRefreshing.value) return;
  const dy = e.touches[0].clientY - shelfPullStartY;
  if (dy <= 0 || document.scrollingElement.scrollTop > 0) {
    shelfPullY.value = 0; shelfPullPhase.value = 'idle'; return;
  }
  if (dy > 4) e.preventDefault();
  shelfPullY.value = Math.min(dy * 0.45, 110);
  shelfPullPhase.value = shelfPullY.value >= PULL_TH ? 'ready' : 'pulling';
}
async function shelfTouchEnd() {
  if (!shelfPullOn) return;
  shelfPullOn = false;
  if (shelfPullPhase.value !== 'ready') { shelfPullY.value = 0; shelfPullPhase.value = 'idle'; return; }
  shelfPullPhase.value = 'refreshing';
  shelfPullY.value = 46;
  await refreshShelf();
  shelfPullY.value = 0;
  shelfPullPhase.value = 'idle';
}

let shelfIO = null;
function watchShelfSentinel() {
  if (shelfIO) { shelfIO.disconnect(); shelfIO = null; }
  if (!shelfSentinelEl.value) return;
  shelfIO = new IntersectionObserver((ents) => {
    if (ents.some((x) => x.isIntersecting)) shelfLoadMore();
  }, { rootMargin: '360px' });
  shelfIO.observe(shelfSentinelEl.value);
}

function pickCard(c) {
  if (c.localKey) { pickBook(c.localKey); return; }
  const b = serverBooks.value.find((x) => x.id === c.sid);
  if (b) activateSrvBook(b);
}

/* ---------- 服务端在读书（/user/book/current_read_book）----------
   sortId    = 最后读完的章节 sort_id → 进度分子（% 环 / 已读 N 章）+ 目录打勾的基准
   chapterId = 那一章的 id → 「上次读到」定位、继续阅读直进
   ⚠️ 后端 changeCurrentRead 目前用 state 单行切换，换书可能丢上一本的 sort_id，
   所以本地 S.books['sv'+id].done 取 max(本地, 服务端) 兜一层，后端修好后自然收敛 */
const srvLastTitle = computed(() => {
  if (!isSvCur.value || !srvLastChId.value) return '';
  const i = svTocRows.value.findIndex((c) => c.id === srvLastChId.value);
  if (i < 0) return '';
  return svTocRows.value[i].title || ('第 ' + (i + 1) + ' ' + (BOOK.value ? BOOK.value.unitName : '章'));
});

/* 指针可能落在已加载目录之外（默认只拉 20 章）：按需续拉，最多 3 页，
   否则「上次读到」空着、指针附近的打勾也不准 */
async function ensureMarkLoaded() {
  const id = srvLastChId.value;
  if (!id || !isSvCur.value) return;
  for (let i = 0; i < 3 && svTocMore.value && svTocReady.value; i++) {
    if (svTocRows.value.some((c) => c.id === id)) return;
    await loadSvToc(false);
  }
}

async function adoptSrvReading(rd) {
  const sid = rd.bookId;
  const key = 'sv' + sid;
  srvRegister({
    sid, name: rd.bookName, cover: rd.cover, author: rd.author,
    unitName: rd.unitName, chapters: rd.chapterCount, tagName: rd.tagName, grade: rd.grade
  });
  try { sessionStorage.setItem('xj-srvbook', JSON.stringify(SRV[key])); } catch (e) { /* noop */ }
  if (!S.books[key]) S.books[key] = { done: 0, answers: {}, mastered: [], msgs: [] };
  const total = rd.chapterCount || 0;
  /* done 是后端真值；老接口没这个字段时退回 min(sortId, total) 兜底 */
  const doneApi = rd.done != null
    ? rd.done
    : (total ? Math.min(rd.sortId || 0, total) : (rd.sortId || 0));
  srvDone.value = doneApi;
  srvLastChId.value = rd.chapterId || 0;
  S.books[key].done = Math.max(S.books[key].done || 0, doneApi);
  S.cur = key;
  S.picked = true;
  RD.save(S);
  touch();
  svTocRows.value = []; svTocCursor = null; svTocReady.value = false; svTocMore.value = false;
  await loadSvToc(true);
  await ensureMarkLoaded();
}

/* 服务端书 → 在读：注册 SRV + 建本地进度条目 + 拉第一页目录 */
function activateSrvBook(b) {
  srvRegister(b);
  const key = 'sv' + (b.sid != null ? b.sid : b.id);
  const sid = b.sid != null ? b.sid : b.id;
  /* 存 SRV meta 快照：刷新后 ReadView 直进正文 / ReadingView 恢复 hero 都用它 */
  try { sessionStorage.setItem('xj-srvbook', JSON.stringify(SRV[key])); } catch (e) { /* noop */ }
  if (!S.books[key]) S.books[key] = { done: 0, answers: {}, mastered: [], msgs: [] };
  /* 同步后端在读指针（失败只告警：本地视图照常可读） */
  changeCurrentRead(sid).then((r) => {
    if (!r.ok) console.warn('[read] 切换在读失败：', r.msg);
  });
  /* 换书：后端指针要等 change_current_read 落库后才指向新书，这里先把本地指针清零，
     避免上一本的 chapterId 被当成新书的「上次读到」 */
  srvLastChId.value = 0;
  srvDone.value = 0;
  if (S.cur === key) {
    S.picked = true;
    RD.save(S);
    touch();
    view.value = 'reading';
  } else {
    S.cur = key;
    S.picked = true;
    tocPage.value = 1;
    RD.save(S);
    touch();
    view.value = 'reading';
    window.scrollTo(0, 0);
    toast('已切换到《' + b.name + '》');
  }
  svTocRows.value = []; svTocCursor = null; svTocReady.value = false; svTocMore.value = false;
  loadSvToc(true);
}

/* 刷新后 SRV 为空：先从 sessionStorage 找回 SRV meta 快照（activateSrvBook 存的） */
function restoreSrvMeta() {
  if (!isSvCur.value || SRV[S.cur]) return;
  try {
    const m = JSON.parse(sessionStorage.getItem('xj-srvbook') || 'null');
    if (m && ('sv' + m.sid) === String(S.cur)) SRV[S.cur] = m;
  } catch (e) { /* noop */ }
}

function pickBook(id) {
  /* 新用户默认 cur 可能恰好就是要读的书 —— 早退前也要记「选过」，
     否则点了开读，在读页还停在选书引导 */
  if (id === S.cur) {
    S.picked = true;
    RD.save(S);
    touch();
    view.value = 'reading';
    return;
  }
  S.cur = id;
  S.picked = true;                            /* 明确选过书：在读页切换打卡视图 */
  tocPage.value = 1;
  RD.save(S);
  touch();
  view.value = 'reading';
  window.scrollTo(0, 0);
  toast('已切换到《' + BOOKS[id].title + '》');
}

/* 选书引导的推荐位：服务端书单有货用服务端前 3 本，否则本地前三本 */
const recommends = computed(() => {
  bump.value;
  if (serverOk.value && serverBooks.value.length) {
    return serverBooks.value.slice(0, 3).map((b) => ({
      key: 's' + b.id, localKey: null,
      sid: b.id,
      cover: b.cover, initial: b.name.charAt(0),
      title: b.name,
      meta: b.author + ' · 共 ' + (b.chapters || '—') + ' ' + b.unitName
    }));
  }
  return ['ltxz', 'zhsx', 'kcj'].filter((k) => BOOKS[k]).map((k) => ({
    key: 'l' + k, localKey: k, cover: '', initial: BOOKS[k].title.charAt(0),
    title: BOOKS[k].title,
    meta: BOOKS[k].author + ' · 共 ' + BOOKS[k].total + ' ' + BOOKS[k].unitName
  }));
});

function pickRecommend(r) {
  if (r.localKey) { pickBook(r.localKey); return; }
  const b = serverBooks.value.find((x) => x.id === r.sid);
  if (b) { activateSrvBook(b); return; }
  switchView('shelf');
}

function switchView(v) {
  view.value = v;
  if (v === 'shelf') tocPage.value = 1;
}

/* ---------- 留言墙 ---------- */
const wallEl = ref(null);
const msgIn = ref('');

/* 服务端弹幕（/user/danmaku/list）：只要在读书是服务端书就拉，不再等读完。
   本地演示书没有服务端 id → 只显示本地留言。
   ⚠️ SRV 书 B.id 是键名 'sv5'，数字主键在 B.sid 上 */
const srvDm = ref([]);
async function loadSrvDanmaku() {
  const B = BOOK.value;
  if (!B || !isSvCur.value || !B.sid) { srvDm.value = []; return; }
  const r = await fetchDanmakuList(B.sid);
  if (!r.ok) console.warn('[dm] 弹幕列表获取失败：', r.msg);
  srvDm.value = r.ok ? r.list : [];
}

/* 墙上的卡片 = 本地留言 + 一问卡片 + 服务端弹幕（本地在前，自己写的优先看见） */
const wallCards = computed(() => {
  const b = BP.value || {};
  const local = (b.msgs || []).slice();
  Object.keys(b.answers || {}).forEach((n) => {
    const a = b.answers[n];
    if (a && a.text) local.push({ t: a.text, meta: '一问 · ' + (BOOK.value ? BOOK.value.unitName : '') + ' ' + n, ...myAvatarTag() });
  });
  return local.concat(srvDm.value);
});
const todayStr = () => RD.dstr(new Date());

/* 弹幕头像口径与顶栏一致：登录态用会话 avatar（后端下发），游客回落本地档案；
   na = 昵称，做首字母色块兜底 + 兜底色 hash 种子。
   本地留言把 av/na 存进 msgs 快照；将来接服务端弹幕时 VO 带上 av/na，渲染零改动 */
function myAvatarTag() {
  const s = auth.user;
  if (s && !s.guest) return { av: s.avatar || '', na: s.name || '我' };
  const p = stGetJSON('xj-profile', {}) || {};
  return { av: p.avatar || '', na: p.name || '我' };
}

function paintWall() {
  if (!BOOK.value || !wallEl.value) return;
  renderWall(wallEl.value, wallCards.value, todayStr());
}

/* 弹幕尺寸依赖视口，窗口变化要重排 */
let rsTimer = 0;
function onResize() {
  clearTimeout(rsTimer);
  rsTimer = setTimeout(paintWall, 300);
}

/* 服务端弹幕跟随当前书：换书 / SRV 注册完成（BOOK.id 出现）都要重拉 */
watch(() => BOOK.value && BOOK.value.id, (id) => {
  if (id && isSvCur.value) loadSrvDanmaku();
  else srvDm.value = [];
});

watch([() => S.cur, () => BP.value && BP.value.done, () => BP.value && (BP.value.msgs || []).length, srvDm], async () => {
  await nextTick();
  paintWall();
});

function addMsg() {
  const v = msgIn.value.trim();
  if (!v) { toast('先写一句话，再贴上去'); msgIn.value = ''; return; }
  const B = BOOK.value;

  /* 服务端书：直接进 /user/danmaku/add；成功后本地 append 快照（不存 msgs，
     否则下次重拉服务端列表会出现同一条弹幕重复两颗）。
     new:true 让重建渲染也带 dm-new 醒目态（srvDm 是真 ref，watch 重建即可，不走 appendWall）。
     失败回落本地 msgs，留言不丢 */
  if (B && isSvCur.value && B.sid) {
    const snap = { t: v, meta: '', new: true, ...myAvatarTag() };
    addDanmaku(B.sid, v).then((r) => {
      if (r.ok) {
        srvDm.value = [snap].concat(srvDm.value);
        toast('已贴上留言墙');
      } else {
        console.warn('[dm] 弹幕发送失败：', r.msg);
        const b = BP.value;
        b.msgs = b.msgs || [];
        b.msgs.unshift({ t: v, meta: '留言 · ' + todayStr(), d: Date.now(), ...myAvatarTag() });
        RD.save(S);
        touch();
        nextTick(() => { if (wallEl.value) appendWall(wallEl.value, b.msgs[0], 0, todayStr()); });
        toast('网络不稳，留言先存在本地');
      }
      if (FX && FX.burstFrom) FX.burstFrom(document.getElementById('msg-add'), 12);
    });
    msgIn.value = '';
    return;
  }

  /* 本地演示书：维持原留言流程 */
  const b = BP.value;
  b.msgs = b.msgs || [];
  b.msgs.unshift({ t: v, meta: '留言 · ' + todayStr(), d: Date.now(), ...myAvatarTag() });
  RD.save(S);
  msgIn.value = '';
  touch();
  nextTick(() => {
    if (wallEl.value) appendWall(wallEl.value, b.msgs[0], 0, todayStr());
  });
  if (FX && FX.burstFrom) FX.burstFrom(document.getElementById('msg-add'), 12);
  toast('已贴上留言墙');
}

/* ---------- 留言表情面板（与首页评论同一套定位） ---------- */
const emojiBtn = ref(null);
const emojiPanel = ref(null);
const emojiOpen = ref(false);
const emojiStyle = ref({});

function placeEmoji() {
  const btn = emojiBtn.value, panel = emojiPanel.value;
  if (!btn || !panel) return;
  const r = btn.getBoundingClientRect();
  const pw = panel.offsetWidth || 258;
  const ph = panel.offsetHeight || 250;
  const left = Math.min(Math.max(8, r.left), Math.max(8, window.innerWidth - pw - 8));
  let top = r.top - ph - 8;
  if (top < 8) top = Math.min(r.bottom + 8, window.innerHeight - ph - 8);
  emojiStyle.value = { left: Math.round(left) + 'px', top: Math.round(Math.max(8, top)) + 'px' };
}

async function toggleEmoji() {
  emojiOpen.value = !emojiOpen.value;
  if (!emojiOpen.value) return;
  await nextTick();
  if (emojiPanel.value && window.EMOJI && !emojiPanel.value.dataset.ready) {
    window.EMOJI.render(emojiPanel.value, { def: '学习' });   /* 阅读场景默认停在「学习」 */
    emojiPanel.value.dataset.ready = '1';
  }
  placeEmoji();
}

function onPanelClick(e) {
  const cell = e.target.closest('.emoji-cell');
  if (!cell) return;
  const em = cell.textContent;
  const inp = document.getElementById('msg-in');
  if (!inp) return;
  if (inp.value.length + em.length > 60) return;              /* 程序赋值绕过 maxlength，自己挡一道 */
  const s = inp.selectionStart == null ? inp.value.length : inp.selectionStart;
  const t = inp.selectionEnd == null ? s : inp.selectionEnd;
  msgIn.value = inp.value.slice(0, s) + em + inp.value.slice(t);
  const pos = s + em.length;
  nextTick(() => {
    inp.focus();
    try { inp.setSelectionRange(pos, pos); } catch (err) { /* noop */ }
  });
}

function onDocClick(e) {
  if (!emojiOpen.value) return;
  if (emojiPanel.value && emojiPanel.value.contains(e.target)) return;
  if (emojiBtn.value && emojiBtn.value.contains(e.target)) return;
  emojiOpen.value = false;
}

/* ---------- 生命周期 ---------- */
onMounted(async () => {
  /* ?wall=1：无头验证旁路 —— 切到昆虫记（预置已读完 + 演示留言）看弹幕墙。
     注意 hash 路由下 query 在 # 后面，必须读 route.query 而不是 location.search */
  if (route.query.wall) { S.cur = 'kcj'; touch(); }
  paintWall();
  loadSrvDanmaku();
  window.addEventListener('resize', onResize);
  document.addEventListener('click', onDocClick);
  nextTick(syncRing);

  /* ① 在读书籍：后端有记录就接管在读视图（sortId→进度、chapterId→续读），
     没有则保持本地判定；接口失败静默回落本地 xj-reading。
     用户明确选过本地演示书时不抢占（原型期演示书与真书目并存） */
  const srvRd = await fetchCurrentReadBook();
  if (srvRd.ok && srvRd.book) {
    hasServerReading.value = true;
    const localPicked = !!(S.picked && BOOKS[S.cur]);
    /* 当前已切到另一本服务端书（刚换书、后端还没回写）：不回滚用户的选择；
       否则一律以在读书籍为准 —— 每次进页用服务端 sortId/chapterId 刷新目录打勾与续读位置 */
    const onOtherSrv = isSvCur.value && String(S.cur) !== 'sv' + srvRd.book.bookId;
    if (!localPicked && !onOtherSrv) adoptSrvReading(srvRd.book);
  }

  /* ② 书单/分类：进页面就拉（引导页的推荐位也要用） */
  fetchBookTags().then((r) => {
    if (r && r.ok && r.list.length) bookTags.value = r.list;
  }).catch(() => {});
  await loadShelf(true);
  shelfLoaded.value = true;
  await nextTick();
  watchShelfSentinel();

  /* 上次会话停在一本服务端书上：书单里找得回 meta 就恢复目录；找不到走 sessionStorage */
  if (isSvCur.value && !SRV[S.cur]) {
    const hit = serverBooks.value.find((x) => ('sv' + x.id) === String(S.cur));
    if (hit) srvRegister(hit);
    restoreSrvMeta();
    if (SRV[S.cur]) loadSvToc(true);
    /* SRV 注册/恢复不是响应式写操作 —— bump 一下让 BOOK computed（只依赖 bump）
       抛掉缓存的 null，否则刷新进服务端书会永远卡在「正在加载书目信息…」 */
    touch();
  }

  /* ③ 书架下拉刷新手势（只对服务端书单生效） */
  if (shelfWrapEl.value) {
    shelfWrapEl.value.addEventListener('touchstart', shelfTouchStart, { passive: true });
    shelfWrapEl.value.addEventListener('touchmove', shelfTouchMove, { passive: false });
    shelfWrapEl.value.addEventListener('touchend', shelfTouchEnd, { passive: true });
  }
});
onBeforeUnmount(() => {
  clearTimeout(rsTimer);
  clearTimeout(toastTimer);
  if (shelfIO) shelfIO.disconnect();
  window.removeEventListener('resize', onResize);
  document.removeEventListener('click', onDocClick);
});
</script>

<template>
  <div>
    <!-- 视图切换：在读 / 书架 -->
    <div class="view-tabs reveal" role="tablist" aria-label="阅读视图切换">
      <button type="button" class="view-tab" :class="{ active: view === 'reading' }"
              role="tab" :aria-selected="view === 'reading' ? 'true' : 'false'"
              aria-controls="view-reading" @click="switchView('reading')">在读</button>
      <button type="button" class="view-tab" :class="{ active: view === 'shelf' }"
              role="tab" :aria-selected="view === 'shelf' ? 'true' : 'false'"
              aria-controls="view-shelf" @click="switchView('shelf')">书架</button>
    </div>

    <!-- ============ 视图一：在读 ============ -->
    <div v-show="view === 'reading'" id="view-reading" role="tabpanel">

      <!-- 新用户（没有任何在读信息）：不硬撑 hero，给选书引导 -->
      <section v-if="noReading" class="section reveal" style="margin-top:18px">
        <div class="panel rd-guide">
          <p class="rg-t">📖 你还没有开始读</p>
          <p class="rg-sub">挑一本感兴趣的书，点「开读」就能打卡记进度 —— 推荐从这几本开始：</p>
          <div class="rg-row">
            <button v-for="r in recommends" :key="r.key" class="rg-card" type="button" @click="pickRecommend(r)">
              <img v-if="r.cover && !coverBad[r.cover]" class="rg-cover" :src="r.cover" alt=""
                   @error="coverBad[r.cover] = true">
              <span v-else class="book-spine">{{ r.initial }}</span>
              <span class="rg-main">
                <b>{{ r.title }}</b>
                <small>{{ r.meta }}</small>
              </span>
              <span class="rg-go">开读 ›</span>
            </button>
          </div>
          <div class="rg-acts">
            <button class="btn-brand" type="button" @click="switchView('shelf')">去书架选书</button>
          </div>
        </div>
      </section>

      <!-- 在读 hero：服务端书 SRV 未恢复前 BOOK 可能为空 —— 给加载中占位 -->
      <section v-else-if="BOOK" class="hero reveal">        <div class="hero-ring" ref="ringEl" :data-ring="pct" role="img" :aria-label="'本书阅读进度 ' + pct + '%'">
          <svg viewBox="0 0 120 120" aria-hidden="true">
            <circle class="track" cx="60" cy="60" r="50"></circle>
            <circle class="val" cx="60" cy="60" r="50"></circle>
          </svg>
          <div class="hero-ring-txt">
            <b>{{ pct }}</b><span>% 读</span>
          </div>
        </div>

        <div class="hero-body">
          <p class="hero-title">《{{ BOOK.title }}》· {{ BOOK.unitName }} {{ curCh }}</p>
          <p class="hero-meta">已读 {{ doneShown }} / {{ BOOK.total }} {{ BOOK.unitName }} · 连续打卡 {{ streak }} 天</p>
          <p v-if="srvLastTitle" class="hero-meta">上次读到「{{ srvLastTitle }}」· 点「继续阅读」接着看</p>
          <div class="chips">
            <span class="chip brand">{{ BOOK.tag || '必读书目' }}</span>
            <span class="chip">{{ BOOK.author }}</span>
            <span class="chip">共 {{ BOOK.total }} {{ BOOK.unitName }}</span>
            <span v-if="BOOK.qEnabled" class="chip">配阅读题</span>
          </div>

          <div style="margin-top:14px; display:flex; gap:10px; flex-wrap:wrap">
            <button ref="btnCheckinEl" class="btn-brand" :class="{ 'btn-ghost': isToday }" type="button"
                    :disabled="isToday" @click="openPanel">
              <template v-if="isToday">今日已打卡 · {{ BOOK.unitName }} {{ curCh }} 已读</template>
              <template v-else>今日打卡 · 读完{{ BOOK.unitName }} {{ curCh }}</template>
            </button>
            <button class="btn-ghost" type="button" @click="continueRead">继续阅读</button>
            <button class="btn-ghost" type="button" @click="scrollToToc">看目录</button>
            <button class="btn-ghost" type="button" @click="switchView('shelf')">换本书</button>
          </div>

          <!-- 打卡面板：读完点一下，记下今天读到第几篇 -->
          <div v-show="panelOpen" class="rd-panel">
            <p class="rd-panel-t">今天读到第几篇？</p>
            <div class="rd-stepper">
              <button type="button" aria-label="减一篇" @click="step(-1)">−</button>
              <b>{{ pendingCh }}</b>
              <button type="button" aria-label="加一篇" @click="step(1)">＋</button>
              <span class="rd-panel-hint">读了多久可选可不选</span>
            </div>
            <div class="rd-mins">
              <button v-for="m in [15, 30, 45, 60]" :key="m" class="rd-min" :class="{ on: pendingMin === m }"
                      type="button" @click="pickMin(m)">{{ m === 60 ? '1 小时' : m + ' 分钟' }}</button>
            </div>
            <button class="btn-brand" type="button" @click="saveCheckin">记下 · 打卡</button>
          </div>
        </div>
      </section>

      <!-- 服务端书 meta 还没恢复（刷新后第一次进在读页）：给个加载中占位，别硬撑 hero -->
      <section v-else class="section reveal" style="margin-top:18px">
        <div class="panel">
          <p class="rg-t" style="text-align:center">正在加载书目信息…</p>
        </div>
      </section>

      <!-- 目录：选书引导态不显示（还没选定书，目录无从谈起） -->
      <section v-if="!noReading && BOOK" class="section reveal">
        <h2 class="section-title">目录 <span class="count">{{ tocSub }}</span></h2>
        <div class="panel">
          <div id="toc" class="toc">
            <button v-for="r in tocList" :key="r.n" type="button" class="toc-row"
                    :class="{ done: r.done, cur: r.cur }" @click="openUnit(r.n)">
              <span class="toc-ck">{{ r.done ? '✓' : r.n }}</span>
              <span class="toc-main">
                <b class="toc-t">{{ r.t }}</b>
                <small class="toc-b">{{ r.b }}</small>
              </span>
              <i v-if="r.dot" class="toc-dot" :class="r.dot" :title="r.dot === 'ok' ? '一问已答' : '一问待答'"></i>
              <span class="toc-go">去阅读 ›</span>
            </button>
          </div>

          <!-- 服务端目录：游标加载更多（章节分页不做下拉刷新） -->
          <template v-if="isSvCur">
            <p v-if="svTocErr" class="hint" style="padding:10px 14px;color:var(--danger, #c0392b)">{{ svTocErr }}</p>
            <div v-if="svTocMore" class="mp-more">
              <button class="mp-more-btn" type="button" :disabled="svTocLoading" @click="loadSvToc(false)">
                {{ svTocLoading ? '加载中…' : '加载更多' }}
              </button>
            </div>
            <div v-else-if="svTocReady && svTocRows.length" class="feed-more feed-end">— 已加载全部 {{ svTocRows.length }} 篇 —</div>
          </template>

          <!-- 本地目录：本地分页翻页器 -->
          <div v-if="!isSvCur && tocPages > 1" class="toc-pager">
            <button type="button" class="toc-pg" :disabled="tocRows.page <= 1" @click="gotoPage(tocRows.page - 1)">‹ 上一页</button>
            <span class="toc-pg-n">第 {{ tocRows.page }} / {{ tocPages }} 页 · {{ tocRows.start }}–{{ tocRows.end }} {{ BOOK.unitName }}</span>
            <button type="button" class="toc-pg" :disabled="tocRows.page >= tocPages" @click="gotoPage(tocRows.page + 1)">下一页 ›</button>
          </div>

          <div class="check-strip">
            <span>最近 7 天</span>
            <i aria-hidden="true"><b v-for="(on, i) in strip7" :key="i" :class="{ on }"></b></i>
            <span>{{ stripTxt }}</span>
          </div>
        </div>
      </section>

      <!-- 留言墙：不再等读完 —— 在读页常驻；服务端书的弹幕来自 /user/danmaku/list，本地留言混排 -->
      <section v-if="!noReading && BOOK" class="section reveal">
        <h2 class="section-title">留言墙
          <span class="count">· 《{{ BOOK.title }}》 · 写给这本书的话</span>
        </h2>
        <div class="panel">
          <div class="dm-stage" ref="wallEl"></div>
          <p class="dm-hint">留言像弹幕一样慢慢漂过 · 鼠标放上去会停下来</p>
          <div class="msg-compose">
            <div class="emoji-wrap">
              <button ref="emojiBtn" class="emoji-btn" type="button" title="表情" aria-label="插入表情"
                      @click.stop="toggleEmoji">😊</button>
              <div ref="emojiPanel" v-show="emojiOpen" class="emoji-panel cmt-emoji-pop"
                   :style="emojiStyle" @click="onPanelClick"></div>
            </div>
            <input id="msg-in" v-model="msgIn" maxlength="60" placeholder="写一句话，留给这本书…"
                   @keydown.enter.prevent="addMsg">
            <button id="msg-add" class="btn-brand" type="button" @click="addMsg">贴上去</button>
          </div>
        </div>
      </section>
    </div>

    <!-- ============ 视图二：书架 ============ -->
    <div v-show="view === 'shelf'" id="view-shelf" role="tabpanel" ref="shelfWrapEl">
      <section class="section reveal" style="margin-top:18px">
        <h2 class="section-title">书架 <span class="count">· {{ shelfNote }}</span>
          <button v-if="serverOk" class="feed-refresh" type="button"
                  :disabled="shelfRefreshing" @click="refreshShelf">
            {{ shelfRefreshing ? '刷新中…' : '刷新' }}
          </button>
        </h2>

        <!-- 下拉刷新指示器（与首页同一套手势，仅服务端书单生效） -->
        <div v-if="serverOk" class="pull-ind" :style="shelfPullStyle" aria-hidden="true">
          <i class="pi-ico" :class="{ ready: shelfPullPhase === 'ready', spinning: shelfPullPhase === 'refreshing' }">↑</i>
          <span>{{ shelfPullText }}</span>
        </div>

        <!-- 分类筛选：书目分类接口有货才出现（本地演示书单没有可筛的维度） -->
        <div v-if="shelfTabs.length > 1" class="tag-opts mp-tabs shelf-tabs">
          <button v-for="t in shelfTabs" :key="t" class="tag-opt" :class="{ active: shelfTab === t }"
                  type="button" @click="shelfTab = t">{{ t }}</button>
        </div>

        <!-- 3D 书架（抖音式立体书架）：数据同 shelfCards；不满意把 SHELF_3D 改 false 即回退 -->
        <template v-if="SHELF_3D">
          <div v-if="shelfCards.length" class="b3-scene">
            <div class="b3-row" role="list" aria-label="书架书单">
              <button v-for="(c, i) in shelfCards" :key="c.key" class="b3-book"
                      :class="['b3-c' + (i % 4), { out: c.cur || hoverKey === c.key, isc: c.cur }]"
                      :style="b3Style(i, c)" type="button" role="listitem"
                      :aria-label="'《' + c.name + '》 ' + c.state"
                      @click="pickCard(c)"
                      @mouseenter="hoverKey = c.key" @mouseleave="hoverKey = ''"
                      @focus="hoverKey = c.key" @blur="hoverKey = ''">
                <span class="b3-body" aria-hidden="true">
                  <span class="b3-face b3-spine">
                    <span class="b3-vt">{{ c.name }}</span>
                    <span class="b3-no">{{ String(i + 1).padStart(2, '0') }}</span>
                    <span class="b3-read"><i :style="{ width: c.pct + '%' }"></i></span>
                  </span>
                  <span class="b3-face b3-front">
                    <img v-if="c.cover && !c.coverBad" :src="c.cover" alt=""
                         @error="coverBad[c.cover] = true">
                    <span v-else class="b3-initial">{{ c.initial }}</span>
                  </span>
                  <span class="b3-face b3-top"></span>
                  <span class="b3-face b3-back"></span>
                </span>
              </button>
              <span class="b3-board" aria-hidden="true"></span>
            </div>
            <div class="b3-info">
              <template v-if="infoCard">
                <span class="b3-info-t">{{ infoCard.name }}</span>
                <span class="b3-info-m">{{ infoCard.author }} · {{ infoCard.meta }}</span>
                <span class="b3-info-s" :class="{ on: infoCard.cur }">{{ infoCard.state }}</span>
                <span class="book-prog b3-prog"><i :style="{ width: infoCard.pct + '%' }"></i></span>
              </template>
              <span v-else class="b3-info-m">把书脊抽出来看看 · 点一本开始阅读</span>
            </div>
          </div>
          <p v-else class="hint" style="padding:10px 14px">书架上还没有书 · 下拉或点「刷新」试试</p>
        </template>

        <!-- 旧版书架卡片（回退保底：SHELF_3D=false 时走这里） -->
        <div v-else class="shelf-grid">
          <button v-for="c in shelfCards" :key="c.key" class="shelf-book" :class="{ current: c.cur }"
                  type="button" @click="pickCard(c)">
            <img v-if="c.cover && !c.coverBad" class="book-cover" :src="c.cover" alt=""
                 @error="coverBad[c.cover] = true">
            <span v-else class="book-spine">{{ c.initial }}</span>
            <span class="shelf-main">
              <span class="shelf-title-row">
                <span class="shelf-title">{{ c.name }}</span>
                <span v-if="c.tag" class="chip brand shelf-chip">{{ c.tag }}</span>
                <span v-if="c.gradeTxt" class="chip shelf-chip">{{ c.gradeTxt }}</span>
              </span>
              <span class="shelf-meta">{{ c.author }} · {{ c.meta }}</span>
              <span v-if="c.desc" class="shelf-desc">{{ c.desc }}</span>
              <span class="book-prog"><i :style="{ width: c.pct + '%' }"></i></span>
              <span class="shelf-state">{{ c.state }}</span>
            </span>
          </button>
        </div>

        <!-- 分页（仅服务端书单）：触底自动加载 + 桌面端「加载更多」 -->
        <template v-if="serverOk">
          <div ref="shelfSentinelEl" class="feed-sentinel" aria-hidden="true"></div>
          <div v-if="shelfMore" class="mp-more">
            <button class="mp-more-btn" type="button" :disabled="shelfLoading" @click="shelfLoadMore">
              {{ shelfLoading ? '加载中…' : '加载更多' }}
            </button>
          </div>
          <div v-else-if="shelfCards.length" class="feed-more feed-end">— 没有更多了 —</div>
        </template>
      </section>
    </div>

    <!-- 轻提示 -->
    <div class="q-toast" :class="{ on: !!toastMsg }" role="status" aria-live="polite">{{ toastMsg }}</div>
  </div>
</template>
