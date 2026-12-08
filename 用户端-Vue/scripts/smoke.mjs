/* ============================================================
   路由级冒烟测试（jsdom + IIFE 单文件构建）
   ------------------------------------------------------------
   把 dist-smoke/smoke-bundle.js 以经典 <script> 注入 jsdom，
   逐页改 hash 并等待渲染，捕获运行时报错。
   用法：先 npx vite build --config vite.smoke.config.js，再 node scripts/smoke.mjs
   ============================================================ */
import { readFileSync } from 'node:fs';
import { JSDOM, VirtualConsole } from 'jsdom';

const BUNDLE = 'dist-smoke/smoke-bundle.js';
const bundle = readFileSync(BUNDLE, 'utf8');

const STUBS = `
window.matchMedia = window.matchMedia || function () {
  return { matches: false, addEventListener() {}, removeEventListener() {}, addListener() {}, removeListener() {} };
};
window.scrollTo = function () {};
window.HTMLElement.prototype.scrollTo = function () {};
window.HTMLElement.prototype.scrollIntoView = window.HTMLElement.prototype.scrollIntoView || function () {};
(function () {
  var ctx = new Proxy({}, {
    get: function (t, k) {
      if (k === 'canvas') return {};
      return function () {
        if (k === 'createLinearGradient' || k === 'createRadialGradient') return { addColorStop: function () {} };
        if (k === 'measureText') return { width: 10 };
        return undefined;
      };
    },
    set: function () { return true; }
  });
  window.HTMLCanvasElement.prototype.getContext = function () { return ctx; };
})();
window.IntersectionObserver = window.IntersectionObserver || function () {
  return { observe() {}, unobserve() {}, disconnect() {}, takeRecords() { return []; } };
};
/* jsdom 没 fetch：不补的话 installAuthGuard 里 window.fetch.bind 直接抛，整个 bundle 求值中断，
   一条都没挂载却全报 PASS（假绿）。这里给个「接口空响应」的桩，让页面真跑起来 */
window.fetch = window.fetch || function () {
  return Promise.resolve({ ok: true, status: 200, json: function () { return Promise.resolve({ code: 200, data: null }); } });
};
window.confirm = function () { return true; };
window.alert = function () {};
window.prompt = function () { return ''; };
window.__pageErrors = [];
window.addEventListener('error', function (e) {
  window.__pageErrors.push(String((e.error && e.error.stack) || e.message || 'script error'));
});
window.addEventListener('unhandledrejection', function (e) {
  window.__pageErrors.push('promise: ' + String((e.reason && e.reason.stack) || e.reason));
});
`;

/* 会话种子：只注入主循环实例（dom1）。游客守卫断言的 dom2 不注入 */
const SEED = `
try {
  localStorage.setItem('xj-session', JSON.stringify({
    account: 'jiayu', name: '小宇', initial: '宇', role: '初三 · 学生',
    perm: 'full', loginAt: Date.now()
  }));
} catch (e) { /* noop */ }
`;

const vc = new VirtualConsole();
vc.on('jsdomError', (e) => { /* 资源加载类的 jsdom 错误忽略 */ });
vc.forwardTo(console, { jsdomErrors: 'none' });

const dom = new JSDOM(
  `<!DOCTYPE html><html><head><meta charset="utf-8"></head>
   <body><div id="app"></div>
   <script>${STUBS}</script>
   <script>${SEED}</script>
   <script>${bundle.replace(/<\/script>/g, '<\\/script>')}</script>
   </body></html>`,
  {
    url: 'http://127.0.0.1:5178/',
    runScripts: 'dangerously',
    pretendToBeVisual: true,
    virtualConsole: vc
  }
);

const w = dom.window;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
await sleep(1200);   /* 等首屏挂载 */

const PAGES = [
  ['#/home', '首页'],
  ['#/daily', '每日任务'],
  ['#/task-report', '今日完成报告'],
  ['#/answer-history', '作答记录'],
  ['#/practice', '每日题目'],
  ['#/answer?id=q1', '作答·选择'],
  ['#/answer?id=q2', '作答·填空'],
  ['#/answer?id=m1', '作答·材料'],
  ['#/words', '单词'],
  ['#/reading', '阅读'],
  ['#/read?ch=3', '阅读正文'],
  ['#/essay', '作文'],
  ['#/essay-write?id=t1', '写作文·写作态'],
  ['#/essay-write?id=t2', '写作文·结果态'],
  ['#/essay-write?id=t3', '写作文·终评态'],
  ['#/calc', '每日计算'],
  ['#/all', '全科'],
  ['#/post', '发布记录'],
  ['#/my-posts?demo=1', '我的记录(演示)'],
  ['#/me', '个人中心'],
  ['#/me-edit', '编辑资料'],
  ['#/poster', '周报海报'],
  ['#/mistakes', '错题本'],
  ['#/mistake-review?demo=1', '错题复习'],
  ['#/mistake-review?demo=1&selftest&walk', '错题复习·走完']
];

let pass = 0, fail = 0;
for (const [hash, label] of PAGES) {
  w.__pageErrors.length = 0;
  w.location.hash = hash;
  await sleep(700);
  const errs = w.__pageErrors.slice();
  /* 没有 data-page = 应用根本没挂载（bundle 求值中断时也会 0 报错，曾经因此全绿假象） */
  const mounted = !!w.document.body.getAttribute('data-page');
  if (!mounted) errs.push('页面未挂载（body[data-page] 为空）');
  if (errs.length) {
    fail++;
    console.log('FAIL', label, '(' + hash + ')');
    errs.slice(0, 3).forEach((e) => console.log('   ', String(e).split('\n').slice(0, 3).join('\n    ')));
  } else {
    pass++;
    console.log('PASS', label);
  }
}

/* 顺带把错题复习的自检断言带出来 */
const st = w.document.body.getAttribute('data-selftest');
if (st) console.log('\nselftest:', st);

/* ============ 游客守卫断言（独立实例：不种会话） ============ */
const dom2 = new JSDOM(
  `<!DOCTYPE html><html><head><meta charset="utf-8"></head>
   <body><div id="app"></div>
   <script>${STUBS}</script>
   <script>${bundle.replace(/<\/script>/g, '<\\/script>')}</script>
   </body></html>`,
  { url: 'http://127.0.0.1:5178/', runScripts: 'dangerously', pretendToBeVisual: true, virtualConsole: vc }
);
const w2 = dom2.window;
await sleep(1200);

/* ① 游客直进内页 → 重定向登录页 */
w2.__pageErrors.length = 0;
w2.location.hash = '#/post';
await sleep(600);
const onLogin = w2.document.body.getAttribute('data-page') === 'auth'
  && w2.location.hash.indexOf('#/login') === 0;
console.log(onLogin ? 'PASS' : 'FAIL', '游客守卫 · 进 /post 被重定向到登录页' + (onLogin ? '' : ' (hash=' + w2.location.hash + ')'));
if (onLogin) pass++; else fail++;

/* ② 登录页带 ?next → 守卫不再二次跳走 */
const hasNext = w2.location.hash.indexOf('next=') >= 0;
console.log(hasNext ? 'PASS' : 'FAIL', '游客守卫 · 重定向携带 next 回跳参数');
if (hasNext) pass++; else fail++;

/* ③ 游客进首页 → 可浏览 + 访客条出现 */
w2.location.hash = '#/home';
await sleep(600);
const homeOk = w2.document.body.getAttribute('data-page') === 'home'
  && !!w2.document.getElementById('guest-bar');
console.log(homeOk ? 'PASS' : 'FAIL', '游客守卫 · 首页可浏览且出现访客条');
if (homeOk) pass++; else fail++;

console.log('\n== smoke: ' + pass + ' pass, ' + fail + ' fail ==');
process.exit(fail ? 1 : 0);
