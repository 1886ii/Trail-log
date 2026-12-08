<script setup>
/* ============================================================
   每日单词（背诵卡）
   ------------------------------------------------------------
   词书由管理端任务下发（学生端无选书/换书/录入入口，对词书无感知）：
   只读今日任务里单词任务的 opt.words 快照生成今日词单 →
   翻卡记忆 + 标「认识 / 再看看」→ 默写检测。
   学生端只背发布词；管理端今天没发布单词任务 / 接口没连通 →
   显示空状态，绝不加载本地假词单。
   ============================================================ */
import { ref, computed, onMounted, onBeforeUnmount } from 'vue';
import WordQuiz from '../components/WordQuiz.vue';
import { fetchTodayTask, finishTask, doneTidsPush, doneTidsRead } from '../lib/taskApi.js';
import { checkWord } from '../lib/wordApi.js';

/* ---------- 词书与今日词单 ----------
   词源只有一种：管理端发布任务时快照在 opt.words 里的词（{w, mean, phon}）。
   学生端不显示词书名、不提供选/换/录入入口；没有发布快照就不显示词单。 */
const loaded = ref(false);              /* 是否已请求完成 */
const plan = ref(null);                 /* 今日词单概览（仅快照路径生成） */
const cards = ref([]);                  /* 今日卡片列表 */
const graded = ref({});                 /* word → true（已打分） */
const srvWordTask = ref(null);          /* { taskId, tid }：后端单词任务（全对时记完成用） */

/* 按后端任务对齐：只读 opt.words 快照；没发布 / 没快照就保持空，不造假词单 */
async function loadAssignedBook() {
  const { ok, task } = await fetchTodayTask();
  loaded.value = true;
  if (!ok || !task || !task.items || !task.items.length) return;   // 没发布/没连通 → 空状态
  const hit = task.items.find((t) => /单词|词汇|word/i.test((t.title || '') + (t.kp || '')));
  if (!hit) return;                                                  // 今天没布置单词任务
  const opt = hit.opt || {};
  const snap = Array.isArray(opt.words) ? opt.words.filter((x) => x && x.w) : [];
  if (!snap.length) return;                                          // 没快照 → 空状态，不回落本地词书

  srvWordTask.value = { taskId: task.id, tid: hit.tid };
  cards.value = snap.map((x) => ({
    word: String(x.w), phon: String(x.phon || ''), mean: String(x.mean || ''),
    eg: '', egCn: '', tag: 'new', wrong: 0
  }));
  plan.value = { total: snap.length, doneN: 0, blocked: false, due: [], fresh: snap.length };
  graded.value = {};
}

/* 打分：快照词单只记 graded（排程在服务端做，前端不滚动本地曲线） */
function mark(w, ok) {
  if (graded.value[w.word]) return;
  graded.value = { ...graded.value, [w.word]: true };
}

const todayList = computed(() => cards.value);
const gradedN = computed(() => cards.value.filter((w) => graded.value[w.word]).length);
const allGraded = computed(() => cards.value.length > 0 && gradedN.value === cards.value.length);
const freshN = computed(() => cards.value.filter((w) => w.tag === 'new').length);
const revN = computed(() => cards.value.filter((w) => w.tag === 'rev').length);

/* ---------- 翻卡与朗读（沿用原交互） ---------- */
const flipped = ref({});
const playing = ref({});
const timers = [];

function toggle(i) {
  flipped.value[i] = !flipped.value[i];
}

function speak(word, i) {
  playing.value[i] = true;
  timers.push(setTimeout(() => { playing.value[i] = false; }, 1000));

  try {
    if (!window.speechSynthesis) return;
    speechSynthesis.cancel();                 /* 打断上一段，连点不叠音 */
    const u = new SpeechSynthesisUtterance(word);
    u.lang = 'en-US';
    u.rate = 0.9;                             /* 稍慢，适合学生听清音节 */
    speechSynthesis.speak(u);
  } catch (e) { /* 无声环境不影响翻卡 */ }
}

function onSpeakKey(e, w, i) {
  if (e.key !== 'Enter' && e.key !== ' ') return;
  e.preventDefault();
  e.stopPropagation();
  speak(w.word, i);
}

/* ---------- 默写检测（记忆完成后的验收） ---------- */
const quizOn = ref(false);
const todayDone = ref(null);

function ymd(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0');
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
}

function readToday() {
  try {
    const all = JSON.parse(localStorage.getItem('xj-word-quiz') || '[]');
    todayDone.value = (Array.isArray(all) ? all : []).find((r) => r && r.date === ymd()) || null;
  } catch (e) { todayDone.value = null; }
}

function onQuizDone(rec) {
  todayDone.value = rec;
  /* 默写全对 = 单词任务掌握 → 写进当日完成集合并回写 task_finished
     （计数与 DailyView 勾选同一套集合，绝对值幂等） */
  if (!rec || !rec.total || rec.right !== rec.total) return;
  const t = srvWordTask.value;
  if (!t || t.taskId == null || t.tid == null) return;
  const n = doneTidsPush(ymd(), t.tid, true);
  finishTask(t.taskId, n).catch(() => {});
}

/* 服务端默写检测：POST /user/word/check（词不在任务里/断网 → 组件回落本地比对） */
function svcCheck(word, input) {
  const t = srvWordTask.value;
  return checkWord(word, input, t && t.taskId);
}

/* 翻过面的卡片数：只用来引导，不强制全部翻完才能默写 */
const seenN = computed(() => Object.keys(flipped.value).filter((k) => flipped.value[k]).length);

onMounted(() => { readToday(); loadAssignedBook(); });

onBeforeUnmount(() => timers.forEach(clearTimeout));
</script>

<template>
  <section class="section reveal">
    <!-- 词书由管理端布置，学生端不感知选书：只有发布快照才进入今日词单 -->
    <template v-if="cards.length && plan">
      <h2 class="section-title">今日单词
        <span class="count">· 已过 {{ gradedN }}/{{ cards.length }}</span>
      </h2>

      <div v-if="plan.blocked" class="wb-gate">
        今天到期复习有 <b>{{ plan.due.length }}</b> 个，先把它们消化完，新词明天再上新。
      </div>

      <p class="wb-stat" v-if="cards.length">
        复习 <b>{{ revN }}</b> · 新词 <b>{{ freshN }}</b> · 已过 <b>{{ gradedN }}/{{ cards.length }}</b>
        <template v-if="allGraded"> · 今日词单完成，可开始默写</template>
      </p>
      <p class="wb-stat" v-else>
        今天暂无到期复习，也没有可学的新词 —— 本书进度很好，去默写区巩固一下吧。
      </p>

      <div class="word-grid">
        <button v-for="(w, i) in cards" :key="w.word" class="word-face" type="button"
                :class="{ flipped: flipped[i], done: graded[w.word] }"
                :aria-label="'单词卡 ' + w.word + '，点击翻面查看释义'"
                @click="toggle(i)">
          <span class="wf-inner">
            <span class="wf-front">
              <span v-if="w.tag === 'new'" class="wf-tag new">新词</span>
              <span v-else class="wf-tag rev">复习<span v-if="w.wrong" class="wf-wrong">· 错过 {{ w.wrong }} 次</span></span>

              <span class="wf-speak" :class="{ playing: playing[i] }" role="button" tabindex="0"
                    :aria-label="'朗读 ' + w.word" title="朗读"
                    @click.stop="speak(w.word, i)"
                    @keydown="onSpeakKey($event, w, i)">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"
                     stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                  <path d="M4.2 9.3v5.4h3.3L12.8 19V5L7.5 9.3H4.2z" />
                  <path d="M16.1 9a4.4 4.4 0 0 1 0 6" />
                  <path d="M18.5 6.7a7.8 7.8 0 0 1 0 10.6" />
                </svg>
              </span>

              <span class="wf-word">{{ w.word }}</span>
              <span class="wf-phon">{{ w.phon }}</span>
            </span>

            <span class="wf-back">
              <span class="wf-mean">{{ w.mean }}</span>
              <span class="wf-eg">{{ w.eg }}<br>{{ w.egCn }}</span>
            </span>
          </span>

          <!-- 打分：翻面后显示；打过分的卡收起按钮 -->
          <span v-if="flipped[i] && !graded[w.word]" class="wf-mark" @click.stop>
            <button class="wf-btn ok" type="button" @click.stop="mark(w, true)">认识 ✓</button>
            <button class="wf-btn no" type="button" @click.stop="mark(w, false)">再看看 ✗</button>
          </span>
          <span v-else-if="graded[w.word]" class="wf-marked">已过 ✓</span>
        </button>
      </div>

      <div class="word-quiz-bar">
        <button class="btn-primary" type="button" :disabled="!cards.length" @click="quizOn = true">
          <span class="btn-label">{{ todayDone ? '再默写一轮' : '开始默写检测' }}</span>
        </button>
        <p class="word-quiz-hint">
          <template v-if="todayDone">
            今天已默写 {{ todayDone.right }} / {{ todayDone.total }} 正确，错了会列出来重练
          </template>
          <template v-else-if="seenN < cards.length">
            先翻卡记一遍，再合上释义默写；还有 {{ cards.length - seenN }} 张没翻过
          </template>
          <template v-else>
            随机考「看中文写英文」「听读音写英文」「例句填空」三种题型，每题两次机会
          </template>
        </p>
      </div>

      <WordQuiz v-if="quizOn" :list="todayList" :check="svcCheck" @close="quizOn = false" @done="onQuizDone" />
    </template>
    <template v-else>
      <h2 class="section-title">今日单词</h2>
      <div class="task-empty">
        <div class="task-empty-ico">📭</div>
        <p class="task-empty-t">{{ loaded ? '今天还没有布置单词任务' : '正在获取今日单词…' }}</p>
        <p class="task-empty-s">单词由管理端在任务里勾选发布，发布后这里会自动生成今日词单。</p>
      </div>
    </template>
  </section>
</template>
