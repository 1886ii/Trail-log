<script setup>
/* ============================================================
   首页
   ------------------------------------------------------------
   左：发布入口 + 记录流（用户发布在前，演示数据在后）
   右：天气 · 日历 · 每日一句 · 本周打卡
   表情面板全局只有一个，由这一层持有并按按钮位置浮层定位。
   ============================================================ */
import { ref, computed, onMounted, onBeforeUnmount, nextTick } from 'vue';
import { RouterLink } from 'vue-router';
import PostCard from '../components/PostCard.vue';
import VIcon from '../components/VIcon.vue';
import { auth } from '../lib/session.js';
import { fetchFeedPage } from '../lib/feed.js';
import { fetchActiveDays } from '../lib/taskApi.js';
import { stGetJSON, stSetJSON } from '../lib/storage.js';

/* ---------- 本周打卡：GET /user/task/active_days（task_finished 完成任务数） ----------
   一到日 7 格；没连通 / 没完成 = 空点，不造演示打卡。 */
const weekStrip = ref([]);            /* [{d, n, done, today, future}] 周一 → 周日 */
const weekDone = ref(0);
const activeMap = ref(new Map());     /* 真实打卡 Map<'YYYY-MM-DD', n>：本周打卡 + 日历绿点共用 */
async function loadWeek() {
  const r = await fetchActiveDays(62);   /* 覆盖本月全部日期，日历绿点不再写死演示数据 */
  const map = (r.ok && r.map) ? r.map : null;   /* 失败 = 全 0（结构完整，数字真实） */
  activeMap.value = map || new Map();
  const today = new Date(); today.setHours(0, 0, 0, 0);
  const mon = new Date(today);
  mon.setDate(today.getDate() - ((today.getDay() + 6) % 7));   /* 本周一 */
  const names = ['一', '二', '三', '四', '五', '六', '日'];
  const p = (x) => (x < 10 ? '0' + x : '' + x);
  const out = []; let done = 0;
  for (let i = 0; i < 7; i++) {
    const d = new Date(mon); d.setDate(mon.getDate() + i);
    const future = d > today;
    const n = future ? 0 : (map ? (map.get(d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate())) || 0) : 0);
    if (n > 0) done++;
    out.push({ d: names[i], n, done: n > 0, today: !future && i === (today.getDay() + 6) % 7, future });
  }
  weekStrip.value = out;
  weekDone.value = done;
}

/* ---------- 记录流：下拉刷新 + 分页加载（正式版 = 服务端分页） ---------- */
const SIZE = 6;                       /* 每页条数，与接口 size 参数一致 */
const PULL_TH = 64;                   /* 松手刷新的拉动阈值 px */

const feedList = ref([]);
const feedTotal = ref(null);          /* 游标模式没有 total（mock 兜底时有） */
const hasMore = ref(true);
const firstLoading = ref(true);
const loadingMore = ref(false);
const refreshing = ref(false);
let feedLastId = null;                /* 游标：下一页传上一页最后一条 id */

async function loadPage(first) {
  const r = await fetchFeedPage({ lastId: first ? null : feedLastId, size: SIZE });
  if (!r || !r.ok) return r;
  hasMore.value = !!r.hasMore;
  feedTotal.value = (r.total != null) ? r.total : null;
  return r;
}

/* 下拉刷新 / 刷新按钮共用：游标重置拉首页，整表替换 */
async function refresh() {
  if (refreshing.value) return;
  refreshing.value = true;
  try {
    const r = await loadPage(true);
    if (r) { feedList.value = r.list; feedLastId = r.lastId != null ? r.lastId : null; }
  } finally { refreshing.value = false; }
}

/* 触底追加下一页 */
async function loadMore() {
  if (loadingMore.value || refreshing.value || firstLoading.value || !hasMore.value) return;
  loadingMore.value = true;
  try {
    const r = await loadPage(false);
    if (r && r.list.length) {
      feedList.value = feedList.value.concat(r.list);
      feedLastId = r.lastId != null ? r.lastId : null;
    }
  } finally { loadingMore.value = false; }
}

/* --- 下拉刷新手势（touch；桌面端用「刷新」按钮） ---
   页面滚回顶部后继续往下拉 → 指示器跟随 → 超过阈值松手即刷新 */
const pullY = ref(0);
const pullPhase = ref('idle');        /* idle | pulling | ready | refreshing */
const pullStyle = computed(() => ({ height: pullY.value + 'px' }));
const pullText = computed(() => ({
  pulling: '下拉刷新', ready: '松手刷新', refreshing: '正在刷新…'
}[pullPhase.value] || '下拉刷新'));

let pullStartY = 0;
let pullOn = false;

function feedTouchStart(e) {
  if (refreshing.value) return;
  if (document.scrollingElement.scrollTop > 0) return;
  pullStartY = e.touches[0].clientY;
  pullOn = true;
}
function feedTouchMove(e) {
  if (!pullOn || refreshing.value) return;
  const dy = e.touches[0].clientY - pullStartY;
  if (dy <= 0 || document.scrollingElement.scrollTop > 0) {
    pullY.value = 0; pullPhase.value = 'idle'; return;
  }
  if (dy > 4) e.preventDefault();     /* 拉动期间拦住页面滚动（监听非 passive） */
  pullY.value = Math.min(dy * 0.45, 110);
  pullPhase.value = pullY.value >= PULL_TH ? 'ready' : 'pulling';
}
async function feedTouchEnd() {
  if (!pullOn) return;
  pullOn = false;
  if (pullPhase.value !== 'ready') { pullY.value = 0; pullPhase.value = 'idle'; return; }
  pullPhase.value = 'refreshing';
  pullY.value = 46;
  await refresh();
  pullY.value = 0;
  pullPhase.value = 'idle';
}

/* --- 触底哨兵：进入视口（含预加载余量）即翻下一页 --- */
const sentinelEl = ref(null);
const feedWrapEl = ref(null);
let feedIO = null;

function loadUserPosts() {
  const list = stGetJSON('xj-feed', []) || [];
  return list.map((p) => ({ ...p, mine: true }));
}

const me = computed(() => auth.user || { name: '小宇', initial: '宇' });

/* 自己发的帖子：评论落盘（演示帖 id 不在 xj-feed 里，落在这里是空操作） */
function persistComment(pid, c) {
  const list = stGetJSON('xj-feed', []) || [];
  const i = list.findIndex((p) => String(p.id) === String(pid));
  if (i < 0) return;
  if (!list[i].cmts) list[i].cmts = [];
  list[i].cmts.push(c);
  stSetJSON('xj-feed', list);
}

/* ---------- 日历 ---------- */
const now = new Date();
const calYear = now.getFullYear();
const calMonth = now.getMonth();
const calTitle = (calMonth + 1) + ' 月';

const calCells = computed(() => {
  const first = new Date(calYear, calMonth, 1);
  const start = (first.getDay() + 6) % 7;          /* 周一开头 */
  const days = new Date(calYear, calMonth + 1, 0).getDate();

  const p = (x) => (x < 10 ? '0' + x : '' + x);
  const marks = {};
  for (let d = 1; d <= days; d++) {
    const key = calYear + '-' + p(calMonth + 1) + '-' + p(d);
    if ((activeMap.value.get(key) || 0) > 0) marks[d] = 1;   /* 真实打卡：task_finished */
  }
  loadUserPosts().forEach((p) => {
    const d = new Date(p.ts);
    if (d.getFullYear() === calYear && d.getMonth() === calMonth) marks[d.getDate()] = 1;
  });

  const cells = [];
  for (let i = 0; i < start; i++) cells.push({ blank: true, key: 'b' + i });
  for (let d = 1; d <= days; d++) {
    cells.push({ d, today: d === now.getDate(), mark: !!marks[d], key: 'd' + d });
  }
  return cells;
});

const markCount = computed(() => calCells.value.filter((c) => c.mark).length);

/* ---------- 每日一句 ---------- */
const QUOTES = [
  ['种一棵树最好的时间是十年前，其次是现在。', '谚语'],
  ['我走得很慢，但我从不后退。', '林肯'],
  ['星光不问赶路人，时光不负有心人。', '大冰'],
  ['每一个不曾起舞的日子，都是对生命的辜负。', '尼采'],
  ['不要等待机会，而要创造机会。', '培根'],
  ['所谓努力，就是把不可能变成可能的过程。', '学迹']
];
const qIdx = ref(new Date().getDate() % QUOTES.length);
const quote = computed(() => QUOTES[qIdx.value]);

/* ---------- 评论表情面板（全局一个） ---------- */
const popEl = ref(null);
const popOpen = ref(false);
const popStyle = ref({});
let popBtn = null;
let popInput = null;

function placePop() {
  if (!popBtn || !popEl.value || !popOpen.value) return;
  const r = popBtn.getBoundingClientRect();
  const pw = popEl.value.offsetWidth || 252;
  const ph = popEl.value.offsetHeight || 190;
  const left = Math.min(Math.max(8, r.left), Math.max(8, window.innerWidth - pw - 8));
  let top = r.top - ph - 8;
  if (top < 8) top = Math.min(r.bottom + 8, window.innerHeight - ph - 8);
  popStyle.value = { left: Math.round(left) + 'px', top: Math.round(Math.max(8, top)) + 'px' };
}

async function openEmoji({ btn, input }) {
  /* 同一个按钮连点两次 = 收起 */
  if (popOpen.value && popBtn === btn) { closeEmoji(); return; }
  popBtn = btn;
  popInput = input;
  popOpen.value = true;
  await nextTick();
  if (popEl.value && window.EMOJI && !popEl.value.dataset.ready) {
    window.EMOJI.render(popEl.value, { def: '笑脸' });
    popEl.value.dataset.ready = '1';
  }
  placePop();
}

function closeEmoji() {
  popOpen.value = false;
  popBtn = null;
  popInput = null;
}

function onPopClick(e) {
  const cell = e.target.closest('.emoji-cell');
  if (!cell || !popInput) return;
  const em = cell.textContent;
  const inp = popInput;
  if (inp.value.length + em.length > 200) return;
  let s = inp.selectionStart;
  let t = inp.selectionEnd;
  if (s == null || t == null) { s = t = inp.value.length; }
  inp.value = inp.value.slice(0, s) + em + inp.value.slice(t);
  const pos = s + em.length;
  inp.focus();
  try { inp.setSelectionRange(pos, pos); } catch (err) { /* noop */ }
}

function onDocClick(e) {
  if (!popOpen.value) return;
  if (popEl.value && popEl.value.contains(e.target)) return;
  if (popBtn && popBtn.contains(e.target)) return;
  closeEmoji();
}
function onKey(e) { if (e.key === 'Escape') closeEmoji(); }
function onScroll() { if (popOpen.value) placePop(); }

onMounted(async () => {
  document.addEventListener('click', onDocClick);
  document.addEventListener('keydown', onKey);
  window.addEventListener('scroll', onScroll, true);
  window.addEventListener('resize', placePop);

  loadWeek();   /* 本周打卡：真实完成任务数 */
  feedWrapEl.value.addEventListener('touchstart', feedTouchStart, { passive: true });
  feedWrapEl.value.addEventListener('touchmove', feedTouchMove, { passive: false });
  feedWrapEl.value.addEventListener('touchend', feedTouchEnd);

  feedIO = new IntersectionObserver((ents) => {
    if (ents.some((x) => x.isIntersecting)) loadMore();
  }, { rootMargin: '360px 0px' });
  if (sentinelEl.value) feedIO.observe(sentinelEl.value);

  await refresh();
  firstLoading.value = false;
});
onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick);
  document.removeEventListener('keydown', onKey);
  window.removeEventListener('scroll', onScroll, true);
  window.removeEventListener('resize', placePop);
  if (feedIO) feedIO.disconnect();
});
</script>

<template>
  <div class="home-grid">
    <!-- ============ 左：发布入口 + 图文记录流 ============ -->
    <div class="home-feed">
      <RouterLink class="composer-entry reveal" :to="{ name: 'post' }">
        <span class="avatar">{{ me.initial || '学' }}</span>
        <span class="ce-fake">记一段感想、发几张照片、写条笔记……</span>
        <span class="ce-act" title="发图文">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
               stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M12 5v14" /><path d="M5 12h14" />
          </svg>
        </span>
      </RouterLink>

      <section class="section reveal" style="margin-top:16px">
        <h2 class="section-title">我的记录 <span class="count">· 图片、感想与笔记</span>
          <button class="feed-refresh" type="button" :disabled="refreshing" @click="refresh">
            {{ refreshing ? '刷新中…' : '刷新' }}
          </button>
        </h2>
        <div class="feed-wrap" ref="feedWrapEl">
          <!-- 下拉刷新指示器（高度随手势增长） -->
          <div class="pull-ind" :style="pullStyle">
            <span class="pi-ico" :class="{ ready: pullPhase === 'ready', spinning: pullPhase === 'refreshing' }">⇩</span>
            <span>{{ pullText }}</span>
          </div>
          <div class="feed">
            <PostCard v-for="(p, i) in feedList" :key="p.id || ('f' + i)"
                      :post="p" :seed="String(p.id || 'f' + i)"
                      @open-emoji="openEmoji" @persist-comment="persistComment" />
            <!-- 触底哨兵：进入视口自动翻下一页 -->
            <div class="feed-sentinel" ref="sentinelEl"></div>
            <p class="feed-more" v-if="firstLoading">正在加载…</p>
            <template v-else-if="feedList.length">
              <p class="feed-more" v-if="loadingMore">正在加载更多…</p>
              <p class="feed-more feed-end" v-else-if="!hasMore">— 已经到底了<template v-if="feedTotal != null"> · 共 {{ feedTotal }} 条</template> —</p>
            </template>
            <p class="feed-more" v-else>还没有记录，点上方输入框发布第一条吧</p>
          </div>
        </div>
      </section>
    </div>

    <!-- ============ 右：信息栏 ============ -->
    <aside class="home-side">
      <div class="side-card reveal">
        <p class="side-title">今天 · 你所在的城市</p>
        <div class="wx-now">
          <span class="wx-ico">⛅</span>
          <div>
            <p class="wx-temp">14<i>°C</i></p>
            <p class="wx-desc">多云 · 17° / 9° · 空气优</p>
          </div>
        </div>
        <div class="wx-forecast">
          <span class="wx-f"><span class="d">周日</span><span class="e">☀️</span><span>16°/8°</span></span>
          <span class="wx-f"><span class="d">周一</span><span class="e">🌧️</span><span>13°/10°</span></span>
          <span class="wx-f"><span class="d">周二</span><span class="e">☁️</span><span>12°/8°</span></span>
          <span class="wx-f"><span class="d">周三</span><span class="e">☀️</span><span>15°/7°</span></span>
        </div>
      </div>

      <div class="side-card reveal">
        <div class="cal-head">
          <b>{{ calTitle }}</b>
          <span>{{ calYear }}</span>
        </div>
        <div class="cal-grid">
          <span v-for="w in ['一', '二', '三', '四', '五', '六', '日']" :key="w" class="cal-wd">{{ w }}</span>
          <span v-for="c in calCells" :key="c.key"
                class="cal-day" :class="{ today: c.today, 'has-dot': c.mark }">
            {{ c.blank ? '' : c.d }}<i v-if="c.mark"></i>
          </span>
        </div>
        <p class="cal-note"><b>●</b> 有记录的日子 · 本月已记 <b>{{ markCount }}</b> 天</p>
      </div>

      <div class="side-card quote-card reveal">
        <p class="side-title">每日一句
          <button class="quote-refresh" type="button" @click="qIdx = (qIdx + 1) % QUOTES.length">换一句</button>
        </p>
        <p class="quote-text">{{ quote[0] }}</p>
        <p class="quote-author">—— {{ quote[1] }}</p>
      </div>

      <div class="side-card reveal">
        <p class="side-title">本周打卡 <span style="font-weight:400;color:var(--text-3)">{{ weekDone }} / 7 天</span></p>
        <div class="week-strip">
          <span v-for="(w, i) in weekStrip" :key="i" class="week-day" :class="{ done: w.done, today: w.today }">
            <i>{{ w.done ? '✓' : (w.future ? '' : '·') }}</i>{{ w.d }}
          </span>
        </div>
      </div>
    </aside>
  </div>

  <!-- 评论表情面板：全局共用一个，浮在按钮上方 -->
  <div class="emoji-panel cmt-emoji-pop" ref="popEl" v-show="popOpen"
       :style="popStyle" @click="onPopClick"></div>
</template>
