<script setup>
/* ============================================================
   阅读正文（?ch=n）
   ------------------------------------------------------------
   只管排版与阅读交互：字号、阅读进度条、读完打卡、每篇一问。
   正文原型期是占位段落（版权文本不能内置），正式版由服务端下发。
   ============================================================ */
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { BOOKS, QBANK, RD, SRV, srvRegister } from '../lib/books.js';
import { fetchChapterList, fetchChapterInfo, markChapterRead } from '../lib/session.js';
import { FX } from '../lib/fx.js';

const route = useRoute();
const router = useRouter();

/* ---------- 状态 ---------- */
const S = RD.load();
const bump = ref(0);
const touch = () => { bump.value++; };

/* ---------- 服务端书模式（?bid= 后端书 id）----------
   目录：/user/chapter/list 游标拉全（size 50，一页不够自动续拉）
   正文：/user/chapter/get_info?id= → 纯文本按空行分段
   进度：S.books['sv'+id]（打卡机制与本地书完全一致）
   setup 内同步进入 —— 模板首渲染就要求 BOOK 存在，不能等 onMounted */
const SV_CH_SIZE = 50;
const SV_TOC = {};                     /* sid → 章节数组（模块级缓存，翻篇不重拉） */
const srvBid = ref(null);
const srvToc = ref([]);
const srvTocReady = ref(false);
const isSrv = computed(() => srvBid.value != null);

async function loadSrvToc(sid) {
  if (SV_TOC[sid]) { srvToc.value = SV_TOC[sid]; srvTocReady.value = true; return; }
  const out = [];
  let cursor = null;
  for (let guard = 0; guard < 20; guard++) {          /* 20 页 = 1000 章，防接口异常死循环 */
    const r = await fetchChapterList({ bookId: sid, lastSortId: cursor, size: SV_CH_SIZE });
    if (!r || !r.ok) break;
    out.push(...r.list);
    if (!r.hasMore) { cursor = null; break; }
    cursor = r.lastSortId;
  }
  SV_TOC[sid] = out;
  srvToc.value = out;
  srvTocReady.value = true;
}

function enterSrvMode(bid) {
  srvBid.value = bid;
  const key = 'sv' + bid;
  if (!SRV[key]) {
    try {
      const m = JSON.parse(sessionStorage.getItem('xj-srvbook') || 'null');
      if (m && String(m.sid) === String(bid)) SRV[key] = m;      /* meta 快照直接用 */
    } catch (e) { /* noop */ }
  }
  if (!SRV[key]) {
    SRV[key] = { id: key, sid: bid, title: '书目 ' + bid, author: '',
                 unitName: '章', total: 0, tag: '', qEnabled: false, units: [], asks: null };
  }
  if (S.cur !== key) S.cur = key;
  if (!S.books[key]) S.books[key] = { done: 0, answers: {}, mastered: [], msgs: [] };
  RD.save(S);
  touch();
}

const qbInit = parseInt(route.query.bid, 10);
if (qbInit) enterSrvMode(qbInit);
if (qbInit) loadSrvToc(qbInit);

/* 书内翻篇走 query 变化（组件复用）；换了书（bid 变）要重进服务端模式 */
watch(() => route.query.bid, () => {
  const qb = parseInt(route.query.bid, 10);
  if (qb && qb !== srvBid.value) { enterSrvMode(qb); loadSrvToc(qb); }
});

/* ---------- 状态 ---------- */
const BOOK = computed(() => {
  bump.value;
  return BOOKS[S.cur] || SRV[S.cur] ||
    { id: S.cur, title: '', author: '', unitName: '章', total: 0, qEnabled: false, units: [], asks: null };
});
const BP = computed(() => { bump.value; return S.books[S.cur]; });

/* 总篇数：本地 = 书 meta；服务端 = 已拉到的目录长度 */
const totalAll = computed(() => (isSrv.value
  ? (srvTocReady.value ? srvToc.value.length : 0)
  : BOOK.value.total));

const ch = computed(() => {
  /* ?cid= 章节 id（服务端在读书给的 pointer）：目录全量拉完后按 id 反查显示序号。
     目录只加载了第一页时序号不可信，所以优先认 id */
  const cid = parseInt(route.query.cid, 10);
  if (isSrv.value && cid > 0 && srvToc.value.length) {
    const i = srvToc.value.findIndex((c) => c.id === cid);
    if (i >= 0) return i + 1;
  }
  const raw = parseInt(route.query.ch, 10);
  const n = parseInt(raw, 10);
  const done = BP.value ? BP.value.done : 0;
  const total = totalAll.value;
  if (!total) return n || (done + 1);
  if (!n || n < 1 || n > total) return Math.min(done + 1, total);
  return n;
});

const unit = computed(() => {
  const B = BOOK.value;
  if (isSrv.value) {
    const c = srvToc.value[ch.value - 1];
    return { t: (c && c.title) || ('第 ' + ch.value + ' ' + B.unitName), b: (c && c.desc) || '' };
  }
  return B.units[ch.value - 1] || { t: '第 ' + ch.value + ' ' + B.unitName, b: '' };
});

/* 这一章是否已读：服务端书认后端下发的 readState（逐章真值）；
   老接口没这个字段时退回 sortId 比对（仅兼容，不再主用） */
const readAlready = computed(() => {
  if (isSrv.value) {
    const c = srvToc.value[ch.value - 1];
    if (!c) return false;
    if (c.read != null) return !!c.read;
    return !!(c.sortId && BP.value && c.sortId <= BP.value.done);
  }
  return BP.value.done >= ch.value;
});

/* 本书是否给这一篇配了题（书级开关 + 篇级题目）
   读后题引用题库（qid → QBANK），支持三种题型：
   T1 选择（点选项对答案）· T2 填空（输入比对）· T3 简答（采分点关键词判分）；
   旧版手写题（无 qid、带 q/points/ref 的数据）仍按简答方式作答与判分 */
const ask = computed(() => {
  const B = BOOK.value;
  const a = (B.qEnabled && B.asks && B.asks[ch.value]) || null;
  if (!a) return null;
  if (a.qid) {
    const q = QBANK[a.qid];
    if (!q) return null;
    return {
      qid: q.id, kind: q.type, q: q.stem,
      options: q.options, answer: q.answer, blanks: q.blanks || [],
      points: q.points, ref: q.expl
    };
  }
  return { kind: 'T3', q: a.q, points: a.points, ref: a.ref, legacy: true };
});
const KIND_NAME = { T1: '选择', T2: '填空', T3: '简答' };
const LET = ['A', 'B', 'C', 'D', 'E', 'F'];
const kindName = computed(() => KIND_NAME[ask.value && ask.value.kind] || '');
/* T2：题干按 {{n}} 占位切开，占位处内联输入框 */
const askParts = computed(() => ((ask.value && ask.value.q) || '').split(/\{\{\d+\}\}/));

/* ---------- 正文 ----------
   服务端书：get_info 拉纯文本，按空行分段（\r\n 统一成 \n）；
   模板用 {{ }} 渲染自动转义，无 XSS 风险。
   本地书：原型演示段落（版权文本不能内置）。 */
const svBody = ref({ loading: false, err: '', paras: [] });

async function loadSrvBody() {
  if (!isSrv.value || !srvTocReady.value) return;
  const c = srvToc.value[ch.value - 1];
  if (!c) { svBody.value = { loading: false, err: '', paras: [] }; return; }
  svBody.value = { loading: true, err: '', paras: [] };
  const r = await fetchChapterInfo(c.id);
  if (!r || !r.ok || !r.ch) {
    svBody.value = { loading: false, err: (r && r.msg) || '正文加载失败', paras: [] };
    return;
  }
  const paras = String(r.ch.content || '').replace(/\r\n/g, '\n')
    .split(/\n{2,}/).map((s) => s.trim()).filter(Boolean);
  svBody.value = { loading: false, err: paras.length ? '' : '这一章还没录入正文', paras };
}

watch([ch, srvTocReady], () => { loadSrvBody(); }, { immediate: true });

const CN_NUM = '一二三四五六';
const bodyParas = computed(() => {
  if (isSrv.value) return svBody.value.paras.map((text) => ({ demo: false, text }));
  const B = BOOK.value, u = unit.value;
  const out = [
    { demo: true, text: '（原型演示文本 · 正式版这里显示由管理端下发的正版章节内容，此页只负责舒适的排版与阅读交互。）' }
  ];
  for (let i = 1; i <= 6; i++) {
    out.push({
      demo: false,
      text: '这里是《' + B.title + '》' + u.t.replace(/ · /g, '，') +
        '的正文第' + CN_NUM.charAt(i - 1) + '段。放上占位文字是为了看真实的阅读版面：' +
        '段首空两格、两倍行距、合适的字号与页宽，读久了眼睛不累。'
    });
    if (i === 3) {
      out.push({ demo: true, text: '（正式版可在此插入插图 / 批注提示 / 生词注释，样式已预留。）' });
    }
  }
  return out;
});

const metaText = computed(() => (
  '《' + BOOK.value.title + '》· ' + BOOK.value.author +
  ' · ' + BOOK.value.unitName + ' ' + ch.value + ' / ' + (totalAll.value || '…') +
  (readAlready.value ? ' · 已读 ✓' : '')
));

/* ---------- 字号（存本机） ---------- */
const FS = ref(17);
try {
  const saved = parseInt(localStorage.getItem('xj-rfs'), 10);
  if (saved) FS.value = Math.min(24, Math.max(14, saved));
} catch (e) { /* 隐私模式下忽略 */ }

function changeFs(d) {
  FS.value = Math.min(24, Math.max(14, FS.value + d));
  try { localStorage.setItem('xj-rfs', String(FS.value)); } catch (e) { /* noop */ }
}

/* ---------- 阅读进度条 ---------- */
const prog = ref(0);
function onScroll() {
  const h = document.documentElement;
  const max = h.scrollHeight - h.clientHeight;
  prog.value = max > 0 ? Math.min(100, Math.round(h.scrollTop / max * 100)) : 0;
}

/* ---------- 轻提示 ---------- */
const toastMsg = ref('');
let toastTimer = 0;
function toast(msg) {
  toastMsg.value = msg;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { toastMsg.value = ''; }, 2200);
}

/* ---------- 翻页 ---------- */
function goCh(n) {
  if (n < 1 || (totalAll.value && n > totalAll.value)) return;
  router.push(isSrv.value
    ? { name: 'read', query: { ch: n, bid: srvBid.value } }
    : { name: 'read', query: { ch: n } });
}

/* ---------- 每篇一问 ---------- */
const askOpen = ref(false);
const askText = ref('');            /* T3 简答作答 */
const askPick = ref('');            /* T1 已选字母 */
const askBlanks = ref([]);          /* T2 各空输入 */
const askRes = ref(null);           /* { kind, ... , ts } */

const askCount = computed(() => askText.value.replace(/\s/g, '').length);
const allHit = computed(() => !!askRes.value && askRes.value.hits === askRes.value.total);

function normAns(s) { return String(s == null ? '' : s).replace(/\s+/g, '').toLowerCase(); }

function gradeAsk(text) {
  const a = ask.value;
  const hitIdx = [];
  (a.points || []).forEach((p, i) => {
    for (let j = 0; j < p.k.length; j++) {
      if (text.indexOf(p.k[j]) !== -1) { hitIdx.push(i); break; }
    }
  });
  return { kind: 'T3', text, hits: hitIdx.length, total: (a.points || []).length, hitIdx, ts: Date.now() };
}

function openAsk() {
  if (!ask.value) return false;
  const prev = BP.value.answers[ch.value];
  askRes.value = prev || null;
  askText.value = prev && prev.kind === 'T3' ? (prev.text || '') : '';
  askPick.value = prev && prev.kind === 'T1' ? prev.pick : '';
  const nb = (ask.value.blanks || []).length;
  askBlanks.value = prev && prev.kind === 'T2' && Array.isArray(prev.vals)
    ? prev.vals.slice() : Array.from({ length: nb }, () => '');
  askOpen.value = true;
  return true;
}

function hitOf(i) {
  return !!askRes.value && (askRes.value.hitIdx || []).indexOf(i) !== -1;
}

const askBtnEl = ref(null);
function submitAsk() {
  const a = ask.value;
  let r = null;
  if (a.kind === 'T1') {
    if (!askPick.value) { toast('先选一个选项，再交答案'); return; }
    r = { kind: 'T1', pick: askPick.value, right: askPick.value === a.answer, ts: Date.now() };
  } else if (a.kind === 'T2') {
    const vals = askBlanks.value.map((v) => (v || '').trim());
    if (vals.some((v) => !v)) { toast('把空都填上，再交答案'); return; }
    const oks = vals.map((v, i) => normAns(v) === normAns(a.blanks[i] || ''));
    r = { kind: 'T2', vals, oks, right: oks.every(Boolean), ts: Date.now() };
  } else {
    const text = askText.value.trim();
    if (!text) { toast('先写两句你的理解，再交答案'); return; }
    r = gradeAsk(text);
  }
  const b = BP.value;
  b.answers = b.answers || {};
  b.answers[ch.value] = r;
  RD.save(S);
  askRes.value = r;
  touch();
  if (FX && FX.burstFrom && askBtnEl.value) FX.burstFrom(askBtnEl.value, r.right ? 12 : 8);
  if (r.kind === 'T1') toast(r.right ? '答对了！' : '不对哦 —— 正确答案是 ' + a.answer);
  else if (r.kind === 'T2') toast(r.right ? '全对！' : '有空没填对 —— 对照一下正确答案');
  else toast(r.hits === r.total ? '全中！采分点 ' + r.hits + '/' + r.total : '收到 · 命中 ' + r.hits + '/' + r.total + ' 个采分点');
}

function nextChapter() {
  askOpen.value = false;
  if (totalAll.value && ch.value < totalAll.value) goCh(ch.value + 1);
  else router.push({ name: 'reading' });
}

function skipAsk() {
  askOpen.value = false;
  router.push({ name: 'reading' });
}

/* ---------- 读完打卡：记进度 → 配题弹一问，否则回目录 ---------- */
let backTimer = 0;
const finishBtnEl = ref(null);

/* 服务端书：把「读完这一章」写回后端（user_chapter_read + current_read 指针）。
   必须用目录里的真 chapterId / sortId —— sort_id 有洞，显示序号 ≠ sortId。
   失败只告警：本地进度已记，不阻塞阅读 */
function pushReadRecord() {
  if (!isSrv.value || srvBid.value == null) return;
  const c = srvToc.value[ch.value - 1];
  if (!c || !c.id) return;
  markChapterRead({
    bookId: srvBid.value, chapterId: c.id, sortId: c.sortId || ch.value
  }).then((r) => {
    if (!r.ok) console.warn('[read] 阅读记录提交失败：', r.msg);
  });
}

function finish() {
  const already = readAlready.value;
  RD.checkin(S, ch.value, 0);
  /* 服务端书：本地先标记这一章已读（后端可能还没落库，回目录/再进要立刻看到 ✓）。
     计数 +1 而不是取 sortId —— sort_id 有洞，拿它当章数会虚高 */
  const c0 = isSrv.value ? srvToc.value[ch.value - 1] : null;
  if (c0 && !c0.read) {
    c0.read = true;
    if (BP.value) {
      BP.value.done = (BP.value.done || 0) + 1;
      RD.save(S);
    }
  }
  pushReadRecord();
  touch();
  if (FX && FX.burstFrom && finishBtnEl.value) FX.burstFrom(finishBtnEl.value, already ? 8 : 14);
  toast(already ? '打卡已记 · 今天读到' + BOOK.value.unitName + ' ' + ch.value
    : '读完了！' + BOOK.value.unitName + ' ' + ch.value + ' 已打卡');

  if (openAsk()) return;                       /* 有题：弹窗，答完/跳过再回目录 */
  backTimer = setTimeout(() => router.push({ name: 'reading' }), 950);
}

/* ---------- 生命周期 ---------- */
function refreshTitle() {
  document.title = unit.value.t + ' · 阅读 · 学迹';
}

watch(ch, () => {
  askOpen.value = false;
  askText.value = '';
  askPick.value = '';
  askBlanks.value = [];
  askRes.value = null;
  nextTick(refreshTitle);
});

onMounted(() => {
  refreshTitle();
  window.addEventListener('scroll', onScroll, { passive: true });
  nextTick(onScroll);
});
onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll);
  clearTimeout(toastTimer);
  clearTimeout(backTimer);
});
</script>

<template>
  <div>
    <div class="rdprog" aria-hidden="true"><i :style="{ width: prog + '%' }"></i></div>

    <div class="reader">
      <!-- 顶栏：回目录 · 字号 -->
      <div class="reader-top">
        <RouterLink class="btn-ghost" :to="{ name: 'reading' }">‹ 目录</RouterLink>
        <div class="reader-fs" role="group" aria-label="正文字号">
          <button type="button" aria-label="缩小字号" @click="changeFs(-1)">A−</button>
          <button type="button" aria-label="放大字号" @click="changeFs(1)">A＋</button>
        </div>
      </div>

      <!-- 篇目头 -->
      <h1 class="reader-title">{{ unit.t }}</h1>
      <p class="reader-meta">{{ metaText }}</p>
      <div v-if="unit.b" class="reader-brief">{{ unit.b }}</div>

      <!-- 正文（本地书为演示文本；服务端书 get_info 拉正文，空行分段） -->
      <article class="reader-body" :style="{ fontSize: FS + 'px' }">
        <p v-if="isSrv && svBody.loading" class="demo">正文加载中…</p>
        <p v-else-if="isSrv && svBody.err" class="demo">{{ svBody.err }}</p>
        <p v-else-if="isSrv && !bodyParas.length" class="demo">这一章还没录入正文</p>
        <p v-for="(p, i) in bodyParas" :key="i" :class="{ demo: p.demo }">{{ p.text }}</p>
      </article>

      <!-- 底部：上一篇 / 读完打卡 / 下一篇 -->
      <div class="reader-foot">
        <button class="btn-ghost" type="button" :disabled="ch <= 1" @click="goCh(ch - 1)">‹ 上一篇</button>
        <button ref="finishBtnEl" class="btn-brand" :class="{ 'btn-ghost': readAlready }" type="button" @click="finish">
          {{ readAlready ? '本篇已读 ✓ · 记一下打卡' : '读完这篇 · 打卡' }}
        </button>
        <button class="btn-ghost" type="button" :disabled="totalAll ? ch >= totalAll : false" @click="goCh(ch + 1)">下一篇 ›</button>
      </div>
    </div>

    <!-- 每篇一问：T1 选择 / T2 填空 / T3 简答（qid 引用题库；旧手写题按简答） -->
    <div v-if="askOpen && ask" class="askmask">
      <div class="askpop" role="dialog" aria-modal="true" aria-labelledby="ap-title">
        <p id="ap-title" class="askpop-t">
          每{{ BOOK.unitName }}一问 · {{ BOOK.unitName }} {{ ch }}
          <span class="chip">{{ kindName }}题</span>
        </p>

        <!-- T1 选择：点选项 → 交答案 -->
        <template v-if="ask.kind === 'T1'">
          <p class="ask-q">{{ ask.q }}</p>
          <div class="ask-opts">
            <button v-for="(o, i) in ask.options" :key="i" type="button" class="ask-opt"
                    :class="{ picked: askPick === LET[i] && !askRes,
                              right: askRes && LET[i] === ask.answer,
                              wrong: askRes && askRes.pick === LET[i] && !askRes.right }"
                    :disabled="!!askRes" @click="askPick = LET[i]">
              <b>{{ LET[i] }}</b><span>{{ o }}</span>
            </button>
          </div>
        </template>

        <!-- T2 填空：占位处内联输入 -->
        <template v-else-if="ask.kind === 'T2'">
          <p class="ask-q ask-q-t2">
            <template v-for="(seg, i) in askParts" :key="i"><span>{{ seg }}</span><input
              v-if="i < ask.blanks.length" v-model="askBlanks[i]" class="ask-blank"
              :disabled="!!askRes"
              :class="{ ok: askRes && askRes.oks[i], bad: askRes && !askRes.oks[i] }"
              autocomplete="off"></template>
          </p>
        </template>

        <!-- T3 简答 -->
        <template v-else>
          <p class="ask-q">{{ ask.q }}</p>
          <textarea class="q-ta" rows="3" v-model="askText" :readonly="!!askRes"
                    placeholder="写两句话，说说你的理解…"></textarea>
        </template>

        <div v-if="!askRes" class="ask-foot">
          <span class="ask-count">{{ ask.kind === 'T3' ? askCount + ' 字' : '' }}</span>
          <button ref="askBtnEl" class="btn-brand" type="button" @click="submitAsk">交答案</button>
        </div>

        <div v-else class="ask-result">
          <template v-if="ask.kind === 'T1'">
            <div class="ask-head">
              <span class="chip" :class="askRes.right ? 'ok' : 'danger'">{{ askRes.right ? '答对了' : '答错了' }}</span>
              <span v-if="askRes.right" style="font-size:12.5px;color:var(--ok);font-weight:500">选得准</span>
              <span v-else style="font-size:12.5px;color:var(--text-3)">正确答案：{{ ask.answer }}</span>
            </div>
          </template>

          <template v-else-if="ask.kind === 'T2'">
            <div class="ask-head">
              <span class="chip" :class="askRes.right ? 'ok' : 'warn'">{{ askRes.right ? '全对' : '有空没填对' }}</span>
            </div>
            <div class="ask-pts">
              <span v-for="(bl, i) in ask.blanks" :key="i" class="chip" :class="askRes.oks[i] ? 'ok' : 'danger'">
                {{ askRes.oks[i] ? '✓ ' : '✗ 正确：' }}{{ bl }}
              </span>
            </div>
          </template>

          <template v-else>
            <div class="ask-head">
              <span class="chip" :class="allHit ? 'ok' : 'warn'">命中采分点 {{ askRes.hits }} / {{ askRes.total }}</span>
              <span v-if="allHit" style="font-size:12.5px;color:var(--ok);font-weight:500">答得挺全</span>
            </div>
            <div class="ask-pts">
              <span v-for="(p, i) in ask.points" :key="i" class="chip" :class="hitOf(i) ? 'ok' : 'danger'">
                {{ hitOf(i) ? '✓ ' : '✗ ' }}{{ p.label }}
              </span>
            </div>
          </template>

          <p class="ask-ref"><b style="font-weight:500">参考答案 / 解析：</b>{{ ask.ref }}</p>
        </div>

        <div class="askpop-foot">
          <button v-if="!askRes" class="btn-ghost" type="button" @click="skipAsk">先不答，回目录</button>
          <button v-else class="btn-brand" type="button" @click="nextChapter">
            {{ totalAll && ch < totalAll ? '下一' + BOOK.unitName + ' ›' : '回目录 · 全书读完' }}
          </button>
        </div>
      </div>
    </div>

    <!-- 轻提示 -->
    <div class="q-toast" :class="{ on: !!toastMsg }" role="status" aria-live="polite">{{ toastMsg }}</div>
  </div>
</template>
