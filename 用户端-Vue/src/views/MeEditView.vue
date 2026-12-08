<script setup>
/* ============================================================
   编辑资料（对齐 user 表可编辑字段）
   ------------------------------------------------------------
   展示身份（昵称/真实姓名/性别/签名/头像）/ 学业档案（年级学期/
   教材版本/学校班级/科目与目标）/ 学习节奏（每日题量）。
   头像：选图 → POST /user/avatar（后端转 PNG 存 /media/账号.png）
         → 拿到路径暂存，点「保存并返回」时随 POST /user/updateInfo
         的 11 字段一起提交（后端 UserUpdateVO 口径）。
   其余字段点「保存并返回」提交真接口；科目表改完仍即存本地缓存
   （subjectGoal 的权威值以保存按钮提交为准）。
   ============================================================ */
import { ref, computed, onMounted, onBeforeUnmount } from 'vue';
import { useRouter } from 'vue-router';
import {
  readProfile, writeProfile, onSubjects, targetSum, pickImage
} from '../lib/profile.js';
import { updateMe, uploadAvatar, getSession, fetchMe, fetchSubjects } from '../lib/session.js';

const router = useRouter();
const p = ref(readProfile());
/* 头像不吃本地缓存：xj-profile 按浏览器存、跨账号共享，会残留上一个用户的头像。
   编辑页头像以 DB 为唯一来源 —— 进页先按「无头像」（首字母）渲染，fetchMe 到达后回填 */
p.value.avatar = '';
const avatarFail = ref(false);
const err = ref('');
const saved = ref(false);
const toastMsg = ref('');
let toastTimer = null;
let autoTimer = null;

/* 年级 12 档（一年级~高三）+ 教材 9 版（version 0-8），与后端编码同口径 */
const GRADE_NAMES = ['一年级', '二年级', '三年级', '四年级', '五年级', '六年级',
                     '初一', '初二', '初三', '高一', '高二', '高三'];
const VERSIONS = ['人教版', '北师大版', '苏教版', '青岛版（六三制）', '青岛版（五四制）',
                  '西师版', '沪教版', '冀教版', '湘教版'];

/* 会话里的编码（登录/userinfo 同步的）权威性高于本地文本 —— 预填用编码解码 */
const sess = getSession();
const gc = (sess && typeof sess.grade === 'number') ? sess.grade : 0;
if (gc >= 1 && gc <= 24) {
  p.value.grade = GRADE_NAMES[(gc - 1) >> 1];
  p.value.term  = gc % 2 ? '上学期' : '下学期';
}
const vc = (sess && typeof sess.version === 'number') ? sess.version : null;
if (vc !== null && VERSIONS[vc]) p.value.textbook = VERSIONS[vc];

/* ---------- 预填：进页拉 GET /user/userinfo，后端已有数据覆盖表单 ----------
   本地缓存只做兜底（后端没到/失败时表单不至于全空）；
   拉到后重新立快照 —— 保存时只提交和快照不同的字段，
   没改的字段不传，后端 <if test="!= null"> 跳过，DB 原值不动 */
function subjSig(list) {
  return (list || []).map((s) =>
    s.name + ':' + (s.on ? 1 : 0) + ':' + String(s.target == null ? '' : s.target).trim()
  ).join('|');
}
const snap = ref(null);
function takeSnap() {
  const q = p.value;
  snap.value = {
    nickname: q.nickname.trim(),
    realName: q.realName.trim(),
    gender: q.gender || '不填',
    signature: q.signature.trim(),
    grade: q.grade,
    term: q.term,
    textbook: q.textbook,
    school: (q.school || '').trim(),
    className: (q.className || '').trim(),
    dailyCount: String(q.dailyCount),
    subjectsSig: subjSig(q.subjects)
  };
}
takeSnap();                       /* 先用本地状态立兜底快照 */

function applyMe(m) {
  const q = p.value;
  if (m.nickname)  q.nickname  = m.nickname;
  if (m.realName)  q.realName  = m.realName;
  q.gender = m.gender || '不填';
  if (m.signature) q.signature = m.signature;
  if (typeof m.grade === 'number' && m.grade >= 1 && m.grade <= 24) {
    q.grade = GRADE_NAMES[(m.grade - 1) >> 1];
    q.term  = m.grade % 2 ? '上学期' : '下学期';
  }
  if (typeof m.version === 'number' && VERSIONS[m.version]) q.textbook = VERSIONS[m.version];
  if (m.school)    q.school    = m.school;
  if (m.className) q.className = m.className;
  if (typeof m.dailyCount === 'number' && m.dailyCount > 0) q.dailyCount = String(m.dailyCount);
  /* 科目行交给 buildSubjectRows 合成（要和后端科目表交叉），这里不动 */
  /* DB 空即空（换账号后旧值不留），有值带 ?t= 破缓存 */
  q.avatar = m.avatar ? (m.avatar + '?t=' + Date.now()) : '';
  avatarFail.value = false;
}

/* 科目行合成：后端科目表（GET /user/subject/list，权威集合与顺序）
   × DB subjectGoal（权威 on/target）。
   —— subjectGoal 里表外的历史科目追加在尾部，不丢数据
   —— 科目表拉不到时回落默认九科（subjectGoal 仍按名并入） */
function buildSubjectRows(dbSubjects, backendList) {
  const q = p.value;
  const cur = q.subjects;
  const dbList = Array.isArray(dbSubjects) ? dbSubjects : [];
  const base = (Array.isArray(backendList) && backendList.length) ? backendList : null;
  const norm = (d) => ({ name: d.name, on: d.on !== false, target: String(d.target == null ? '' : d.target) });

  if (!base) {
    if (dbList.length) {
      const hit = new Map(dbList.map((s) => [s.name, s]));
      q.subjects = cur.map((s) => norm(hit.get(s.name) || { name: s.name, on: false, target: '' }));
      /* DB 里默认九科之外的科目也补进尾部 */
      dbList.forEach((d) => {
        if (!q.subjects.some((s) => s.name === d.name)) q.subjects.push(norm(d));
      });
    }
    return;
  }

  const have = new Set(base);
  const dbHit = new Map(dbList.map((s) => [s.name, s]));
  const rows = base.map((n) => norm(dbHit.get(n) || { name: n, on: false, target: '' }));
  dbList.forEach((d) => {
    if (d && d.name && !have.has(d.name)) rows.push(norm(d));
  });
  q.subjects = rows;
}

onMounted(async () => {
  const [mr, sr] = await Promise.all([fetchMe(), fetchSubjects()]);
  if (mr.ok) applyMe(mr.data);
  buildSubjectRows(mr.ok ? mr.data.subjects : null, sr.ok ? sr.list : null);
  takeSnap();                     /* 快照以「当前表单」为准：后端到了取后端，没到取本地 */
});

const initial = computed(() => (p.value.nickname || '学').charAt(0));

function toast(msg) {
  toastMsg.value = msg;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { toastMsg.value = ''; }, 1800);
}

/* ---------- 头像：选图 → 传 /user/avatar → 拿干净路径暂存，随保存一起提交 ---------- */
const avatarDirty = ref(false);    /* 本次进入编辑页后换过头像 */
const avatarPath = ref('');        /* 后端返回的干净路径（/media/xj0001.png，无 ?t=） */
const uploading = ref(false);

async function changeAvatar() {
  if (uploading.value) return;
  const src = await pickImage(false);
  if (!src) return;
  const prev = p.value.avatar;             /* 失败时回退预览 */
  p.value.avatar = src;

  /* dataURL → File（pickImage 产出 dataURL，上传接口只收二进制） */
  try {
    const blob = await (await fetch(src)).blob();
    const file = new File([blob], 'avatar.png', { type: blob.type || 'image/png' });
    uploading.value = true;
    const r = await uploadAvatar(file);
    if (!r.ok) {
      p.value.avatar = prev;
      toast(r.msg);
      return;
    }
    avatarDirty.value = true;
    avatarPath.value = r.url.split('?')[0];   /* 存干净路径进 DB，?t= 只用于展示破缓存 */
    p.value.avatar = r.url;
    avatarFail.value = false;
    toast('头像已上传，点「保存并返回」生效');
  } catch (e) {
    p.value.avatar = prev;
    toast('图片读取失败，换一张试试');
  } finally {
    uploading.value = false;
  }
}

/* ---------- 科目表 ---------- */
const MAX_SCORE = 150;
function scoreBad(v) {
  if (String(v == null ? '' : v).trim() === '') return '';
  const n = parseFloat(v);
  if (!(n > 0)) return 'zero';
  if (n > MAX_SCORE) return 'over';
  return '';
}

const total = computed(() => targetSum(p.value));
const onCount = computed(() => onSubjects(p.value).length);
const badCount = computed(() => onSubjects(p.value).filter((s) => scoreBad(s.target) === 'over').length);
const zeroCount = computed(() => onSubjects(p.value).filter((s) => scoreBad(s.target) === 'zero').length);

const note = computed(() => {
  if (!onCount.value) return '还没有开启任何科目';
  if (badCount.value) return '有 ' + badCount.value + ' 科的分数超过单科满分 150，超出会被清空，请改一下';
  if (zeroCount.value) return '目标分要填大于 0 的数字，或者留空不填';
  const filled = onSubjects(p.value).filter((s) => parseFloat(s.target) > 0).length;
  if (filled < onCount.value) return '已开 ' + onCount.value + ' 科 · ' + (onCount.value - filled) + ' 科还没填分数';
  return '已开 ' + onCount.value + ' 科 · 全部已填';
});

function autoSave() {
  clearTimeout(autoTimer);
  autoTimer = setTimeout(() => {
    const q = readProfile();
    q.subjects = p.value.subjects.map((s) => ({ ...s }));
    writeProfile(q);
  }, 400);
}

function toggleOn(s) {
  s.on = !s.on;
  err.value = '';
  autoSave();
}
function onTargetInput(s, e) {
  const v = e.target.value;
  const bad = scoreBad(v);
  if (bad === 'over') {
    e.target.value = '';
    s.target = '';
    toast('「' + s.name + '」目标分最多 150 分，已清空');
    autoSave();
    err.value = '';
    return;
  }
  s.target = v;
  autoSave();
  err.value = '';
}

/* ---------- 保存：POST /user/updateInfo（只提交和快照不同的字段 + 本次新头像路径） ---------- */
const saving = ref(false);
async function save() {
  if (saving.value || saved.value) return;
  const q = p.value;

  /* 1) 先 diff：没改任何东西就不发请求，避免全量覆盖 */
  const s = snap.value || {};
  const form = {};
  if (q.nickname.trim() !== s.nickname)           form.nickname  = q.nickname;
  if (q.realName.trim() !== s.realName)           form.realName  = q.realName;
  if ((q.gender || '不填') !== s.gender)          form.gender    = q.gender || '不填';
  if (q.signature.trim() !== s.signature)         form.signature = q.signature;
  if (q.grade !== s.grade || q.term !== s.term) { form.grade    = q.grade; form.term = q.term; }
  if (q.textbook !== s.textbook)                  form.textbook  = q.textbook;
  if ((q.school || '').trim() !== s.school)       form.school    = q.school;
  if ((q.className || '').trim() !== s.className) form.className = q.className;
  if (String(q.dailyCount) !== s.dailyCount)      form.dailyCount = q.dailyCount;
  if (subjSig(q.subjects) !== s.subjectsSig)      form.subjects  = q.subjects;
  if (avatarDirty.value)                          form.avatarPath = avatarPath.value;

  if (!Object.keys(form).length) {
    toast('没有改动，无需保存');
    return;
  }

  /* 2) 校验（只对要提交的状态做，快照本身来自 DB 已是合法值） */
  if (form.nickname !== undefined && !form.nickname.trim()) {
    err.value = '昵称不能为空，家长在管理端靠它认出你。'; return;
  }
  /* '' 不合法（个性签名除外）：清空后的字段直接拦下不发请求，与后端 <if != ''> 口径一致 */
  const EMPTY_LABEL = { realName: '真实姓名', school: '学校', className: '班级' };
  const emptyKey = Object.keys(EMPTY_LABEL).find((k) =>
    form[k] !== undefined && !String(form[k]).trim());
  if (emptyKey) {
    err.value = '「' + EMPTY_LABEL[emptyKey] + '」不能为空，请填回内容或恢复原值（只有个性签名可以留空）。';
    return;
  }
  if (form.subjects !== undefined) {
    if (!onSubjects(q).length) {
      err.value = '至少要把一个科目的「练习」打开，否则每天没有任务可发。';
      return;
    }
    const over = onSubjects(q).filter((x) => scoreBad(x.target) === 'over')[0];
    if (over) {
      err.value = '「' + over.name + '」的目标分填了 ' + over.target + ' 分，单科满分是 150 分，最多只能填 150。';
      return;
    }
    const bad = onSubjects(q).filter((x) => scoreBad(x.target) === 'zero')[0];
    if (bad) {
      err.value = '「' + bad.name + '」的目标分要填一个大于 0 的数字，或者留空不填。';
      return;
    }
  }

  err.value = '';
  saving.value = true;
  const r = await updateMe(form);
  saving.value = false;
  if (!r.ok) {
    err.value = r.msg;
    /* 会话已失效：401 已在 session 层作废本地登录态，这里直接送登录页，
       避免用户反复点保存（后端重启后旧 Cookie 一律 401） */
    if (r.expired) setTimeout(() => router.push({ name: 'login', query: { next: '/me/edit' } }), 900);
    return;
  }

  /* 后端成功：本地缓存同步一份兜底（后端不可用时展示层回落用） */
  writeProfile({
    ...q,
    nickname: q.nickname.trim(),
    realName: q.realName.trim(),
    signature: q.signature.trim(),
    school: (q.school || '').trim(),
    className: (q.className || '').trim(),
    subjects: q.subjects.map((x) => ({ ...x }))
  });

  saved.value = true;
  setTimeout(() => router.push({ name: 'me' }), 620);
}

onBeforeUnmount(() => {
  clearTimeout(autoTimer);
  clearTimeout(toastTimer);
});
</script>

<template>
  <div>
    <RouterLink class="pf-back reveal" :to="{ name: 'me' }">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"
           stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path d="M14.6 5.6 8.2 12l6.4 6.4"/>
      </svg>
      返回个人中心
    </RouterLink>

    <!-- 展示身份 -->
    <section class="section reveal">
      <div class="panel">
        <h2 class="pf-gtitle">展示身份</h2>

        <div class="pf-field">
          <span class="pf-label">头像</span>
          <div class="pf-ctrl" style="display:flex;align-items:center;gap:12px;flex-wrap:wrap">
            <span v-if="!p.avatar || avatarFail" class="avatar" style="width:44px;height:44px;font-size:17px">{{ initial }}</span>
            <img v-else :src="p.avatar" alt="头像" @error="avatarFail = true"
                 style="width:44px;height:44px;border-radius:50%;object-fit:cover">
            <button class="btn-ghost" type="button" @click="changeAvatar">更换头像</button>
            <span class="pf-hint" style="margin:0">正方形裁切后存 512×512，约 40KB</span>
          </div>
        </div>

        <div class="pf-field">
          <label class="pf-label" for="edNick">昵称<span class="req">*</span></label>
          <div class="pf-ctrl">
            <input id="edNick" v-model="p.nickname" class="pf-input" type="text" maxlength="12"
                   placeholder="例：小宇" autocomplete="off">
            <p class="pf-hint">最长 12 个字，家长在管理端也靠它认出你</p>
          </div>
        </div>

        <div class="pf-field">
          <label class="pf-label" for="edReal">真实姓名</label>
          <div class="pf-ctrl">
            <input id="edReal" v-model="p.realName" class="pf-input" type="text" maxlength="12"
                   placeholder="选填，只有家长能看到" autocomplete="off">
          </div>
        </div>

        <div class="pf-field">
          <span class="pf-label">性别</span>
          <div class="pf-ctrl">
            <div class="pf-seg">
              <button v-for="v in ['男', '女', '不填']" :key="v" type="button"
                      :class="{ on: p.gender === v }" @click="p.gender = v">{{ v }}</button>
            </div>
          </div>
        </div>

        <div class="pf-field">
          <label class="pf-label" for="edSign">个性签名</label>
          <div class="pf-ctrl">
            <textarea id="edSign" v-model="p.signature" class="pf-input" maxlength="40"
                      placeholder="不填就自动显示「年级 · 教材」"></textarea>
          </div>
        </div>
      </div>
    </section>

    <!-- 学业档案 -->
    <section class="section reveal">
      <div class="panel">
        <h2 class="pf-gtitle">学业档案 · 决定出题的难度与范围</h2>

        <div class="pf-field">
          <span class="pf-label">年级<span class="req">*</span></span>
          <div class="pf-ctrl">
            <div class="pf-chips">
              <button v-for="v in GRADE_NAMES" :key="v" class="pf-chip" type="button"
                      :class="{ on: p.grade === v }" @click="p.grade = v">{{ v }}</button>
            </div>
            <p class="pf-hint">一年级到高三共 12 档，配合下面的学期组成提交编码（1–24）</p>
          </div>
        </div>

        <div class="pf-field">
          <span class="pf-label">学期<span class="req">*</span></span>
          <div class="pf-ctrl">
            <div class="pf-seg">
              <button v-for="v in ['上学期', '下学期']" :key="v" type="button"
                      :class="{ on: p.term === v }" @click="p.term = v">{{ v }}</button>
            </div>
          </div>
        </div>

        <div class="pf-field">
          <span class="pf-label">教材版本<span class="req">*</span></span>
          <div class="pf-ctrl">
            <div class="pf-chips">
              <button v-for="v in VERSIONS" :key="v" class="pf-chip" type="button"
                      :class="{ on: p.textbook === v }"
                      @click="p.textbook = v">{{ v }}</button>
            </div>
            <p class="pf-hint">数学教材版本（提交编码 0–8），决定出题素材贴着哪个版本的课本</p>
          </div>
        </div>

        <div class="pf-field">
          <label class="pf-label" for="edSchool">学校</label>
          <div class="pf-ctrl">
            <input id="edSchool" v-model="p.school" class="pf-input" type="text" maxlength="20"
                   placeholder="如 实验中学" autocomplete="off">
          </div>
        </div>

        <div class="pf-field">
          <label class="pf-label" for="edCls">班级</label>
          <div class="pf-ctrl">
            <input id="edCls" v-model="p.className" class="pf-input" type="text" maxlength="20"
                   placeholder="如 初三(3)班" autocomplete="off">
          </div>
        </div>

        <div class="pf-field pf-field-wide">
          <span class="pf-label">科目与目标<span class="req">*</span></span>
          <div class="pf-ctrl">
            <div class="sb-head">
              <span>科目</span><span>练习</span>
              <span>目标分</span>
            </div>

            <div class="sb-list">
              <div v-for="s in p.subjects" :key="s.name" class="sb-row" :class="{ 'is-off': !s.on }">
                <span class="sb-name">{{ s.name }}</span>
                <button class="sb-on" :class="{ on: s.on }" type="button"
                        :aria-pressed="s.on ? 'true' : 'false'" @click="toggleOn(s)">练</button>
                <input :value="s.target" class="pf-input sb-in sb-score" type="number"
                       min="0" max="150" step="1" inputmode="numeric" placeholder="目标分"
                       :disabled="!s.on" :class="{ 'is-bad': scoreBad(s.target) === 'zero' }"
                       @input="onTargetInput(s, $event)">
              </div>
            </div>

            <div class="sb-total" :class="{ 'is-bad': !!(badCount || zeroCount) }">
              <span class="sb-total-lbl">目标总分</span>
              <b :class="{ 'is-bad': !!(badCount || zeroCount) }">{{ total }}</b><i>分</i>
              <span class="sb-total-note">{{ note }}</span>
            </div>

            <p class="pf-hint">
              「练习」决定每天出不出的这科的题。<br>
              目标分<b>单科满分 150</b>，填了就留在成绩曲线里当该科的目标线；填超 150 会被清空。
              这一块改完<b>立即保存</b>，不用等下面按钮。
            </p>
          </div>
        </div>
      </div>
    </section>

    <!-- 学习节奏（DB 只有 dayCount；大考/开始时间/每周休息已删） -->
    <section class="section reveal">
      <div class="panel">
        <h2 class="pf-gtitle">学习节奏</h2>

        <div class="pf-field">
          <span class="pf-label">每日题量</span>
          <div class="pf-ctrl">
            <div class="pf-seg">
              <button v-for="v in ['5', '10', '15', '20']" :key="v" type="button"
                      :class="{ on: p.dailyCount === v }" @click="p.dailyCount = v">{{ v }} 题</button>
            </div>
            <p class="pf-hint">按科目算，每天只轮 1–2 科</p>
          </div>
        </div>
      </div>
    </section>

    <p v-if="err" class="pf-err">{{ err }}</p>

    <div class="pf-savebar reveal">
      <button class="btn-brand" type="button" style="flex:1"
              :disabled="saved || saving" @click="save">
        {{ saved ? '已保存' : (saving ? '保存中…' : '保存并返回') }}
      </button>
      <RouterLink class="btn-ghost" :to="{ name: 'me' }">取消</RouterLink>
    </div>

    <Teleport to="body">
      <div v-if="toastMsg" class="toast on">{{ toastMsg }}</div>
    </Teleport>
  </div>
</template>
