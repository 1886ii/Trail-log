/* ============================================================
   首页信息流 · 分页数据层
   ------------------------------------------------------------
   真接口优先：GET /user/post/list（lastPostId 游标分页），
   归一化成 PostCard 消费的字段；接口失败只回本地真实帖（xj-feed），无演示池。
   HomeView 只认 fetchFeedPage({ lastId, size }) 一个入口。
   ============================================================ */

import { fetchFeedList, fetchPostTags, fetchMyPostList } from './session.js';
import { loadPosts, fmtTime, esc } from './posts.js';

/* ---------- Quill delta → HTML（服务端 contentDelta 是唯一内容真源） ----------
   复用一个隐藏编辑器实例做转换；转换失败回落 plainText 纯文本 */
let quillMod = null;
async function getQuill() {
  if (!quillMod) quillMod = await import('quill');
  return quillMod.default;
}
let convEditor = null;
async function deltaToHtml(deltaStr, plainText) {
  try {
    const ops = (typeof deltaStr === 'string' ? JSON.parse(deltaStr) : deltaStr) || {};
    const Quill = await getQuill();
    if (!convEditor) {
      convEditor = document.createElement('div');
      convEditor.style.cssText = 'position:absolute;left:-9999px;top:0;width:640px';
      document.body.appendChild(convEditor);
      convEditor.__quill = new Quill(convEditor, { readOnly: true, modules: { toolbar: false } });
    }
    const q = convEditor.__quill;
    q.setContents({ ops: Array.isArray(ops.ops) ? ops.ops : [] });
    const el = convEditor.querySelector('.ql-editor');
    return el ? el.innerHTML : '';
  } catch (e) {
    const t = esc(plainText || '');
    return t ? '<p>' + t + '</p>' : '';
  }
}

/* cover 落库是 JSON 数组串（'["/media/a.png"]'）或 null */
function parseCover(raw) {
  if (!raw) return [];
  try {
    const arr = JSON.parse(raw);
    if (Array.isArray(arr)) return arr.filter((s) => typeof s === 'string' && s);
  } catch (e) { /* 非 JSON：按单个路径处理 */ }
  return typeof raw === 'string' && raw ? [raw] : [];
}

/* ---------- 分类映射：postTagId → tagName（/user/post_tag/list 缓存） ---------- */
let tagMapCache = null;
async function getTagMap() {
  if (tagMapCache) return tagMapCache;
  const map = {};
  const r = await fetchPostTags();
  if (r.ok && Array.isArray(r.list)) {
    r.list.forEach((t) => { if (t && t.id != null) map[t.id] = t.tagName || '图文记录'; });
  }
  tagMapCache = map;
  return map;
}

async function normalizeFeedItem(it, tagMap) {
  const html = await deltaToHtml(it.contentDelta, it.plainText);
  const name = it.nickname || '同学';
  return {
    id: it.id,
    server: true,
    name,
    initial: name.charAt(0) || '学',
    avatarUrl: it.avatar || '',        /* 空则卡片回落首字母色块 */
    time: fmtTime(it.createTime),
    /* 后端 tagName 已返回则优先用；缺省时按 postTagId 查本地映射 */
    tag: (it.tagName || '').trim() || tagMap[it.postTagId] || '图文记录',
    title: it.title || '',
    html,
    imgs: parseCover(it.cover),
    cover: null,                      /* 已并入 imgs（字符串数组 = 真图九宫格） */
    likes: it.likeCount || 0,
    liked: !!it.likeState,
    cmtCount: it.commentCount || 0,
    cmts: [],
    /* 编辑用：delta 是唯一内容真源，比回填 html 更准（高亮/标题/图 op 都在）；
       plain/words 给「有没有真的改过」的对比用 */
    delta: it.contentDelta || '',
    plain: it.plainText || '',
    words: it.wordCount || 0,
    /* 后端 VO 补 visibility 后即生效（1=仅自己）；现在没有该字段则一律按公开 */
    vis: it.visibility === 1 ? '仅自己' : '公开'
  };
}

/* ============================================================
   入口：真接口优先，失败回落 mock
   —— 真接口：lastId=null 拉首页；下一页传上一页最后一条 id
   —— mock：lastId=null 重置游标，内部游标按 size 前进
   ============================================================ */
export async function fetchFeedPage({ lastId = null, size = 6 } = {}) {
  let r = null;
  try { r = await fetchFeedList({ lastId, size }); } catch (e) { r = null; }

  if (r && r.ok) {
    const tagMap = await getTagMap();
    const list = [];
    for (const it of r.list) list.push(await normalizeFeedItem(it, tagMap));
    return {
      ok: true,
      list,
      total: null,                                  /* 游标模式没有 total */
      hasMore: list.length === size,
      lastId: list.length ? list[list.length - 1].id : lastId
    };
  }

  /* 接口失败：只回自己发的本地真实帖（xj-feed 是用户发布内容的本地缓存，不是假数据），
     不再拼演示帖池 —— 没有本地帖就空状态。degraded 带回视图层便于诊断。 */
  return {
    ok: true,
    list: loadPosts().map((p) => ({ ...p, mine: true })),
    total: null,
    hasMore: false,
    lastId: null,
    degraded: true,
    unauth: !!(r && r.status === 401),
    msg: (r && r.msg) || '接口处理失败'
  };
}

/* ============================================================
   我的记录：POST /user/post/my（myPosts 在外层 VO 里，头像昵称只给一份）
   —— 把外层 avatar/nickname 合进每个条目，复用首页同一套归一化，
      这样列表卡片、时光隧道、回看弹层吃的都是同一形状
   —— 失败返回 ok:false，由视图决定是否回落本地演示数据
   ============================================================ */
export async function fetchMyPostPage({ lastId = null, size = 20, tagId = null } = {}) {
  let r = null;
  try { r = await fetchMyPostList({ lastId, size, tagId }); } catch (e) { r = null; }
  if (!r || !r.ok) {
    return { ok: false, status: (r && r.status) || 0, msg: (r && r.msg) || '我的记录获取失败', list: [], hasMore: false };
  }
  const tagMap = await getTagMap();
  const list = [];
  for (const it of r.list) {
    list.push(await normalizeFeedItem({
      ...it,
      avatar: it.avatar || r.avatar,        /* 条目没头像 → 用外层那一份 */
      nickname: it.nickname || r.nickname
    }, tagMap));
  }
  return {
    ok: true,
    user: { avatar: r.avatar || '', nickname: r.nickname || '' },
    list,
    hasMore: list.length === size,
    lastId: list.length ? list[list.length - 1].id : lastId
  };
}

