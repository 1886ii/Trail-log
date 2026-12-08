<script setup>
/* 顶栏：品牌 · 五格导航 · 主题 · 头像下拉（个人中心 / 我的记录 / 我的错题 / 退出） */
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import VIcon from './VIcon.vue';
import { NAV } from '../lib/nav.js';
import { auth, signOut } from '../lib/session.js';
import { theme, toggleTheme } from '../lib/theme.js';
import { stGetJSON } from '../lib/storage.js';

const route = useRoute();
const router = useRouter();

const menuOpen = ref(false);

const user = computed(() => auth.user || { name: '同学', initial: '同', role: '学生' });
const isGuest = computed(() => !!(auth.user && auth.user.guest));
const activeId = computed(() => route.meta.nav || route.name);

/* 头像：登录态只用会话里的 avatar（后端下发，空即空回落首字母色块，
   不再回落本地档案缓存——否则测试期写进 xj-profile 的旧路径会一直盖住兜底）；
   游客无后端，仍回落本地档案缓存 */
const avatarUrl = computed(() => {
  const s = auth.user;
  if (s && !s.guest) return (s && s.avatar) || '';
  const p = stGetJSON('xj-profile', {}) || {};
  return p.avatar || '';
});
const avatarFail = ref(false);
watch(avatarUrl, () => { avatarFail.value = false; });

/* 错题本待订正数：直接读存储，不依赖题库（顶栏每页都能显示红点） */
const mkPending = computed(() => {
  const _ = route.fullPath;                       /* 切页即重算 */
  const m = stGetJSON('xj-mistakes', {}) || {};
  return Object.keys(m).filter((k) => !m[k].fixed).length;
});

function closeMenu() { menuOpen.value = false; }
function onDocClick() { closeMenu(); }
function onKey(e) { if (e.key === 'Escape') closeMenu(); }

onMounted(() => {
  document.addEventListener('click', onDocClick);
  document.addEventListener('keydown', onKey);
});
onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick);
  document.removeEventListener('keydown', onKey);
});

watch(() => route.fullPath, closeMenu);

function go(name) {
  closeMenu();
  router.push({ name });
}

function doLogout() {
  closeMenu();
  /* 访客没有「退出」一说，直接去登录页 */
  if (isGuest.value) { router.push({ name: 'login' }); return; }
  signOut();
  router.replace({ name: 'login' });
}
</script>

<template>
  <div class="topbar-row">
    <RouterLink class="topbar-brand" :to="{ name: 'home' }" title="回到首页" aria-label="回到首页">
      <span class="brand-mark">学</span>
      <span class="brand-word">学迹</span>
    </RouterLink>

    <nav class="topnav" aria-label="主导航">
      <RouterLink v-for="n in NAV" :key="n.id" :to="{ name: n.name }"
                  :class="{ active: n.id === activeId }"
                  :aria-current="n.id === activeId ? 'page' : undefined">
        <VIcon :name="n.iconName" />
        <span>{{ n.label }}</span>
      </RouterLink>
    </nav>

    <div class="topbar-right">
      <button class="icon-btn" type="button" @click="toggleTheme"
              title="切换深色 / 浅色" aria-label="切换深色或浅色模式">
        <VIcon :name="theme === 'dark' ? 'sun' : 'moon'" />
      </button>

      <div class="avatar-wrap">
        <button class="avatar avatar-btn" type="button"
                aria-haspopup="true" :aria-expanded="menuOpen ? 'true' : 'false'"
                title="个人中心" @click.stop="menuOpen = !menuOpen">
          <img v-if="avatarUrl && !avatarFail" :src="avatarUrl" alt="" @error="avatarFail = true">
          <template v-else>{{ user.initial || '同' }}</template>
        </button>

        <div class="avatar-menu" v-show="menuOpen" @click.stop>
          <div class="avatar-menu-head">
            <b>{{ user.name }}</b>
            <span>{{ user.role }}</span>
          </div>
          <button type="button" class="avatar-menu-item" @click="go('me')">
            <VIcon name="user" />个人中心
          </button>
          <button type="button" class="avatar-menu-item" @click="go('myposts')">
            <VIcon name="pencil" />我的记录
          </button>
          <button type="button" class="avatar-menu-item" @click="go('answerHistory')">
            <VIcon name="check" />作答记录
          </button>
          <button type="button" class="avatar-menu-item" @click="go('mistakes')">
            <VIcon name="mistake" />我的错题
            <span v-if="mkPending > 0" class="avatar-menu-badge">{{ mkPending }}</span>
          </button>
          <button type="button" class="avatar-menu-item danger" @click="doLogout">
            <VIcon :name="isGuest ? 'user' : 'logout'" />{{ isGuest ? '去登录' : '退出登录' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
