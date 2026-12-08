<script setup>
/* ============================================================
   作答记录（学生端统一记录页）
   ------------------------------------------------------------
   学生所有做过的题（跨天），逐题「题干 / 我的作答 / 参考答案 /
   采分点 / 解析 / 得分」。数据源：
     1) GET /user/problem/history?days=N 后端真数据（最近 N 天，0=不限）；
     2) 后端未连通 → 回落 xj-attempts 本地真实作答缓存（原型兼容）；
     都没有 → 空状态，绝不加载演示假数据。
   展示样式复用今日完成报告的 rpt-*（全局类，零新增 CSS）。
   ============================================================ */
import { ref, computed, onMounted } from 'vue';
import { RouterLink } from 'vue-router';
import QB from '../lib/qbank.js';
import { mathHTML, plain, choiceLetters, rightAnswerText } from '../lib/fmt.js';
import { todayText, setPageSub } from '../lib/nav.js';
import { fetchHistoryAttempts } from '../lib/problemApi.js';

const RANGES = [
  { v: 7,  label: '近 7 天' },
  { v: 30, label: '近 30 天' },
  { v: 0,  label: '全部' }
];

const rows = ref([]);        /* 当前范围（range）内的作答行，倒序 */
const loaded = ref(false);
const range = ref(30);
const filter = ref('all');   /* all / right / wrong */
const subjF = ref('');       /* 科目筛选，''=全部 */
const openExp = ref({});

function ymd(d) {
  const p = (n) => String(n).padStart(2, '0');
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
}

/* ---------- 本地回落（后端未连通时）：xj-attempts 本地真实作答缓存 ---------- */
const blockOf = {};
QB.bank.forEach((b) => (b.items || []).forEach((it) => { blockOf[it.id] = b; }));

function rowOf(itemId, ans, at) {
  const it = QB.bank.reduce((acc, b) => acc || (b.items || []).find((x) => x.id === itemId), null);
  if (!it) return null;
  const b = blockOf[itemId];
  let res;
  try { res = QB.grade(it, ans); } catch (e) { return null; }
  return {
    key: itemId, blockId: b && b.id, subject: (b && b.subject) || '', kp: (b && b.kp) || '',
    blockTitle: b && b.material ? b.material.title : QB.typeLabel(b ? b.type : it.type),
    item, ans, res, at, day: ymd(new Date(at)), from: ''
  };
}

function loadLocalRows(days) {
  const all = QB.attempts() || {};
  const floor = days > 0 ? new Date(Date.now() - days * 86400000) : new Date(0);
  floor.setHours(0, 0, 0, 0);
  return Object.keys(all)
    .filter((id) => all[id] && all[id].at >= floor.getTime())
    .map((id) => rowOf(id, all[id].ans, all[id].at))
    .filter(Boolean)
    .sort((a, b) => b.at - a.at);
}

/* ---------- 数据源：后端历史 → 本地缓存 → 空（绝不演示假数据） ---------- */
async function load() {
  loaded.value = false;
  const srv = await fetchHistoryAttempts(range.value);
  if (srv.ok) { rows.value = srv.rows; loaded.value = true; return; }
  rows.value = loadLocalRows(range.value);
  loaded.value = true;
}

function setRange(v) { if (range.value !== v) { range.value = v; load(); } }

/* ---------- 统计（只随时间范围变，不随列表筛选变） ---------- */
const rightN = computed(() => rows.value.filter((r) => r.res.ok).length);
const ratePct = computed(() => Math.round(rows.value.length ? rightN.value / rows.value.length * 100 : 0));
const gotScore = computed(() => Math.round(rows.value.reduce((s, r) => s + (+r.res.score || 0), 0) * 10) / 10);
const maxScore = computed(() => rows.value.reduce((s, r) => s + (+r.res.max || 0), 0));
const subjects = computed(() => {
  const m = {};
  rows.value.forEach((r) => { if (r.subject) m[r.subject] = (m[r.subject] || 0) + 1; });
  return Object.keys(m).sort((a, b) => m[b] - m[a]);
});

/* ---------- 列表筛选 + 按天分组 ---------- */
const shown = computed(() => rows.value.filter((r) => {
  if (subjF.value && r.subject !== subjF.value) return false;
  if (filter.value === 'right') return !!r.res.ok;
  if (filter.value === 'wrong') return !r.res.ok;
  return true;
}));
const groups = computed(() => {
  const m = new Map();
  shown.value.forEach((r) => {
    const k = r.day || '';
    if (!m.has(k)) m.set(k, { key: k, rows: [] });
    m.get(k).rows.push(r);
  });
  return [...m.values()];
});

/* 「2026-12-04」→「12月4日 · 周四」，今天/昨天用相对称呼 */
function dayLabel(key) {
  if (!key) return '更早';
  const d = new Date(key + 'T00:00:00');
  if (isNaN(d)) return key;
  const t = new Date(); t.setHours(0, 0, 0, 0);
  const diff = Math.round((t - d) / 86400000);
  if (diff === 0) return '今天';
  if (diff === 1) return '昨天';
  const wk = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()];
  return (d.getMonth() + 1) + '月' + d.getDate() + '日 · ' + wk;
}

/* ---------- 题面 / 作答（与今日完成报告同口径） ---------- */
function stemHTML(s) {
  return mathHTML(s).replace(/\{\{\d+\}\}/g, '＿＿');
}
function answerOf(r) {
  const it = r.item, ans = r.ans, res = r.res;
  if (it.type === 'choice') {
    const picked = Array.isArray(ans) ? ans : [];
    const texts = (it.options || []).filter((o) => picked.includes(o.id)).map((o) => plain(o.text));
    return choiceLetters(it, picked).map((l, i) => l + (texts[i] ? ' · ' + texts[i] : '')).join('、') || '（未选）';
  }
  if (it.type === 'fill_blank') {
    return (res.marks || []).map((m) => m.label + '：' + (m.val || '（空）')).join('　') || '（未填）';
  }
  return String(ans == null ? '' : ans).trim() || '（未答）';
}
function rightOf(r) {
  const it = r.item, res = r.res;
  if (it.type === 'fill_blank') return (res.marks || []).map((m) => m.label + '：' + m.need).join('　');
  return rightAnswerText(it);
}
function verdict(r) {
  if (r.res.unanswered) return { cls: 'skip', txt: '未答' };
  return r.res.ok ? { cls: 'ok', txt: '答对' } : { cls: 'bad', txt: '答错' };
}
function timeOf(r) {
  return r.at ? new Date(r.at).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' }) : '';
}

onMounted(() => {
  load();
  setPageSub('answer-history', todayText() + ' · 所有做过的题，题目 · 作答 · 答案 · 解析');
});
</script>

<template>
  <div class="rpt">
    <!-- 总览 -->
    <section class="rpt-hero reveal">
      <div class="rpt-hero-body">
        <h2 class="rpt-h">我做过的每一道题</h2>
        <p class="rpt-sub">{{ todayText() }} · 范围内共作答 {{ rows.length }} 题 · 来自真实作答记录</p>
        <div class="rpt-stats">
          <div class="rpt-stat"><b>{{ rows.length }}</b><span>作答题数</span></div>
          <div class="rpt-stat"><b>{{ rightN }}</b><span>答对</span></div>
          <div class="rpt-stat"><b>{{ ratePct }}<small>%</small></b><span>正确率</span></div>
          <div class="rpt-stat"><b>{{ gotScore }}<small>/{{ maxScore }}</small></b><span>获得分数</span></div>
        </div>
      </div>
    </section>

    <!-- 题目与作答 -->
    <section class="rpt-panel reveal">
      <h3 class="rpt-h3">题目与作答 <small>题干 · 我的作答 · 参考答案 · 解析</small></h3>

      <div class="rpt-filters">
        <button v-for="rg in RANGES" :key="rg.v" type="button"
                :class="{ on: range === rg.v }" @click="setRange(rg.v)">{{ rg.label }}</button>
        <button v-for="s in subjects" :key="s" type="button"
                :class="{ on: subjF === s }" @click="subjF = subjF === s ? '' : s">{{ s }}</button>
      </div>
      <div class="rpt-filters">
        <button type="button" :class="{ on: filter === 'all' }" @click="filter = 'all'">全部 {{ rows.length }}</button>
        <button type="button" :class="{ on: filter === 'right' }" @click="filter = 'right'">答对 {{ rightN }}</button>
        <button type="button" :class="{ on: filter === 'wrong' }" @click="filter = 'wrong'">答错 {{ rows.length - rightN }}</button>
      </div>

      <div v-if="loaded && !shown.length" class="rpt-empty">这个筛选下暂时没有作答记录。</div>

      <div v-for="g in groups" :key="g.key" class="rpt-group">
        <div class="rpt-group-h">
          <span class="rpt-subj">{{ dayLabel(g.key) }}</span>
          <b>{{ g.key && g.key !== '更早' ? g.key : '' }}</b>
          <span class="rpt-group-n">{{ g.rows.length }} 题</span>
        </div>

        <article v-for="r in g.rows" :key="r.key + r.at" class="rpt-q">
          <div class="rpt-q-head">
            <span class="rpt-type">{{ QB.typeShort(r.item.type) }}</span>
            <span class="rpt-verdict" :class="verdict(r).cls">{{ verdict(r).txt }}</span>
            <span class="rpt-score">{{ r.res.score }}/{{ r.res.max }} 分</span>
            <span v-if="timeOf(r)" class="rpt-time">{{ timeOf(r) }}</span>
            <span class="rpt-kp">{{ r.subject }}<template v-if="r.kp"> · {{ r.kp }}</template></span>
          </div>

          <div class="rpt-stem" v-html="stemHTML(r.item.stem)"></div>

          <div class="rpt-cols">
            <div class="rpt-ans mine">
              <p class="rpt-label">我的作答</p>
              <p class="rpt-val">{{ answerOf(r) }}</p>
              <p v-if="(r.res.hits || []).length || (r.res.miss || []).length" class="rpt-points">
                采分点：
                <span v-for="(h, i) in r.res.hits" :key="'h' + i" class="rpt-hit">✓ {{ h.point }}</span>
                <span v-for="(m, i) in r.res.miss" :key="'m' + i" class="rpt-miss">✗ {{ m.point }}</span>
              </p>
            </div>
            <div class="rpt-ans right">
              <p class="rpt-label">参考答案</p>
              <p class="rpt-val">{{ rightOf(r) }}</p>
            </div>
          </div>

          <button v-if="r.item.explanation" class="rpt-more" type="button"
                  @click="openExp[r.key] = !openExp[r.key]">
            {{ openExp[r.key] ? '收起解析 ▴' : '查看解析 ▾' }}
          </button>
          <div v-if="openExp[r.key] && r.item.explanation" class="rpt-exp" v-html="mathHTML(r.item.explanation)"></div>
        </article>
      </div>
    </section>

    <!-- 没有任何作答：空状态，绝不显示演示假数据 -->
    <section v-if="loaded && !rows.length" class="rpt-panel reveal">
      <div class="task-empty">
        <div class="task-empty-ico">📭</div>
        <p class="task-empty-t">还没有作答记录</p>
        <p class="task-empty-s">完成今日任务并提交作答后，这里会记录你做过的每一道题、作答与答案。</p>
        <p style="margin-top:14px"><RouterLink class="rpt-link" :to="{ name: 'daily' }">去做今日任务 →</RouterLink></p>
      </div>
    </section>

    <div class="rpt-foot">
      <RouterLink class="rpt-back" :to="{ name: 'daily' }">← 回到今日任务</RouterLink>
      <RouterLink class="rpt-back" :to="{ name: 'taskReport' }">看今日完成报告 →</RouterLink>
    </div>
  </div>
</template>
