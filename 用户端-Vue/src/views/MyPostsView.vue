<script setup>
/* ============================================================
   我的记录 = 时光隧道（3D 照片隧道）+ 类型筛选列表
   ------------------------------------------------------------
   数据源：登录后走 POST /user/post/my（游标分页，只查自己的，含仅自己可见）；
   未登录/接口失败回落 localStorage['xj-feed'] + 演示数据（?demo），页面永不空白。
   列表 / 回看弹层 / 隧道共用同一批对象引用，三处同时生效。
   ============================================================ */
import { ref, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  TAGS, VIS, visMeta, visOf, loadPosts, savePosts, seedDemoPosts,
  htmlToText, imgCount, firstImg, pidOf
} from '../lib/posts.js';
import { fetchPostTags, isRealUser, updateMyPost, deleteMyPost } from '../lib/session.js';
import { fetchMyPostPage } from '../lib/feed.js';
import { createTunnel } from '../lib/tunnel.js';

const route = useRoute();
const router = useRouter();

const PAGE = 20;                        /* /user/post/my 的 size（后端上限 50） */
const posts = ref([]);
/* 隧道 / 统计条吃的是「全部记录」，与分类筛选解耦 ——
   服务端切分类会带 postTagId 重拉，posts 变成该分类的子集，
   若隧道也跟着它走，切到空分类时整块 560px 隧道会直接消失（页面全白） */
const tunnelPosts = ref([]);
const filter = ref('全部');
const tagOpts = ref([{ id: null, name: '全部' }].concat(TAGS.filter((t) => t !== '全部').map((t) => ({ id: null, name: t }))));
const serverMode = ref(false);           /* true = 数据来自 /user/post/my */
const hasMore = ref(false);
const loadingMore = ref(false);
const loadErr = ref('');
const needLogin = ref(false);            /* 401 = 后端会话失效（重启会清空），给出重新登录入口 */
let cursor = null;

const curTagId = computed(() => {
  const t = tagOpts.value.find((o) => o.name === filter.value);
  return t && t.id != null ? t.id : null;
});

const canvasEl = ref(null);
const wrapEl = ref(null);
const barEl = ref(null);
const posEl = ref(null);

const modal = ref(null);        /* { card } */
const visSheet = ref(null);     /* { pid, title, cur } */
const delSheet = ref(null);     /* { pid, title } 删除确认 */

let tun = null;

/* ---------- 派生 ---------- */
const shown = computed(() => (filter.value === '全部'
  ? posts.value
  : posts.value.filter((p) => (p.tag || '图文记录') === filter.value)));

/* 空态语义：选了分类而结果为空 ≠ 账号一条都没发过。
   服务端模式切 tag 会带着 postTagId 重拉，posts 此时只代表「这个分类的记录」，
   它为空只说明这个分类没发过 —— 不能再拿「这个账号还没有发布过记录」忽悠人 */
const tagEmpty = computed(() => filter.value !== '全部' && !shown.value.length);

const countText = computed(() => (
  '· ' + (serverMode.value && hasMore.value ? '已加载 ' : '共 ') + posts.value.length + ' 条' +
  /* 服务端模式 posts 已经是「当前分类」的结果，再叠加分类名会变成「共 3 条 · 图文记录 3 条」 */
  (serverMode.value || filter.value === '全部' ? '' : ' · ' + filter.value + ' ' + shown.value.length + ' 条')
));

const stats = computed(() => {
  let words = 0, imgs = 0, likes = 0;
  tunnelPosts.value.forEach((p) => {
    words += htmlToText(p.html).length;
    imgs += imgCount(p);
    likes += p.likes || 0;
  });
  return [
    { n: tunnelPosts.value.length, label: '条记录' },
    { n: words, label: '写的字' },
    { n: imgs, label: '张图片' },
    { n: likes, label: '次被点赞' }
  ];
});

function snipOf(p) {
  const t = htmlToText(p.html);
  if (t) return { text: t, only: false };
  if (imgCount(p)) return { text: '📷 图片记录', only: true };
  return null;
}

/* ---------- 可见范围 ---------- */
function openVis(pid, e) {
  if (e) e.stopPropagation();
  const p = posts.value.find((x, i) => pidOf(x, i) === String(pid));
  if (!p) return;
  visSheet.value = {
    pid: String(pid),
    title: p.title || htmlToText(p.html).slice(0, 14) || '这条记录',
    cur: visOf(p)
  };
}
function pickVis(v) {
  const s = visSheet.value;
  if (!s) return;
  const p = posts.value.find((x, i) => pidOf(x, i) === String(s.pid));
  visSheet.value = null;
  if (!p || visOf(p) === v) return;

  const old = visOf(p);
  p.vis = v;                                   /* 先上屏 */
  posts.value = posts.value.slice();
  if (modal.value) modal.value = { card: { ...modal.value.card } };

  /* 服务端帖：落库（visibility 0 公开 / 1 仅自己），失败回滚并说明 */
  if (p.server && typeof p.id === 'number') {
    updateMyPost({ id: p.id, visibility: v === '公开' ? 0 : 1 }).then((r) => {
      if (r.ok) return;
      p.vis = old;
      posts.value = posts.value.slice();
      if (modal.value) modal.value = { card: { ...modal.value.card } };
      alert('可见范围没保存：' + r.msg);
    });
    return;
  }
  if (!savePosts(posts.value)) alert('保存失败：本地存储空间不足');
}

/* ---------- 回看 ---------- */
function openModal(card) {
  modal.value = { card };
  document.body.classList.add('no-scroll');
}
function closeModal() {
  modal.value = null;
  document.body.classList.remove('no-scroll');
}
function onKey(e) {
  if (e.key !== 'Escape') return;
  if (delSheet.value) { delSheet.value = null; return; }
  if (visSheet.value) { visSheet.value = null; return; }
  if (modal.value) closeModal();
}

/* ---------- 编辑 / 删除 ---------- */
/* 服务端帖不在本地 xj-feed 里，编辑页单靠 ?edit=<id> 找不到它 ——
   用 sessionStorage 交接一份快照（含原始 delta），刷新编辑页也还在 */
const EDIT_KEY = 'xj-edit-post';

function goEdit(pid) {
  const p = posts.value.find((x, i) => pidOf(x, i) === String(pid));
  if (!p) return;
  if (p.server && typeof p.id === 'number') {
    let ok = true;
    try {
      sessionStorage.setItem(EDIT_KEY, JSON.stringify({
        id: p.id,
        title: p.title || '',
        tag: p.tag || '',
        vis: p.vis || '仅自己',
        delta: p.delta || '',
        html: p.html || '',
        imgs: p.imgs || []
      }));
    } catch (e) { ok = false; }
    if (!ok) { alert('这条记录太大，浏览器存不下编辑快照 —— 换个设备试试'); return; }
    router.push({ name: 'post', query: { edit: p.id, server: '1' } });
    return;
  }
  router.push({ name: 'post', query: { edit: pid } });
}
function askDel(pid, e) {
  if (e) e.stopPropagation();
  const p = posts.value.find((x, i) => pidOf(x, i) === String(pid));
  if (!p) return;
  delSheet.value = {
    pid: String(pid),
    title: p.title || htmlToText(p.html).slice(0, 14) || (imgCount(p) ? '图片记录' : '这条记录')
  };
}
async function confirmDel() {
  const s = delSheet.value;
  if (!s) return;
  const p = posts.value.find((x, i) => pidOf(x, i) === s.pid);
  delSheet.value = null;
  if (!p) return;

  /* 服务端帖：先软删（state=1），成功才从列表摘掉；失败保留并说明 */
  if (p.server && typeof p.id === 'number') {
    const r = await deleteMyPost(p.id);
    if (!r.ok) { alert('删除失败：' + r.msg); return; }
    posts.value = posts.value.filter((x) => x !== p);
    tunnelPosts.value = tunnelPosts.value.filter((x) => x !== p);
  } else {
    const left = posts.value.filter((x) => x !== p);
    savePosts(left);
    posts.value = left;
    tunnelPosts.value = tunnelPosts.value.filter((x) => x !== p);
  }
  /* 隧道与列表共用这批对象引用，删除后重建隧道（灯数量/进度随之更新） */
  mountTunnel();
}

const modalSnip = computed(() => {
  const t = (modal.value && modal.value.card.text) || '';
  return t ? (t.length > 120 ? t.slice(0, 120) + '…' : t) : '';
});

/* ---------- 初始化 ---------- */
function goLatest() {
  if (window.__tun && window.__tun.go) window.__tun.go(0);
}

function mountTunnel() {
  if (tun) { tun.destroy(); tun = null; }
  /* 全部删光时没有画布可挂，直接退出（列表空态接管展示） */
  if (!tunnelPosts.value.length || !canvasEl.value) return;
  tun = createTunnel({
    canvas: canvasEl.value,
    wrap: wrapEl.value,
    bar: barEl.value,
    posEl: posEl.value,
    latestBtn: null,
    posts: tunnelPosts.value,
    snapMode: 'snap' in route.query,
    deepMode: 'deep' in route.query,
    firstImg, imgCount, htmlToText, pidOf,
    onOpen: openModal
  });

  /* 隧道 section 是 v-if="tunnelPosts.length"：数据回来才插进 DOM，而 App 的
     FX.init() 在路由切换那一刻就跑完了 —— 没人给它加 .in，它就永远停在
     .reveal 的 opacity:0 上。结果是顶部 560px 一片空白，看着像「啥也没有」。
     数据落地后补一次 reveal，让它正常入场 */
  nextTick(() => {
    if (window.FX && window.FX.reveal) window.FX.reveal();
  });
}

/* ---------- 数据加载 ---------- */
async function loadFirst() {
  loadErr.value = '';
  needLogin.value = false;
  let r = null;
  try {
    r = await fetchMyPostPage({ size: PAGE, tagId: curTagId.value });
  } catch (e) {
    /* 归一化阶段抛异常（delta 畸形 / Quill 转换失败）过去会静默黑屏：
       页面既没数据也没提示，看着就是「什么都没有」—— 这里必须显式说出来 */
    loadErr.value = '记录渲染失败：' + ((e && e.message) || e);
    console.error('[my-posts] 数据归一化异常', e);
    return false;
  }
  if (!r.ok) {
    loadErr.value = r.msg || '我的记录获取失败';
    needLogin.value = r.status === 401;
    console.warn('[my-posts] 接口失败', { status: r.status, msg: r.msg });
    return false;
  }
  console.info('[my-posts] 服务端返回 ' + r.list.length + ' 条', r.user);
  posts.value = r.list;
  /* 只有「全部」这一次拉取代表全量，用它给隧道/统计条供数；
     分类页拿到的子集不能覆盖隧道，否则切到空分类隧道会整块消失 */
  if (filter.value === '全部') tunnelPosts.value = r.list;
  cursor = r.lastId;
  hasMore.value = r.hasMore;
  serverMode.value = true;
  return true;
}

async function loadMore() {
  if (loadingMore.value || !hasMore.value) return;
  loadingMore.value = true;
  try {
    const r = await fetchMyPostPage({ lastId: cursor, size: PAGE, tagId: curTagId.value });
    if (!r.ok) { loadErr.value = r.msg || '加载更多失败'; return; }
    posts.value = posts.value.concat(r.list);
    if (filter.value === '全部') tunnelPosts.value = posts.value;
    cursor = r.lastId;
    hasMore.value = r.hasMore;
    await nextTick();
    mountTunnel();                    /* 隧道吃全量，追加后重建 */
  } finally { loadingMore.value = false; }
}

/* 服务端筛选走 postTagId：切 tab 重新拉第一页（本地模式纯前端过滤，无需请求）
   隧道不受分类影响，已经挂上就别重建 —— 重建会把镜头打回开头重飞一次 */
watch(filter, async () => {
  if (!serverMode.value) return;
  await loadFirst();
  await nextTick();
  if (!tun) mountTunnel();
});

onMounted(async () => {
  /* 标签 tab：接口成功用真分类（带 id，服务端筛选要 postTagId）；失败保留本地三分类 */
  fetchPostTags().then((r) => {
    if (r && r.ok && r.list.length) {
      tagOpts.value = [{ id: null, name: '全部' }].concat(r.list.map((t) => ({ id: t.id, name: t.name })));
    }
  });

  document.addEventListener('keydown', onKey);
  await nextTick();

  /* 登录用户先走真接口；未登录 / 接口失败才回落本地（?demo 只对本地模式生效） */
  let okServer = false;
  if (isRealUser()) okServer = await loadFirst();

  if (!okServer) {
    let list = loadPosts();
    if ('demo' in route.query && !list.length) {
      savePosts(seedDemoPosts());
      list = loadPosts();
      /* 与旧版一致：演示数据就绪后带 ?snap 重进，隧道直接停在最新（跳过开场穿梭） */
      router.replace({ query: { ...route.query, snap: '' } });
    }
    posts.value = list;
    tunnelPosts.value = list;
    serverMode.value = false;
  }

  await nextTick();
  mountTunnel();
});

onBeforeUnmount(() => {
  if (tun) tun.destroy();
  document.removeEventListener('keydown', onKey);
  document.body.classList.remove('no-scroll');
});
</script>

<template>
  <div>
    <!-- 时光隧道：吃「全部记录」，切分类不影响它（否则空分类时整块 560px 会消失） -->
    <section v-if="tunnelPosts.length" class="section reveal">
      <div ref="wrapEl" class="sky-panel">
        <div class="sky-canvas-wrap">
          <!-- id="tun-cv" 不能省：global.css 的画布尺寸（height:560px/移动端470px）挂在 #tun-cv 上 -->
          <canvas id="tun-cv" ref="canvasEl"></canvas>
        </div>
        <div class="sky-head">
          <span class="sky-title">✦ 我的时光隧道</span>
          <span class="sky-legend">
            <span><i style="background:#6C8DFF"></i>图文</span>
            <span><i style="background:#3DD68C"></i>笔记</span>
            <span><i style="background:#FFB65C"></i>随感</span>
          </span>
        </div>
        <div class="tun-progress"><div ref="barEl" class="tun-bar"></div></div>
        <div ref="posEl" class="tun-pos"></div>
        <button class="sky-reset" type="button" title="回到最新一条" @click="goLatest">⤓ 最新</button>
      </div>

      <div class="mp-stats-row">
        <div v-for="s in stats" :key="s.label" class="mp-stat">
          <b>{{ s.n }}</b><span>{{ s.label }}</span>
        </div>
      </div>
    </section>

    <!-- 记录列表 -->
    <section class="section reveal">
      <div class="mp-list-head">
        <h2 class="section-title">全部记录 <span class="count">{{ countText }}</span></h2>
        <div class="tag-opts mp-tabs">
          <button v-for="t in tagOpts" :key="t.name" class="tag-opt" :class="{ active: filter === t.name }"
                  type="button" @click="filter = t.name">{{ t.name }}</button>
        </div>
      </div>

      <div v-if="shown.length" class="mp-list2">
        <article v-for="(p, i) in shown" :key="pidOf(p, i)" class="post mp-card"
                 title="去首页查看完整记录" @click="router.push({ name: 'home' })">
          <div class="mp-meta">
            <span class="chip brand">{{ p.tag || '图文记录' }}</span>
            <span>{{ p.time || '' }}</span>
            <button class="vis-chip" :class="visMeta(visOf(p)).cls" type="button"
                    title="点击修改可见范围" @click="openVis(pidOf(p, i), $event)">
              <span class="vis-chip-i">{{ visMeta(visOf(p)).ico }}</span>{{ visMeta(visOf(p)).v }}
            </button>
            <span class="mp-acts">
              <button class="mp-act" type="button" title="修改这条记录"
                      @click.stop="goEdit(pidOf(p, i))">✎ 编辑</button>
              <button class="mp-act danger" type="button" title="删除这条记录"
                      @click.stop="askDel(pidOf(p, i), $event)">🗑 删除</button>
            </span>
          </div>
          <p v-if="p.title" class="post-title-line">{{ p.title }}</p>
          <p v-if="snipOf(p)" class="mp-snip" :class="{ 'mp-snip-onlyimg': snipOf(p).only }">{{ snipOf(p).text }}</p>
          <div class="mp-stats">
            <span>♥ {{ p.likes || 0 }}</span>
            <span>💬 {{ p.cmtCount != null ? p.cmtCount : ((p.cmts && p.cmts.length) || 0) }}</span>
            <span v-if="imgCount(p)">📷 {{ imgCount(p) }} 图</span>
          </div>
        </article>
      </div>

      <!-- 服务端游标分页：还有下一页就露出「加载更多」 -->
      <div v-if="serverMode && hasMore" class="mp-more">
        <button class="mp-more-btn" type="button" :disabled="loadingMore" @click="loadMore">
          {{ loadingMore ? '加载中…' : '加载更多' }}
        </button>
      </div>
      <p v-if="loadErr" class="mp-loaderr">
        {{ loadErr }}
        <button v-if="needLogin" class="mp-relogin" type="button"
                @click="router.push({ name: 'login', query: { next: '/my-posts' } })">去重新登录</button>
      </p>

      <!-- 空态两种语义，别混着说：
           ① 选了分类但该分类为空（本地过滤空 / 服务端按 postTagId 拉回 0 条）
           ② 一条都没有（仅「全部」下成立）
           注意不能写 v-else-if —— 它会跟上面 loadErr 那个 v-if 配对，
           导致「有 6 条数据也弹『这个类型下还没有记录』」 -->
      <div v-if="tagEmpty" class="panel mp-empty">
        <p class="mp-empty-title">「{{ filter }}」下还没有记录</p>
        <p class="mp-empty-sub">写一条这个分类的记录，或先看看全部。</p>
        <div class="mp-empty-acts">
          <RouterLink class="btn-brand" :to="{ name: 'post' }">去写一条</RouterLink>
          <button class="btn-ghost" type="button" @click="filter = '全部'">查看全部记录</button>
        </div>
      </div>

      <div v-else-if="!posts.length" class="panel mp-empty">
        <p class="mp-empty-title">{{ serverMode ? '这个账号还没有发布过记录' : '隧道还没有灯' }}</p>
        <p class="mp-empty-sub">发布第一条记录，点亮时光隧道的起点。</p>
        <RouterLink class="btn-brand" :to="{ name: 'post' }">去发布一条</RouterLink>
        <button v-if="!serverMode && !loadErr" class="mp-relogin" type="button"
                @click="router.push({ name: 'login', query: { next: '/my-posts' } })">登录看我的记录</button>
      </div>
    </section>

    <!-- 照片回看 -->
    <Teleport to="body">
      <div v-if="modal" class="tun-modal" @click.self="closeModal">
        <div class="tun-mcard">
          <button class="tun-mclose" type="button" title="关闭" @click="closeModal">✕</button>
          <div class="tun-mimg">
            <img v-if="modal.card.photo && modal.card.img !== null" :src="modal.card.photo" alt="">
          </div>
          <div class="tun-mbody">
            <p class="tun-mtitle">{{ modal.card.p.title || modal.card.title }}</p>
            <p class="tun-mmeta">
              {{ modal.card.tag }}{{ modal.card.date ? ' · ' + modal.card.date : '' }}
              · ♥ {{ modal.card.p.likes || 0 }} · 💬 {{ (modal.card.p.cmts && modal.card.p.cmts.length) || 0 }}
            </p>
            <button class="tun-mvis" type="button" title="点击修改可见范围"
                    @click="openVis(modal.card.pid)">
              <span>{{ visMeta(visOf(modal.card.p)).ico }}</span>可见范围：<b>{{ visMeta(visOf(modal.card.p)).v }}</b><span class="tun-mvis-go">修改 ›</span>
            </button>
            <p class="tun-msnip">{{ modalSnip }}</p>
            <RouterLink class="btn-brand" :to="{ name: 'home' }" @click="closeModal">去首页查看完整记录</RouterLink>
          </div>
        </div>
      </div>
    </Teleport>

    <!-- 可见范围设置 -->
    <Teleport to="body">
      <div v-if="visSheet" class="vis-sheet" @click.self="visSheet = null">
        <div class="vis-card">
          <p class="vis-head">谁可以看这条记录</p>
          <p class="vis-sub">《{{ visSheet.title }}》· 当前 {{ visSheet.cur }}</p>
          <div class="vis-list">
            <button v-for="o in VIS" :key="o.v" class="vis-opt" :class="{ on: o.v === visSheet.cur }"
                    type="button" @click="pickVis(o.v)">
              <span class="vis-ico">{{ o.ico }}</span>
              <span class="vis-txt"><b>{{ o.v }}</b><i>{{ o.desc }}</i></span>
              <span class="vis-ck">✓</span>
            </button>
          </div>
          <button class="vis-cancel" type="button" @click="visSheet = null">取消</button>
        </div>
      </div>
    </Teleport>
    <!-- 删除确认 -->
    <Teleport to="body">
      <div v-if="delSheet" class="vis-sheet" @click.self="delSheet = null">
        <div class="vis-card">
          <p class="vis-head">删除这条记录？</p>
          <p class="vis-sub">《{{ delSheet.title }}》删除后不可恢复。</p>
          <button class="vis-del" type="button" @click="confirmDel">确认删除</button>
          <button class="vis-cancel" type="button" @click="delSheet = null">取消</button>
        </div>
      </div>
    </Teleport>
  </div>
</template>
