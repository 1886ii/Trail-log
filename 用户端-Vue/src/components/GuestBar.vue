<script setup>
/* 访客提示条：游客浏览首页时的身份说明（顶部常驻，登录后消失） */
import { useRoute, useRouter } from 'vue-router';
import VIcon from './VIcon.vue';

const route = useRoute();
const router = useRouter();

function goLogin() {
  router.push({ name: 'login', query: { next: route.fullPath } });
}
</script>

<template>
  <div class="guest-bar" id="guest-bar">
    <span class="gb-ico"><VIcon name="user" /></span>
    <span class="gb-txt">
      当前以<b>访客身份</b>浏览 —— 登录后才能发布记录、做任务和使用全部功能。
    </span>
    <span class="spacer"></span>
    <button class="gb-login" type="button" @click="goLogin">去登录</button>
  </div>
</template>
