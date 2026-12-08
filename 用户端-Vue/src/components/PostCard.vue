<script setup>
/* ============================================================
   一条记录（帖子）卡片
   ------------------------------------------------------------
   折叠规则（沿用旧原型，改动前先看注释）：
   · 文字超过约 6 行 → 裁高度 + 渐隐遮罩，按钮「展开全文」
   · 只有「正文里有图没放进卡片」时 → 不裁高度（短文字会被遮罩糊掉），
     只切换九宫格/正文图，按钮同样叫「展开全文」
   ============================================================ */
import { ref, computed, watch, onMounted, nextTick } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { auth, isRealUser, likePost, cancelPostLike, fetchComments, addComment } from '../lib/session.js';
import { bodyHtml, fmtTime } from '../lib/posts.js';

const props = defineProps({
  post: { type: Object, required: true },
  seed: { type: String, default: 'p' }
});
const emit = defineEmits(['open-emoji', 'persist-comment']);

const route = useRoute();
const router = useRouter();

/* 游客点互动按钮（点赞 / 发评论）→ 送去登录，登录后经 ?next 回到本页 */
function needLogin() {
  if (isRealUser()) return false;
  router.push({ name: 'login', query: { next: route.fullPath } });
  return true;
}

const HEART = '<path d="M12 20.2S4 15.1 4 9.6a4.3 4.3 0 0 1 8-2.2 4.3 4.3 0 0 1 8 2.2c0 5.5-8 10.6-8 10.6z"/>';
const CHAT = '<path d="M20 11.6a7.6 7.6 0 0 1-7.7 7.4 8 8 0 0 1-3.2-.6L4 19.6l1.3-3.6a7.2 7.2 0 0 1-1.3-4.4A7.6 7.6 0 0 1 12.3 4 7.6 7.6 0 0 1 20 11.6z"/>';

/* 头像：后端 avatar 有值就渲染真图，加载失败/为空回落首字母色块（三层缓存坑的同一原则） */
const avBroken = ref(false);
const brokenAv = ref({});            /* 评论头像按 id 记失败，避免一张坏图影响全部 */
const myAvBroken = ref(false);       /* 评论输入框 = 当前登录用户头像 */
const myAvatar = computed(() => (auth.user || {}).avatar || '');
const bodyEl = ref(null);
const inputEl = ref(null);
const emojiBtn = ref(null);

/* 正文两版（别合并）：
   · bodyFold —— 折叠版，剥掉 h1/h2（卡片里大字号标题和 .post-title-line 打架）
   · 原串 —— 展开版，作者写了什么就渲染什么，删任何一个块都是 bug
   量高时强制用折叠版：是否超过 6 行只该由「折叠态可见内容」决定 */
const measuring = ref(false);
const bodyFold = computed(() => bodyHtml(props.post.html));
const bodyView = computed(() => (measuring.value || folded.value ? bodyFold.value : (props.post.html || '')));

const folded = ref(true);      /* 先按折叠渲染，量完高再决定是否真的折叠 */
const measured = ref(false);
const textOver = ref(false);
const liked = ref(!!props.post.liked);          /* 服务端点赞态（PostGetVO.likeState） */
const likeCount = ref(props.post.likes || 0);
const commentsOpen = ref(false);
const reply = ref({ name: '', id: '', target: null });
const maxH = ref('');

/* 服务端帖：feed.js 归一化时带 server:true + 数字 id（演示/本地帖没有） */
const server = computed(() => props.post.server === true && typeof props.post.id === 'number');

/* ---------- 评论数据（规范化：补 id / 归位 replyToId / 清理脏引用） ---------- */
function normalizeCmts(list, seed) {
  const cmts = (list || []).map((c) => ({ ...c }));
  cmts.forEach((c, i) => { if (!c.id) c.id = seed + '-c' + (i + 1); });
  cmts.forEach((c) => {
    if (!c.replyToId && c.replyTo) {
      let target = null;
      cmts.forEach((t) => { if (t.id !== c.id && t.name === c.replyTo && !t.replyToId) target = t; });
      if (target) c.replyToId = target.id;
    }
  });
  const ids = {};
  cmts.forEach((c) => { ids[c.id] = 1; });
  cmts.forEach((c) => { if (c.replyToId && !ids[c.replyToId]) delete c.replyToId; });
  return cmts;
}

const cmts = ref(normalizeCmts(props.post.cmts, props.seed));

const roots = computed(() => cmts.value.filter((c) => !c.replyToId));
const subsOf = (id) => cmts.value.filter((c) => c.replyToId === id);

/* ---------- 评论 / 回复折叠 ----------
   · 根评论多于 CMT_SHOW 条 → 只显示前 CMT_SHOW 条，底部「展开全部 N 条评论」
   · 每条根评论的回复多于 SUB_SHOW 条 → 只显示前 SUB_SHOW 条，「展开 N 条回复」
   · 自己刚发的评论/回复如果落在折叠区，send() 里会自动展开对应层 */
const CMT_SHOW = 3;
const SUB_SHOW = 2;
const cmtsAllOpen = ref(false);
const subOpen = ref({});                       /* rootId -> true 该组回复已展开 */
const shownRoots = computed(() => (cmtsAllOpen.value ? roots.value : roots.value.slice(0, CMT_SHOW)));
const shownSubs = (id) => (subOpen.value[id] ? subsOf(id) : subsOf(id).slice(0, SUB_SHOW));
function toggleSubs(id) { subOpen.value[id] = !subOpen.value[id]; }

/* ---------- 正文 / 图片 ---------- */
const bodySrcs = computed(() => {
  const out = [];
  const re = /<img[^>]*\ssrc="([^"]+)"[^>]*>/g;
  let m;
  const html = props.post.html || '';
  while ((m = re.exec(html))) out.push(m[1]);
  return out;
});

const cardImgs = computed(() => props.post.imgs || []);

/* 图片区：用户发布的是字符串数组（真图），演示数据是占位块 */
const gridSrcs = computed(() => {
  const imgs = cardImgs.value;
  if (imgs.length && typeof imgs[0] === 'string') return imgs.slice(0, 9);
  return [];
});
const gridPhs = computed(() => {
  const imgs = cardImgs.value;
  if (imgs.length && typeof imgs[0] !== 'string') return imgs.slice(0, 9);
  return [];
});

/* 正文里有、但没进卡片的图（回退封面逻辑时用） */
const fallbackGrid = computed(() => {
  if (cardImgs.value.length) return [];
  if (props.post.noCardImgs) return [];
  const srcs = bodySrcs.value.slice();
  const cover = props.post.cover;
  if (cover && srcs.indexOf(cover) !== -1) {
    srcs.splice(srcs.indexOf(cover), 1);
    srcs.unshift(cover);
  }
  return srcs.slice(0, 9);
});

const shownSrcs = computed(() => (gridSrcs.value.length ? gridSrcs.value : fallbackGrid.value));
/* 旧版 home.html：占位块九宫格（演示数据）不设 grid-on，只有「真图进卡片」或
   「正文图回退成九宫格」才隐藏正文图。跟着对齐，避免有正文图的帖子在卡片态被藏图。 */
const gridOn = computed(() => shownSrcs.value.length > 0);
const hideBodyImgs = computed(() => shownSrcs.value.length > 0 || !!props.post.noCardImgs);

/* 能否展开：
   · 文字超 6 行 → 展开看全文
   · 正文里有图 → 展开切回「原排版 + 大图」（折叠态正文图一律被 CSS 隐藏：
     有九宫格时被 .grid-on 藏，无九宫格时被 .folded 藏，所以必须有入口，
     否则正文图不可达）；展开后 .post.expanded 会把九宫格收掉、正文图放回原位
   注意不能用「正文图 - 卡片图」的差值判定：封面为空时 fallbackGrid 会把正文图
   整批搬进九宫格，差值归零 → 按钮消失，而九宫格只是裁切缩略图，图实际看不了 */
const canFold = computed(() => textOver.value || bodySrcs.value.length > 0);

/* 按钮文案跟着原因走：文字没溢出时展开只是切到原排版，不叫「展开全文」
   箭头由 svg 负责（.fold-btn.open 转 180°），文案里不要塞 ▾/▴ */
const foldLabel = computed(() => (folded.value
  ? (textOver.value ? '展开全文' : '查看完整图文')
  : '收起'));

/* 坏图标记：src 键 → 加载失败后显示「图片丢失」占位 */
const broken = ref({});
function markBroken(key) { broken.value[key] = true; }

/* ---------- 折叠：量高时先把正文图藏掉，图片不参与「是否超过 6 行」 ----------
   measuring 期间 v-html 强制切回折叠版：已展开的卡片重算高度时不能把 h1 算进去 */
async function measure() {
  const el = bodyEl.value;
  if (!el) return;
  measuring.value = true;
  await nextTick();
  el.classList.add('measuring');
  const h = el.scrollHeight;
  el.classList.remove('measuring');
  const lh = parseFloat(getComputedStyle(el).lineHeight) || 25;
  textOver.value = h > lh * 6 + 4;

  measured.value = true;

  if (!canFold.value) {
    folded.value = false;
    maxH.value = '';
    measuring.value = false;
    return;
  }
  folded.value = true;
  applyFold();
  measuring.value = false;
}

function applyFold() {
  const el = bodyEl.value;
  if (!el) return;
  if (folded.value && textOver.value) {
    el.classList.add('folded');
    const lh = parseFloat(getComputedStyle(el).lineHeight) || 25;
    maxH.value = (lh * 6 + 4) + 'px';
  } else {
    el.classList.remove('folded');
    maxH.value = '';
  }
}

function toggleFold() {
  folded.value = !folded.value;
  applyFold();
}

onMounted(() => nextTick(measure));
watch(() => props.post.html, () => nextTick(measure));

/* ---------- 互动 ---------- */
async function toggleLike(ev) {
  if (needLogin()) return;
  const next = !liked.value;
  liked.value = next;                              /* 先乐观上屏 */
  likeCount.value = Math.max(0, likeCount.value + (next ? 1 : -1));
  if (liked.value && window.FX && window.FX.burstFrom) window.FX.burstFrom(ev.currentTarget, 9);
  if (!server.value) return;                       /* 演示/本地帖只改本地 */
  const r = next ? await likePost(props.post.id) : await cancelPostLike(props.post.id);
  if (!r || !r.ok) {                               /* 接口失败：回滚本地状态 */
    liked.value = !next;
    likeCount.value = Math.max(0, likeCount.value + (next ? -1 : 1));
  }
}

function toggleComments() {
  commentsOpen.value = !commentsOpen.value;
  if (commentsOpen.value) {
    /* 重新打开评论 = 回到折叠态：收起全靠评论气泡图标，不再单独给「收起评论」按钮 */
    cmtsAllOpen.value = false;
    ensureServerCmts();
    nextTick(() => inputEl.value && inputEl.value.focus());
  }
}

/* 服务端帖：首次展开评论拉一次全量（POST /user/comments/get），
   CommentsGetVO 归一化成卡片口径；接口失败保持空列表可继续演示 */
const cmtsLoaded = ref(false);
let cmtsLoading = false;

function mapServerCmts(list) {
  const nickById = {};
  list.forEach((c) => { if (c && c.id != null) nickById[c.id] = c.nickname || '同学'; });
  return list.map((c) => ({
    id: 's' + c.id,
    name: c.nickname || '同学',
    initial: (c.nickname || '同').charAt(0),
    avatarUrl: c.avatar || '',
    time: fmtTime(c.createTime),
    text: c.content || '',
    me: !!c.me,                                    /* 我发的评论 → 昵称后「我」徽标 */
    replyToId: (c.rootId != null && c.rootId !== -1) ? 's' + c.rootId : undefined,
    replyTo: (c.rootId != null && c.rootId !== -1)
      ? (nickById[c.replyId] || nickById[c.replyUserId] || '') : undefined,
    /* 后端字段留存：发回复要回传 rootId / 被回复评论 id / 其作者 id
       （VO 目前没有评论作者 userId，_uid 只能先落 null，回复降级本地） */
    _serverId: c.id,
    _rootId: c.rootId,
    _uid: c.userId != null ? c.userId : null
  }));
}

async function ensureServerCmts() {
  if (!server.value || cmtsLoaded.value || cmtsLoading) return;
  cmtsLoading = true;
  const r = await fetchComments(props.post.id);
  cmtsLoading = false;
  if (r && r.ok && Array.isArray(r.list)) {
    cmts.value = normalizeCmts(mapServerCmts(r.list), props.seed);
    cmtsLoaded.value = true;
  }
}

function startReply(c) {
  const rootId = c.replyToId ? c.replyToId : c.id;
  reply.value = { name: c.name, id: rootId, target: c };
  commentsOpen.value = true;
  ensureServerCmts();
  nextTick(() => inputEl.value && inputEl.value.focus());
}

function cancelReply() {
  reply.value = { name: '', id: '', target: null };
}

async function send() {
  if (needLogin()) return;
  const text = (inputEl.value && inputEl.value.value || '').trim();
  if (!text) return;

  /* 服务端帖：先落库（失败降级为本地展示，不阻断演示）。
     回复映射：被回复对象是根 → rootId=replyId=它自己 id；是楼中楼 → rootId=所属根、replyId=它自己 */
  let rootId = -1, replyId = -1, replyUserId = -1;
  const target = reply.value.target;
  if (target && target._serverId != null) {
    replyId = target._serverId;
    rootId = (target._rootId != null && target._rootId !== -1) ? target._rootId : target._serverId;
    replyUserId = target._uid != null ? target._uid : -1;
  }
  let r = { ok: false };
  if (server.value && typeof props.post.id === 'number') {
    r = await addComment(props.post.id, rootId, replyId, replyUserId, text);
  }

  const c = {
    id: 'c' + Date.now(),
    name: (auth.user || {}).name || '同学',
    initial: (auth.user || {}).initial || '学',
    avatarUrl: (auth.user || {}).avatar || '',
    time: '刚刚',
    text,
    replyTo: reply.value.name,
    replyToId: reply.value.id || undefined,
    me: true               /* 自己发的评论：昵称后带「我」徽标（正式版由接口 me 字段驱动） */
  };
  if (server.value && r.ok) { c._serverId = null; c._rootId = rootId; c._uid = null; }
  cmts.value = cmts.value.concat([c]);
  inputEl.value.value = '';
  cancelReply();

  /* 新评论落在折叠区里会被藏住 → 发送后自动展开对应层 */
  if (c.replyToId) subOpen.value[c.replyToId] = true;
  else cmtsAllOpen.value = true;

  /* 自己发布的帖子：评论持久化到 xj-feed（服务端帖不走这里） */
  if (props.post.id && !server.value) emit('persist-comment', props.post.id, c);
}

function onEmoji() {
  emit('open-emoji', { btn: emojiBtn.value, input: inputEl.value });
}

/* 评论正文：先放大 emoji，再整体交给模板转义（Vue 插值本身会转义） */
const EMOJI_RE = /(\p{Extended_Pictographic}(?:\uFE0F|\u200D\p{Extended_Pictographic})*)/gu;
function cmtParts(text) {
  const out = [];
  let last = 0;
  const s = String(text || '');
  s.replace(EMOJI_RE, (m, _g, idx) => {
    if (idx > last) out.push({ t: s.slice(last, idx) });
    out.push({ t: m, emoji: true });
    last = idx + m.length;
    return m;
  });
  if (last < s.length) out.push({ t: s.slice(last) });
  return out;
}

defineExpose({ cancelReply });
</script>

<template>
  <article class="post" :class="{ 'grid-on': gridOn || hideBodyImgs, expanded: measured && canFold && !folded }">
    <div class="post-head">
      <span class="avatar">
        <img v-if="post.avatarUrl && !avBroken" :src="post.avatarUrl" alt="" @error="avBroken = true" />
        <template v-else>{{ post.initial || '宇' }}</template>
      </span>
      <span class="post-who"><b>{{ post.name || '小宇' }}</b><span>{{ post.time }}</span></span>
      <span class="chip brand">{{ post.tag }}</span>
    </div>

    <p class="post-title-line" v-if="post.title">{{ post.title }}</p>

    <div class="post-foldwrap">
      <div class="post-body" ref="bodyEl" :class="{ folded: folded && textOver }"
           :style="maxH ? { maxHeight: maxH } : null" v-html="bodyView"></div>
    </div>

    <!-- 九宫格：用户发布的真图；加载失败的格子显式标出，不再静默空白 -->
    <div v-if="shownSrcs.length" class="post-imgs post-grid-f" :class="'n' + shownSrcs.length">
      <template v-for="(s, i) in shownSrcs" :key="i + s.slice(0, 64) + (s.length % 97)">
        <img v-if="!broken[i + s]" :src="s" alt="" @error="markBroken(i + s)">
        <div v-else class="ph ph-broken" title="这张图的本地数据已损坏或丢失">图片丢失</div>
      </template>
    </div>

    <!-- 九宫格：演示占位块 -->
    <div v-else-if="gridPhs.length" class="post-imgs" :class="'n' + gridPhs.length">
      <div v-for="(im, i) in gridPhs" :key="i" class="ph" :style="im.style">{{ im.label }}</div>
    </div>

    <button class="fold-btn" :class="{ open: !folded }" type="button" v-if="canFold" @click="toggleFold">
      <span>{{ foldLabel }}</span>
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"
           stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>
    </button>

    <div class="post-foot">
      <button class="foot-btn like-btn" :class="{ liked }" type="button" aria-label="点赞" @click="toggleLike">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
             stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" v-html="HEART"></svg>
        <b>{{ likeCount }}</b>
      </button>

      <button class="foot-btn comment-btn" type="button" aria-label="评论" @click="toggleComments">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
             stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" v-html="CHAT"></svg>
        <b>{{ cmts.length || post.cmtCount || 0 }}</b>
      </button>

      <span style="flex: 1"></span>
      <span v-if="post.mine" class="chip ok">刚发布</span>
    </div>

    <!-- 评论区：两级（顶级平铺，回复缩进） -->
    <div class="post-comments" v-show="commentsOpen">
      <div class="comment-list">
        <template v-for="r in shownRoots" :key="r.id">
          <div class="comment-item">
            <span class="avatar">
              <img v-if="r.avatarUrl && !brokenAv[r.id]" :src="r.avatarUrl" alt=""
                   @error="brokenAv[r.id] = true" />
              <template v-else>{{ r.initial || (r.name || '').charAt(0) }}</template>
            </span>
            <div class="comment-body">
              <p class="comment-name">{{ r.name }}<i v-if="r.me" class="cmt-me">我</i></p>
              <p class="comment-text">
                <span v-if="r.replyTo" class="cmt-at">回复 @{{ r.replyTo }}</span>
                <template v-for="(p, i) in cmtParts(r.text)" :key="i">
                  <i v-if="p.emoji" class="emj">{{ p.t }}</i><template v-else>{{ p.t }}</template>
                </template>
              </p>
              <p class="comment-meta">
                <span class="comment-time">{{ r.time }}</span>
                <button class="cmt-reply" type="button" @click="startReply(r)">回复</button>
              </p>
            </div>
          </div>

          <div v-if="subsOf(r.id).length" class="cmt-subs">
            <div v-for="c in shownSubs(r.id)" :key="c.id" class="comment-item">
              <span class="avatar">
                <img v-if="c.avatarUrl && !brokenAv[c.id]" :src="c.avatarUrl" alt=""
                     @error="brokenAv[c.id] = true" />
                <template v-else>{{ c.initial || (c.name || '').charAt(0) }}</template>
              </span>
              <div class="comment-body">
                <p class="comment-name">{{ c.name }}<i v-if="c.me" class="cmt-me">我</i></p>
                <p class="comment-text">
                  <span v-if="c.replyTo" class="cmt-at">回复 @{{ c.replyTo }}</span>
                  <template v-for="(p, i) in cmtParts(c.text)" :key="i">
                    <i v-if="p.emoji" class="emj">{{ p.t }}</i><template v-else>{{ p.t }}</template>
                  </template>
                </p>
                <p class="comment-meta">
                  <span class="comment-time">{{ c.time }}</span>
                  <button class="cmt-reply" type="button" @click="startReply(c)">回复</button>
                </p>
              </div>
            </div>

            <button v-if="subsOf(r.id).length > SUB_SHOW" class="cmt-more sub"
                    :class="{ open: subOpen[r.id] }" type="button"
                    :aria-expanded="subOpen[r.id] ? 'true' : 'false'"
                    @click="toggleSubs(r.id)">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"
                   stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>
              <span>{{ subsOf(r.id).length }} 条回复</span>
            </button>
          </div>
        </template>

        <button v-if="roots.length > CMT_SHOW" class="cmt-more"
                :class="{ open: cmtsAllOpen }" type="button"
                :aria-expanded="cmtsAllOpen ? 'true' : 'false'"
                @click="cmtsAllOpen = !cmtsAllOpen">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"
               stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>
          <span>{{ cmtsAllOpen ? '收起 ' + roots.length + ' 条评论' : '展开全部 ' + roots.length + ' 条评论' }}</span>
        </button>
      </div>

      <div class="comment-form">
        <span class="avatar">
          <img v-if="myAvatar && !myAvBroken" :src="myAvatar" alt="" @error="myAvBroken = true" />
          <template v-else>{{ (auth.user || {}).initial || '学' }}</template>
        </span>
        <input ref="inputEl" class="comment-input" type="text" maxlength="200"
               :placeholder="reply.name ? '回复 @' + reply.name + '：' : '写评论，回车发送…'"
               @keydown.enter.prevent="send"
               @keydown.esc="cancelReply">
        <button ref="emojiBtn" class="emoji-btn cmt-emoji" type="button"
                title="表情" aria-label="插入表情" @click.stop="onEmoji">😊</button>
        <button class="comment-send" type="button" @click="send">发送</button>
      </div>
    </div>
  </article>
</template>
