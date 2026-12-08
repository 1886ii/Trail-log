<script setup>
/* ============================================================
   今日完成报告（原型页）
   ------------------------------------------------------------
   完成今日任务后回看：完成度 + 答题统计 + 逐题「题干 / 我的作答 /
   参考答案 / 采分点 / 解析」。数据源：
     1) GET /user/problem/records 今日作答流水（后端真数据）；
     2) 后端未连通 → 回落 xj-attempts 本地缓存（原型兼容）；
     都没有 → 空状态，绝不加载演示假数据。
   页面自身不写存储，只做可视化。
   ============================================================ */
import { ref, computed, onMounted } from 'vue';
import { RouterLink } from 'vue-router';
import QB from '../lib/qbank.js';
import { mathHTML, plain, choiceLetters, rightAnswerText } from '../lib/fmt.js';
import { todayText, setPageSub } from '../lib/nav.js';
import { fetchTodayTask } from '../lib/taskApi.js';
import { fetchTodayAttempts } from '../lib/problemApi.js';

/* 小题 → 题组 反查表（错题本同理：只存指针，题面回查） */
const blockOf = {};
QB.bank.forEach((b) => (b.items || []).forEach((it) => { blockOf[it.id] = b; }));

const rows = ref([]);
const loaded = ref(false);
const taskTotal = ref(0);
const taskDone = ref(0);
const filter = ref('all');
const openExp = ref({});

function rowOf(itemId, ans, at) {
  const it = QB.bank.reduce((acc, b) => acc || (b.items || []).find((x) => x.id === itemId), null);
  if (!it) return null;
  const b = blockOf[itemId];
  const res = QB.grade(it, ans);
  return {
    key: itemId, blockId: b && b.id, subject: b && b.subject || '', kp: b && b.kp || '',
    blockTitle: b && b.material ? b.material.title : QB.typeLabel(b ? b.type : it.type),
    item: it, ans, res,
    time: at ? new Date(at).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' }) : ''
  };
}

/* 本地回落：xj-attempts（后端未连通时保留原型可看） */
function loadLocalRows() {
  const all = QB.attempts() || {};
  const start = new Date(); start.setHours(0, 0, 0, 0);
  return Object.keys(all)
    .filter((id) => all[id] && all[id].at >= start.getTime())
    .map((id) => rowOf(id, all[id].ans, all[id].at))
    .filter(Boolean);
}

/* 数据源优先级：后端今日作答流水 → 本地 attempts → 空（绝不演示假数据） */
async function loadRows() {
  const srv = await fetchTodayAttempts();
  if (srv.ok && srv.rows.length) { rows.value = srv.rows; loaded.value = true; return; }
  rows.value = loadLocalRows();
  loaded.value = true;
}

onMounted(() => {
  loadRows();
  setPageSub('task-report', todayText() + ' · 今日任务完成情况');
  fetchTodayTask().then(({ ok, task }) => {
    if (ok && task && task.items && task.items.length) {
      taskTotal.value = task.items.length;
      taskDone.value = Math.max(+task.finishedCount || 0, task.items.filter((t) => t.done).length);
    }
  });
});

/* ---------- 统计 ---------- */
const donePct = computed(() => Math.round(taskTotal.value ? taskDone.value / taskTotal.value * 100 : 0));
const shown = computed(() => rows.value.filter((r) => {
  if (filter.value === 'right') return !!r.res.ok;
  if (filter.value === 'wrong') return !r.res.ok;
  return true;
}));
const groups = computed(() => {
  const m = {};
  shown.value.forEach((r) => {
    const k = r.blockId || r.subject || '其他';
    if (!m[k]) m[k] = { key: k, title: r.blockTitle, subject: r.subject, kp: r.kp, rows: [] };
    m[k].rows.push(r);
  });
  return Object.values(m);
});
const rightN = computed(() => rows.value.filter((r) => r.res.ok).length);
const ratePct = computed(() => Math.round(rows.value.length ? rightN.value / rows.value.length * 100 : 0));
const gotScore = computed(() => Math.round(rows.value.reduce((s, r) => s + (+r.res.score || 0), 0) * 10) / 10);
const maxScore = computed(() => rows.value.reduce((s, r) => s + (+r.res.max || 0), 0));
const subjects = computed(() => {
  const m = {};
  rows.value.forEach((r) => { if (r.subject) m[r.subject] = (m[r.subject] || 0) + 1; });
  return Object.keys(m).map((k) => ({ name: k, n: m[k] }))
    .sort((a, b) => b.n - a.n)
    .map((s) => ({ ...s, pct: Math.round(s.n / rows.value.length * 100) }));
});
const RING = 2 * Math.PI * 48;

/* ---------- 题面 / 作答 ---------- */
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
  return String(ans || '').trim() || '（未答）';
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
</script>

<template>
  <div class="rpt">
    <!-- 完成度总览 -->
    <section class="rpt-hero reveal">
      <div class="rpt-ring">
        <svg viewBox="0 0 120 120" aria-hidden="true">
          <circle class="rpt-ring-bg" cx="60" cy="60" r="48"></circle>
          <circle class="rpt-ring-val" cx="60" cy="60" r="48"
                  :stroke-dasharray="(RING * donePct / 100) + ' ' + RING"></circle>
        </svg>
        <div class="rpt-ring-txt"><b>{{ donePct }}%</b><span>今日完成</span></div>
      </div>
      <div class="rpt-hero-body">
        <h2 class="rpt-h">今天，做完了这些事</h2>
        <p class="rpt-sub">{{ todayText() }} · 任务 {{ taskDone }}/{{ taskTotal }} 件 · 答过 {{ rows.length }} 道题 ·
          来自真实作答记录</p>
        <div class="rpt-stats">
          <div class="rpt-stat"><b>{{ taskDone }}<small>/{{ taskTotal }}</small></b><span>完成任务</span></div>
          <div class="rpt-stat"><b>{{ rightN }}<small>/{{ rows.length }}</small></b><span>答对题数</span></div>
          <div class="rpt-stat"><b>{{ ratePct }}<small>%</small></b><span>正确率</span></div>
          <div class="rpt-stat"><b>{{ gotScore }}<small>/{{ maxScore }}</small></b><span>获得分数</span></div>
        </div>
      </div>
    </section>

    <!-- 科目分布 -->
    <section v-if="subjects.length" class="rpt-panel reveal">
      <h3 class="rpt-h3">科目分布 <small>按今日作答题目数</small></h3>
      <div v-for="s in subjects" :key="s.name" class="rpt-bar-row">
        <span class="rpt-bar-name">{{ s.name }}</span>
        <span class="rpt-bar-track"><i :style="{ width: s.pct + '%' }"></i></span>
        <span class="rpt-bar-n">{{ s.n }} 题</span>
      </div>
    </section>

    <!-- 题目与作答 -->
    <section class="rpt-panel reveal">
      <h3 class="rpt-h3">
        题目与作答 <small>题干 · 我的作答 · 参考答案 · 解析</small>
      </h3>
      <div class="rpt-filters">
        <button type="button" :class="{ on: filter === 'all' }" @click="filter = 'all'">全部 {{ rows.length }}</button>
        <button type="button" :class="{ on: filter === 'right' }" @click="filter = 'right'">答对 {{ rightN }}</button>
        <button type="button" :class="{ on: filter === 'wrong' }" @click="filter = 'wrong'">答错 {{ rows.length - rightN }}</button>
      </div>

      <div v-if="!shown.length" class="rpt-empty">这个筛选下暂时没有题目。</div>

      <div v-for="g in groups" :key="g.key" class="rpt-group">
        <div class="rpt-group-h">
          <span class="rpt-subj">{{ g.subject || '综合' }}</span>
          <b>{{ g.title }}</b>
          <span class="rpt-kp">{{ g.kp }}</span>
          <span class="rpt-group-n">{{ g.rows.length }} 题</span>
        </div>

        <article v-for="r in g.rows" :key="r.key" class="rpt-q">
          <div class="rpt-q-head">
            <span class="rpt-no">{{ r.item.ord || '·' }}</span>
            <span class="rpt-type">{{ QB.typeShort(r.item.type) }}</span>
            <span class="rpt-verdict" :class="verdict(r).cls">{{ verdict(r).txt }}</span>
            <span class="rpt-score">{{ r.res.score }}/{{ r.res.max }} 分</span>
            <span v-if="r.time" class="rpt-time">{{ r.time }}</span>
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

    <!-- 没有今日作答：空状态，绝不显示演示假数据 -->
    <section v-if="loaded && !rows.length" class="rpt-panel reveal">
      <div class="task-empty">
        <div class="task-empty-ico">📭</div>
        <p class="task-empty-t">今天还没有作答记录</p>
        <p class="task-empty-s">完成任务并提交作答后，这里会显示今天的完成情况与逐题解析。</p>
        <p style="margin-top:14px"><RouterLink class="rpt-link" :to="{ name: 'daily' }">去做今日任务 →</RouterLink></p>
      </div>
    </section>

    <div class="rpt-foot">
      <RouterLink class="rpt-back" :to="{ name: 'daily' }">← 回到今日任务</RouterLink>
      <RouterLink class="rpt-back" :to="{ name: 'mistakes' }">去看错题本 →</RouterLink>
    </div>
  </div>
</template>
