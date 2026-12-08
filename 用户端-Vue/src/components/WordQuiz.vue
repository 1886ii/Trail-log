<script setup>
/* ============================================================
   单词默写检测（记忆完成后的验收）
   ------------------------------------------------------------
   全屏沉浸式：背景用不透明底色铺满，单词卡一律看不到
   （旧版是半透明遮罩，卡片正面就写着答案，等于开卷）

   三种题型，洗牌后随机分配（保底每种都出现）：
     cn    看中文释义 → 拼英文
     ph    听读音（音标兜底）→ 拼英文
     cloze 例句挖空 → 填单词（该词真出现在例句里才启用）

   作答规则：每题两次机会
     第 1 次错 → 只提示「再想想」，不揭晓
     第 2 次错 → 揭晓答案，可照着抄一遍（抄写不计分）
     首答才对才计为正确，「第二次才对」进待加强名单

   收尾：无论对错，判定完一律停在「词条卡」上 ——
     单词 / 音标 / 读音（自动播一遍，可重播）/ 释义 / 例句 + 例句翻译
     必须点「下一个」（或回车）才进入下一题，不再自动过题
     （自测的最后一秒往往就是记忆发生的时刻，自动跳走等于浪费）

   原型期结果落 localStorage（xj-word-quiz，按日期合并，留 30 天），
   形状对齐将来的 POST /user/word/quiz：{ date, total, right, items[] }
   ============================================================ */
import { ref, computed, watch, nextTick, onMounted, onBeforeUnmount } from 'vue';

const props = defineProps({
  list: { type: Array, default: () => [] },   /* [{ word, phon, mean, eg, egCn }] */
  /* 服务端默写检测：async (word, input) → {correct, answer} | null（断网/未传=本地比对兜底） */
  check: { type: Function, default: null }
});
const emit = defineEmits(['close', 'done']);

const KEY = 'xj-word-quiz';
const KIND = { cn: '看中文 · 写英文', ph: '听读音 · 写英文', cloze: '看例句 · 填单词' };

const queue = ref([]);        /* [{ w, mode }] */
const idx = ref(0);
const typed = ref('');
const state = ref('ask');     /* ask | retry | reveal | right | fixed */
const phase = ref('quiz');    /* quiz | result */
const marks = ref([]);        /* [{ w, mode, ok, typed, typed2 }] */
const showPhon = ref(false);
const shakeOn = ref(false);
const busy = ref(false);          /* 服务端检测中，防回车重入 */
const inputEl = ref(null);
const wordEl = ref(null);
const timers = [];

const ttsOK = typeof window !== 'undefined' && !!window.speechSynthesis;

const cur = computed(() => queue.value[idx.value] || null);
const total = computed(() => queue.value.length);
const rightN = computed(() => marks.value.filter((m) => m.ok).length);
const pct = computed(() => (total.value ? Math.round((rightN.value / total.value) * 100) : 0));
const wrongs = computed(() => marks.value.filter((m) => !m.ok));
const barW = computed(() => (total.value ? (marks.value.length / total.value) * 100 : 0));

const kindLabel = computed(() => (cur.value ? KIND[cur.value.mode] : ''));

/* 锁输入：只剩「再试试」（retry）和「照着抄」（reveal）两种状态可打字 */
const canType = computed(() => state.value === 'ask' || state.value === 'retry' || state.value === 'reveal');

/* 判定完成：题面让位给词条卡（right/fixed/reveal 都算），必须点「下一个」才走 */
const done = computed(() => state.value === 'right' || state.value === 'fixed' || state.value === 'reveal');

/* 展示态不再显示输入框（reveal 留着抄写） */
const showInput = computed(() => state.value === 'ask' || state.value === 'retry' || state.value === 'reveal');

const wordTag = computed(() => {
  if (state.value === 'right' || state.value === 'fixed') {
    const m = marks.value[marks.value.length - 1];
    return m && m.ok ? '拼写正确' : '记住了';
  }
  if (state.value === 'reveal') return '答案揭晓';
  return '';
});

const mainLabel = computed(() => {
  if (state.value === 'ask') return '确认';
  if (state.value === 'retry') return '再试一次';
  return idx.value >= total.value - 1 ? '看结果' : '下一个';
});

const inputCls = computed(() => {
  if (state.value === 'right' || state.value === 'fixed') return 'ok';
  if (state.value === 'reveal') return 'bad';
  return '';
});

const placeholder = computed(() => {
  if (state.value === 'reveal') return '照着拼一遍，记住它';
  return '在这里写下英文单词';
});

/* 例句挖空：取该词在例句里第一次出现的位置切开 */
const cloze = computed(() => {
  const w = cur.value && cur.value.w;
  if (!w || !w.eg) return null;
  const word = String(w.word || '');
  const i = String(w.eg).toLowerCase().indexOf(word.toLowerCase());
  if (!word || i < 0) return null;
  return {
    before: w.eg.slice(0, i),
    after: w.eg.slice(i + word.length),
    ans: w.eg.slice(i, i + word.length)
  };
});

function randIdx(n) { return Math.floor(Math.random() * n); }

function shuffle(a) {
  const arr = a.slice();
  for (let i = arr.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [arr[i], arr[j]] = [arr[j], arr[i]];
  }
  return arr;
}

/* 题型分配：先随机给每词一个 cn/ph（保证两种都出现），再把有例句的词抽 ~1/3 换成 cloze */
function assignModes(arr) {
  const n = arr.length;
  const modes = arr.map(() => (Math.random() < 0.5 ? 'cn' : 'ph'));
  if (n >= 2) {
    if (!modes.includes('cn')) modes[randIdx(n)] = 'cn';
    if (!modes.includes('ph')) {
      let i = 0;
      do { i = randIdx(n); } while (modes[i] === 'cn');
      modes[i] = 'ph';
    }
  }
  const elig = [];
  arr.forEach((w, i) => {
    if (w && w.eg && w.word && String(w.eg).toLowerCase().includes(String(w.word).toLowerCase())) elig.push(i);
  });
  if (elig.length && n >= 3) {
    const pickN = Math.max(1, Math.round(n / 3));
    shuffle(elig).slice(0, pickN).forEach((i) => {
      const left = modes.filter((m, k) => k !== i);
      if (!left.includes(modes[i])) return;   /* 别把 cn / ph 换到灭绝 */
      modes[i] = 'cloze';
    });
  }
  return modes;
}

function start(words) {
  timers.forEach(clearTimeout);
  timers.length = 0;
  const arr = shuffle(words || []);
  const modes = assignModes(arr);
  queue.value = arr.map((w, i) => ({ w, mode: modes[i] }));
  idx.value = 0;
  typed.value = '';
  state.value = 'ask';
  marks.value = [];
  phase.value = 'quiz';
  showPhon.value = !ttsOK;
  focusInput();
  autoPlay();
}

function focusInput() {
  nextTick(() => { if (inputEl.value && canType.value) inputEl.value.focus(); });
}

function norm(s) {
  return String(s || '')
    .trim()
    .toLowerCase()
    .replace(/[\u2018\u2019`]/g, "'")
    .replace(/\s+/g, ' ');
}

function kick() {
  shakeOn.value = false;
  nextTick(() => { shakeOn.value = true; });
  timers.push(setTimeout(() => { shakeOn.value = false; }, 460));
}

function mark(ok) {
  marks.value.push({
    w: cur.value.w, mode: cur.value.mode, ok,
    typed: typed.value.trim(), typed2: ''
  });
  return marks.value[marks.value.length - 1];
}

async function submit() {
  if (phase.value !== 'quiz' || !cur.value) return;
  const s = state.value;

  /* 已判定完（right/fixed），回车等于「下一个」 */
  if (s === 'right' || s === 'fixed') { next(); return; }
  if (busy.value) return;

  const real = norm(cur.value.w.word);
  const mine = norm(typed.value);

  /* reveal 下没打字直接回车 = 下一个；打了字才当抄写判 */
  if (!mine) {
    if (s === 'reveal') { next(); return; }
    kick();
    return;
  }

  /* 抄写模式：只影响提示，不影响成绩 */
  if (s === 'reveal') {
    if (mine === real) {
      state.value = 'fixed';
    } else kick();
    return;
  }

  /* 首答/重试的判定：服务端检测优先（POST /user/word/check，
     任务里没有这个词或断网时回落本地比对） */
  let correct;
  if (props.check) {
    busy.value = true;
    let r = null;
    try { r = await props.check(cur.value.w.word, typed.value); } catch (e) { r = null; }
    busy.value = false;
    correct = (r && typeof r.correct === 'boolean') ? r.correct : (mine === real);
  } else {
    correct = mine === real;
  }

  if (correct) {
    if (s === 'ask') {
      mark(true);
      state.value = 'right';
    } else {
      /* retry 才对：首答已错，成绩仍记错 */
      state.value = 'fixed';
    }
    revealWord();
    return;
  }

  if (s === 'ask') {
    mark(false);
    state.value = 'retry';
    typed.value = '';
    kick();
    focusInput();
  } else {
    const m = marks.value[marks.value.length - 1];
    if (m) m.typed2 = typed.value.trim();
    state.value = 'reveal';
    typed.value = '';
    revealWord();
  }
}

/* 主按钮：展示态一律直接往前走；答题态交给 submit 判分 */
function onMain() {
  if (done.value) { next(); return; }
  submit();
}

/* 判定完的统一收尾：亮出完整词条 + 自动读一遍 */
function revealWord() {
  showPhon.value = true;
  speak();
  nextTick(() => {
    const el = wordEl.value;
    if (el && typeof el.scrollIntoView === 'function') {
      try { el.scrollIntoView({ block: 'nearest' }); } catch (e) { /* 老浏览器忽略参数 */ }
    }
  });
}

function giveUp() {
  if (state.value !== 'ask' && state.value !== 'retry') return;
  if (state.value === 'ask') mark(false);
  state.value = 'reveal';
  typed.value = '';
  revealWord();
}

function next() {
  if (idx.value >= total.value - 1) { finish(); return; }
  idx.value += 1;
  typed.value = '';
  state.value = 'ask';
  showPhon.value = !ttsOK;
  focusInput();
  autoPlay();
}

function finish() {
  phase.value = 'result';
  const rec = {
    date: ymd(),
    total: total.value,
    right: rightN.value,
    items: marks.value.map((m) => ({
      word: m.w.word, mode: m.mode, ok: m.ok, typed: m.typed, typed2: m.typed2 || ''
    }))
  };
  emit('done', saveRec(rec));
}

function retryWrong() {
  const ws = wrongs.value.map((m) => m.w);
  if (!ws.length) return;
  start(ws);
}

function speak() {
  const w = cur.value && cur.value.w;
  if (!w || !ttsOK) return;
  try {
    window.speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(w.word);
    u.lang = 'en-US';
    u.rate = 0.86;
    window.speechSynthesis.speak(u);
  } catch (e) { /* 无声环境不影响作答 */ }
}

function autoPlay() {
  if (!cur.value || cur.value.mode !== 'ph') return;
  const at = idx.value;
  timers.push(setTimeout(() => {
    if (idx.value === at && cur.value && cur.value.mode === 'ph') speak();
  }, 360));
}

/* 揭晓后照抄：打满整词立刻给反馈（不必按按钮），但仍停在词条卡 */
watch(typed, (v) => {
  if (state.value !== 'reveal' || !cur.value) return;
  if (norm(v) && norm(v) === norm(cur.value.w.word)) state.value = 'fixed';
});

function ymd(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0');
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
}

/* 一天一条，但同一天可能跑多轮（错词重练）：按单词合并，后一轮覆盖前一轮
   这样「今日已默写 x / y」是全天累计，而不是被最后一轮的小样本冲掉 */
function saveRec(rec) {
  let out = rec;
  try {
    const all = JSON.parse(localStorage.getItem(KEY) || '[]');
    const list = Array.isArray(all) ? all : [];
    const i = list.findIndex((r) => r && r.date === rec.date);

    if (i >= 0 && Array.isArray(list[i].items) && list[i].items.length) {
      const map = new Map();
      list[i].items.forEach((it) => { if (it && it.word) map.set(it.word, it); });
      rec.items.forEach((it) => map.set(it.word, it));
      const items = [...map.values()];
      out = { date: rec.date, total: items.length, right: items.filter((x) => x.ok).length, items };
      list[i] = out;
    } else if (i >= 0) {
      list[i] = rec;
    } else {
      list.push(rec);
    }
    localStorage.setItem(KEY, JSON.stringify(list.slice(-30)));
  } catch (e) { /* 隐私模式 / 配额满：不阻塞答题 */ }
  return out;
}

function onKey(e) {
  if (e.key === 'Enter') {
    e.preventDefault();
    submit();
  } else if (e.key === 'Escape') {
    emit('close');
  }
}

onMounted(() => {
  start(props.list);
  document.addEventListener('keydown', onKey);
  document.body.style.overflow = 'hidden';
});

onBeforeUnmount(() => {
  timers.forEach(clearTimeout);
  document.removeEventListener('keydown', onKey);
  document.body.style.overflow = '';
  try { if (ttsOK) window.speechSynthesis.cancel(); } catch (e) { /* noop */ }
});
</script>

<template>
  <Teleport to="body">
    <div class="wq" role="dialog" aria-modal="true" aria-label="单词默写检测">
      <template v-if="phase === 'quiz'">
        <div class="wq-top">
          <div class="wq-prog"><i :style="{ width: barW + '%' }"></i></div>
          <span class="wq-step">{{ Math.min(idx + 1, total) }}<em>/</em>{{ total }}</span>
          <button class="wq-x" type="button" aria-label="退出默写" @click="emit('close')">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"
                 stroke-linecap="round" aria-hidden="true">
              <path d="M6.5 6.5l11 11M17.5 6.5l-11 11" />
            </svg>
          </button>
        </div>

        <div v-if="cur" class="wq-main">
          <span class="wq-kind" :class="{ ok: state === 'right' || state === 'fixed' }">{{ done ? wordTag : kindLabel }}</span>

          <!-- 答题态：题面 -->
          <div v-if="!done" class="wq-ask">
            <!-- 看中文 -->
            <p v-if="cur.mode === 'cn'" class="wq-cn">{{ cur.w.mean }}</p>

            <!-- 听读音 -->
            <template v-else-if="cur.mode === 'ph'">
              <button class="wq-snd" :class="{ dim: !ttsOK }" type="button"
                      aria-label="播放读音" @click="speak">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"
                     stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                  <path d="M4.2 9.3v5.4h3.3L12.8 19V5L7.5 9.3H4.2z" />
                  <path d="M16.1 9a4.4 4.4 0 0 1 0 6" />
                  <path d="M18.5 6.7a7.8 7.8 0 0 1 0 10.6" />
                </svg>
              </button>
              <button v-if="!showPhon" class="wq-link" type="button" @click="showPhon = true">
                听不出来？看音标
              </button>
              <p v-else class="wq-phon">{{ cur.w.phon || '（无音标）' }}</p>
            </template>

            <!-- 例句挖空 -->
            <template v-else>
              <p class="wq-eg">
                <template v-if="cloze">
                  {{ cloze.before }}<b class="wq-blank"></b>{{ cloze.after }}
                </template>
                <template v-else>{{ cur.w.mean }}</template>
              </p>
              <p v-if="cloze && cur.w.egCn" class="wq-egc">{{ cur.w.egCn }}</p>
              <p class="wq-hint">{{ cur.w.mean }}</p>
            </template>
          </div>

          <!-- 判定后：完整词条（音标 / 读音 / 释义 / 例句），读完再走 -->
          <div v-else ref="wordEl" class="wq-word">
            <div class="wq-word-top">
              <b class="wq-en">{{ cur.w.word }}</b>
              <button class="wq-snd2" :class="{ dim: !ttsOK }" type="button"
                      aria-label="重播读音" @click="speak">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"
                     stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                  <path d="M4.2 9.3v5.4h3.3L12.8 19V5L7.5 9.3H4.2z" />
                  <path d="M16.1 9a4.4 4.4 0 0 1 0 6" />
                  <path d="M18.5 6.7a7.8 7.8 0 0 1 0 10.6" />
                </svg>
              </button>
            </div>
            <p v-if="cur.w.phon" class="wq-phon2">{{ cur.w.phon }}</p>
            <p class="wq-mean2">{{ cur.w.mean }}</p>
            <div v-if="cur.w.eg" class="wq-eg2">
              <p>{{ cur.w.eg }}</p>
              <p v-if="cur.w.egCn" class="cn">{{ cur.w.egCn }}</p>
            </div>
          </div>

          <div v-if="showInput" class="wq-field" :class="{ shake: shakeOn }">
            <input ref="inputEl" v-model="typed" class="wq-input" :class="inputCls"
                   type="text" inputmode="latin" autocomplete="off" autocapitalize="off"
                   autocorrect="off" spellcheck="false" :disabled="!canType"
                   :placeholder="placeholder" aria-label="请输入英文单词" />
          </div>

          <div class="wq-tip" aria-live="polite">
            <span v-if="state === 'right'" class="ok">拼对了 · 读一遍再走</span>
            <span v-else-if="state === 'fixed'" class="ok">
              {{ marks.length && !marks[marks.length - 1].ok ? '记住了就往前走吧' : '拼对了 · 读一遍再走' }}
            </span>
            <span v-else-if="state === 'retry'" class="bad">还不对，再想想</span>
            <span v-else-if="state === 'reveal'" class="hint">没写出来，跟着读两遍</span>
            <span v-else class="hint">按回车确认</span>
          </div>

          <div class="wq-act">
            <button class="wq-btn" type="button"
                    :disabled="state === 'ask' && !typed.trim()"
                    @click="onMain">
              {{ mainLabel }}
            </button>
            <button v-if="state === 'ask' || state === 'retry'" class="wq-skip" type="button" @click="giveUp">
              想不出来，看答案
            </button>
          </div>
        </div>
      </template>

      <div v-else class="wq-main wq-main-result">
        <div class="wq-score">
          <div class="wq-pct">{{ pct }}<small>%</small></div>
          <p class="wq-sub">默写 <b>{{ rightN }}</b> / {{ total }} 正确</p>
        </div>

        <div v-if="wrongs.length" class="wq-card">
          <p class="wq-wt">这 {{ wrongs.length }} 个再记一遍</p>
          <ul class="wq-wrongs">
            <li v-for="(m, i) in wrongs" :key="i">
              <div class="wq-wl"><b>{{ m.w.word }}</b><span>{{ m.w.phon }}</span></div>
              <div class="wq-wm">{{ m.w.mean }}</div>
              <div v-if="m.typed" class="wq-wy">你写的是 {{ m.typed }}</div>
            </li>
          </ul>
        </div>
        <p v-else class="wq-allright">全部一次写对，这一组过关了</p>

        <div class="wq-act">
          <button v-if="wrongs.length" class="wq-btn" type="button" @click="retryWrong">
            重练这 {{ wrongs.length }} 个
          </button>
          <button class="wq-ghost" type="button" @click="emit('close')">回到单词本</button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
