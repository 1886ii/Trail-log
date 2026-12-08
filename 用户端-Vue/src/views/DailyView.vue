<script setup>
/* ============================================================
   每日任务
   ------------------------------------------------------------
   数据源：GET /user/task/today（管理端发布，一人一天一行）。
   只渲染后端真实发布的任务；今天没发布 / 接口没连通 → 显示空状态，
   绝不加载假数据（原型的六件演示任务已移除）。
   API 层在 lib/taskApi.js；完成态随 POST /user/task/finish 回写
   task_finished。
   ============================================================ */
import { ref, computed, watch, onMounted, nextTick } from 'vue';
import { RouterLink } from 'vue-router';
import VIcon from '../components/VIcon.vue';
import { FX } from '../lib/fx.js';
import { mathPlain } from '../lib/fmt.js';
import { todayText, setPageSub } from '../lib/nav.js';
import { fetchTodayTask, finishTask, doneTidsPush, doneTidsRead } from '../lib/taskApi.js';

/* ---------- 任务列表：只渲染后端真实发布，绝不加载假数据 ---------- */
const srvTask = ref(null);              /* fetchTodayTask 结果（null = 未连通/未发布） */
const tasks = ref([]);                  /* 渲染用任务行：仅后端 items */
const loaded = ref(false);              /* 是否已请求完成（用于区分「加载中」与「确实没任务」） */
const fromSrv = computed(() => !!srvTask.value);

/* 任务标题 → 跳转路由（单词/作文/阅读/计算/错题/题目） */
function routeOf(t) {
  const s = (t.title || '') + (t.kp || '');
  if (/单词/.test(s)) return 'words';
  if (/作文/.test(s)) return 'essay';
  if (/阅读/.test(s)) return 'reading';
  if (/计算/.test(s)) return 'calc';
  if (/错题/.test(s)) return 'mistake-review';
  if (/题目|练习|刷题/.test(s)) return 'practice';
  return '';
}

/* 后端 item → 页面任务行 */
function rowOf(it, i) {
  const to = routeOf(it);
  const bits = [];
  if (it.subject) bits.push(it.subject);
  if (it.kp) bits.push(it.kp);
  if (it.count) bits.push(it.count + (it.kind === 'words' ? ' 个词' : ' 题'));
  if (it.minutes) bits.push('约 ' + it.minutes + ' 分钟');
  return {
    id: 's' + i,
    tid: it.tid,
    kind: it.kind || '',
    title: it.title,
    meta: bits.join(' · ') || it.detail || '按管理端布置完成',
    to,
    act: to ? '去做' : '查看',
    ghost: it.done,
    done: it.done,
    tag: it.due || '',
    detail: it.detail,
    note: it.note,
    opt: it.opt || {},
    count: it.count,
    minutes: it.minutes,
    subject: it.subject
  };
}

async function loadTask() {
  const { ok, task } = await fetchTodayTask();
  if (ok && task && task.items.length) {
    srvTask.value = task;
    tasks.value = task.items.map(rowOf);
  } else {
    /* 没发布 / 没连通：一律空列表，不回落任何演示数据 */
    srvTask.value = null;
    tasks.value = [];
  }
  loaded.value = true;
}

/* ---------- 完成态 + 进度环 ----------
   doneMap 按 tid 记（后端任务）；完成集合存 xj-finish-<date>，
   与 WordsView 默写全对共享一套计数，绝对值上报 /user/task/finish */
const doneMap = ref({});

function syncDoneMap() {
  const m = {};
  const set = doneTidsRead(ymd());
  tasks.value.forEach((t) => {
    /* 后端任务：恢复当日已勾集合；演示任务：用任务自带 done */
    m[t.id] = t.tid != null ? set.includes(+t.tid) : !!t.done;
  });
  doneMap.value = m;
}

const total = computed(() => tasks.value.length);
const doneN = computed(() => tasks.value.filter((t) => doneMap.value[t.id]).length);
const pct = computed(() => Math.round((total.value ? doneN.value / total.value : 0) * 100));
const label = computed(() => {
  if (!loaded.value) return '正在获取今日任务…';
  if (!total.value) return '今天还没有发布任务';
  return doneN.value === total.value ? '今天全部完成，漂亮' : '今天 ' + total.value + ' 件事 · 已完成 ' + doneN.value + ' 件';
});

const ringEl = ref(null);

function ymd(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0');
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
}

function toggle(t, e) {
  const nowDone = !doneMap.value[t.id];
  doneMap.value[t.id] = nowDone;

  if (nowDone && FX && FX.burstFrom) FX.burstFrom(e.currentTarget, 11);
  if (FX && FX.ring) FX.ring(ringEl.value, pct.value);

  /* 回写 task_finished（绝对值幂等）：计数来自共享集合，与单词默写全对一致；
     断网静默，下次勾选自然重写 */
  if (srvTask.value && srvTask.value.id != null && t.tid != null) {
    const n = doneTidsPush(ymd(), t.tid, nowDone);
    finishTask(srvTask.value.id, n).catch(() => {});
  }
}

/* ---------- 任务细节（点行展开面板） ---------- */
const openIdx = ref(-1);

function toggleDetail(i) {
  openIdx.value = openIdx.value === i ? -1 : i;
}

/* 明细区：按里层 opt 拼出学生看得懂的几行字 */
function detailLines(t) {
  const o = t.opt || {};
  const lines = [];
  if (t.detail) lines.push(t.detail);
  if (o.pool && o.pool.length) {
    o.pool.slice(0, 5).forEach((q) => {
      lines.push('AI 新题 · ' + mathPlain(String(q.stem || '')).slice(0, 40));
    });
  }
  if (o.qids && o.qids.length) lines.push('题库题 ' + o.qids.length + ' 道，进入对应模块逐题作答');
  if (o.topic) lines.push('作文题：' + String(o.topic).replace(/<[^>]+>/g, '').slice(0, 60));
  if (o.dueAt) lines.push('截止时间：' + String(o.dueAt).replace('T', ' '));
  /* 词书由管理端决定，学生端对词书无感知：只说今天要背多少，不显示词书名 */
  if (o.wbName || o.perDay) lines.push('今日新词 ' + (o.perDay || '-') + ' 个 · 到期复习按遗忘曲线自动排');
  if (o.plan) lines.push('词单：新学 ' + (o.plan.fresh || []).length + ' + 复习 ' + (o.plan.due || []).length + ' 个');
  if (o.scope2) lines.push('范围：' + o.scope2);
  if (o.bookTitle) lines.push('书目：' + o.bookTitle + (o.chapter ? ' · ' + o.chapter : ' · 接着上次读'));
  if (t.note) lines.push('老师的话：' + t.note);
  if (!lines.length) lines.push('打开对应模块开始做即可，进度会自动记录。');
  return lines;
}

/* 页头副标题跟着进度走（旧原型 refreshProgress 里的 .js-sub） */
function syncSub() {
  if (!loaded.value) { setPageSub('daily', todayText() + ' · 正在获取任务'); return; }
  if (!total.value) { setPageSub('daily', todayText() + ' · 今天还没有发布任务'); return; }
  const left = total.value - doneN.value;
  setPageSub('daily', todayText() + (left === 0 ? ' · 今日任务已清空' : ' · 今天还有 ' + left + ' 件事'));
}

onMounted(() => { syncDoneMap(); syncSub(); loadTask().then(() => { syncDoneMap(); syncSub(); }); });
watch(doneN, () => nextTick(syncSub));
</script>

<template>
  <div>
    <!-- 今日进度 -->
    <section class="hero reveal">
      <div class="hero-ring" ref="ringEl" :data-ring="pct" role="img" :aria-label="'今日完成度 ' + pct + '%'">
        <svg viewBox="0 0 120 120" aria-hidden="true">
          <circle class="track" cx="60" cy="60" r="50"></circle>
          <circle class="val" cx="60" cy="60" r="50"></circle>
        </svg>
        <div class="hero-ring-txt">
          <b>{{ doneN }}</b>
          <span>/ {{ total }} 件</span>
        </div>
      </div>

      <div class="hero-body">
        <p class="hero-title">{{ label }}</p>
        <p class="hero-meta">
          <template v-if="fromSrv">管理端 {{ srvTask.date }} 发布 · 今日已完成 {{ srvTask.finishedCount }} 件</template>
          <template v-else-if="loaded">任务由管理端发布，今天还没有发布任务</template>
          <template v-else>正在获取今日任务…</template>
        </p>
        <div class="chips">
          <span v-for="t in tasks" :key="t.id" class="chip" :class="{ brand: t.subject === '数学' }">
            {{ t.subject || t.title.slice(0, 2) }}</span>
        </div>
        <RouterLink class="rpt-link" :to="{ name: 'taskReport' }">查看今日完成报告 →</RouterLink>
        <RouterLink class="rpt-link" style="margin-left:18px" :to="{ name: 'answerHistory' }">全部作答记录 →</RouterLink>
      </div>
    </section>

    <!-- todolist：管理端发布的任务 + 点开看细节 -->
    <section class="section reveal">
      <h2 class="section-title">今日任务 <span class="count">· {{ fromSrv ? '管理端发布 · 点行可看任务细节' : '今天还没有发布任务' }}</span></h2>

      <div v-if="loaded && !tasks.length" class="task-empty">
        <div class="task-empty-ico">📭</div>
        <p class="task-empty-t">今天还没有发布任务</p>
        <p class="task-empty-s">任务由管理端每天下发，发布后这里会自动显示。可以先看看别的模块。</p>
      </div>

      <ul v-else class="todo-list">
        <li v-for="(t, i) in tasks" :key="t.id" class="todo" :class="{ done: doneMap[t.id] }">
          <button class="todo-check" type="button"
                  :aria-pressed="doneMap[t.id] ? 'true' : 'false'"
                  :aria-label="'标记' + t.title + (doneMap[t.id] ? '为未完成' : '为完成')"
                  @click="toggle(t, $event)"></button>

          <div class="todo-main" role="button" tabindex="0"
               :aria-expanded="openIdx === i ? 'true' : 'false'"
               @click="toggleDetail(i)" @keydown.enter.prevent="toggleDetail(i)">
            <p class="todo-title">{{ t.title }}<template v-if="doneMap[t.id]"><span class="todo-tag tag-done">已完成</span></template><template v-else-if="t.tag"><span class="todo-tag tag-week">{{ t.tag }}</span></template>
              <span class="todo-more">{{ openIdx === i ? '收起 ▴' : '细节 ▾' }}</span></p>
            <p class="todo-meta">{{ t.meta }}</p>
          </div>

          <RouterLink v-if="t.to" class="todo-action" :class="{ ghost: t.ghost }" :to="{ name: t.to }">{{ t.act }}</RouterLink>
          <button v-else class="todo-action" type="button" @click="toggleDetail(i)">查看</button>

          <!-- 细节展开面板（内嵌，不用 fixed 浮层） -->
          <div v-if="openIdx === i" class="todo-detail">
            <p class="td-h">任务细节</p>
            <p v-for="(ln, j) in detailLines(t)" :key="j" class="td-line">{{ ln }}</p>
          </div>
        </li>
      </ul>
    </section>

    <!-- 顺带看看 -->
    <section class="section reveal">
      <h2 class="section-title">顺带看看</h2>
      <div class="quick-grid">
        <RouterLink class="quick" :to="{ name: 'all' }">
          <div class="quick-ico"><VIcon name="grid" /></div>
          <div class="quick-txt">
            <p>全科掌握度</p>
            <p>三主科已开放 · 六门规划中</p>
          </div>
          <span class="quick-badge">看看</span>
        </RouterLink>

        <RouterLink class="quick" :to="{ name: 'me', hash: '#growth' }">
          <div class="quick-ico"><VIcon name="trend" /></div>
          <div class="quick-txt">
            <p>本周报告</p>
            <p>数学正确率 +6%</p>
          </div>
          <span class="quick-badge">已生成</span>
        </RouterLink>
      </div>
    </section>
  </div>
</template>
