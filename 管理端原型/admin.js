/* ============================================================
   学迹 · 管理端 admin.js（独立文件，与用户端不共用任何代码/数据）
   职责：侧边栏 + 顶栏渲染、登录态守卫、主题、抽屉/弹层/轻提示、小工具
   页面约定：<body data-page="dashboard" data-title="总览" data-sub="…">
     - 仅 index.html 用 data-page="auth"（不做守卫）
     - 内容区由各页自己写，这里只负责外壳
   ============================================================ */
window.ADMIN = (function () {

  /* ---------- 图标（内联 SVG，零依赖） ---------- */
  var P = {
    grid:     '<rect x="3.5" y="3.5" width="7" height="7" rx="1.6"/><rect x="13.5" y="3.5" width="7" height="7" rx="1.6"/><rect x="3.5" y="13.5" width="7" height="7" rx="1.6"/><rect x="13.5" y="13.5" width="7" height="7" rx="1.6"/>',
    users:    '<path d="M16 19v-1.6a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4V19"/><circle cx="9" cy="7.5" r="3.5"/><path d="M17 11.2a3.3 3.3 0 0 0 0-6.4"/><path d="M22 19v-1.6a4 4 0 0 0-3-3.8"/>',
    check:    '<path d="M5 4.5h14a1.5 1.5 0 0 1 1.5 1.5v13A1.5 1.5 0 0 1 19 20.5H5A1.5 1.5 0 0 1 3.5 19V6A1.5 1.5 0 0 1 5 4.5Z"/><path d="m8 12 2.6 2.6L16 9"/>',
    db:       '<ellipse cx="12" cy="6" rx="7.5" ry="3"/><path d="M4.5 6v12c0 1.7 3.4 3 7.5 3s7.5-1.3 7.5-3V6"/><path d="M4.5 12c0 1.7 3.4 3 7.5 3s7.5-1.3 7.5-3"/>',
    shield:   '<path d="M12 3.5 5 6v5.5c0 4.2 2.9 7.6 7 9 4.1-1.4 7-4.8 7-9V6l-7-2.5Z"/><path d="m9 12 2 2 4-4.2"/>',
    book:     '<path d="M4.5 5.5A2 2 0 0 1 6.5 3.5H19v17H6.5a2 2 0 0 1-2-2v-13Z"/><path d="M4.5 17.5h14.5"/><path d="M8.5 8h6"/>',
    abc:      '<path d="M3.5 17 7 7l3.5 10"/><path d="M4.6 14h4.8"/><path d="M13 11.5h3.2a2.3 2.3 0 0 1 0 4.6H13V9h3a2 2 0 0 1 0 4"/>',
    pen:      '<path d="M11 4.5h7.5a2 2 0 0 1 2 2V19a2 2 0 0 1-2 2H5.5a2 2 0 0 1-2-2V9"/><path d="M8.5 12.5 12 9l5 5-3.5 3.5H8.5v-5Z"/><path d="M14.2 6.8 16 5l3 3-1.8 1.8"/>',
    image:    '<rect x="3.5" y="4.5" width="17" height="15" rx="2"/><circle cx="9" cy="10" r="1.8"/><path d="m4.5 17 4.7-4.6 3.3 3.2 2.6-2.4 4.4 4"/>',
    layers:   '<path d="m12 3.5 8.5 4.3L12 12 3.5 7.8 12 3.5Z"/><path d="m4.6 12.2 7.4 3.7 7.4-3.7"/><path d="m4.6 16.4 7.4 3.7 7.4-3.7"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M12 2.6 13.4 5l2.7-.5.6 2.7 2.5 1.2-1.2 2.5 1.2 2.5-2.5 1.2-.6 2.7-2.7-.5L12 21.4 10.6 19l-2.7.5-.6-2.7L4.8 15.6 6 13.1 4.8 10.6l2.5-1.2.6-2.7 2.7.5L12 2.6Z"/>',
    plus:     '<path d="M12 5v14"/><path d="M5 12h14"/>',
    search:   '<circle cx="11" cy="11" r="6.5"/><path d="m16 16 4 4"/>',
    bell:     '<path d="M18 9a6 6 0 1 0-12 0c0 5-2 6-2 6h16s-2-1-2-6Z"/><path d="M10.3 19a2 2 0 0 0 3.4 0"/>',
    sun:      '<circle cx="12" cy="12" r="4"/><path d="M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.2 5.2l1.4 1.4M17.4 17.4l1.4 1.4M18.8 5.2l-1.4 1.4M6.6 17.4l-1.4 1.4"/>',
    moon:     '<path d="M20 14.2A8.4 8.4 0 0 1 9.8 4 8.5 8.5 0 1 0 20 14.2Z"/>',
    logout:   '<path d="M15 4.5h3.5a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H15"/><path d="M10 8l-4 4 4 4"/><path d="M6 12h9"/>',
    chev:     '<path d="m6 9 6 6 6-6"/>',
    chevR:    '<path d="m9 6 6 6-6 6"/>',
    x:        '<path d="M6 6l12 12M18 6 6 18"/>',
    filter:   '<path d="M4 6h16"/><path d="M7 12h10"/><path d="M10 18h4"/>',
    refresh:  '<path d="M20 11a8 8 0 0 0-13.6-4.6L4 8.5"/><path d="M4 5v4h4"/><path d="M4 13a8 8 0 0 0 13.6 4.6L20 15.5"/><path d="M20 19v-4h-4"/>',
    sparkle:  '<path d="M12 3.5l1.9 4.8L19 10l-5.1 1.7L12 16.5l-1.9-4.8L5 10l5.1-1.7L12 3.5Z"/><path d="M18.5 16.5l.7 1.8 1.8.7-1.8.7-.7 1.8-.7-1.8-1.8-.7 1.8-.7.7-1.8Z"/>',
    upload:   '<path d="M12 16V4"/><path d="m8 8 4-4 4 4"/><path d="M4.5 15v3.5a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2V15"/>',
    download: '<path d="M12 4v12"/><path d="m8 12 4 4 4-4"/><path d="M4.5 19.5h15"/>',
    edit:     '<path d="M16.5 4.5 19.5 7.5 9 18H6v-3l10.5-10.5Z"/><path d="M4 21h16"/>',
    trash:    '<path d="M4.5 7h15"/><path d="M9 7V4.8h6V7"/><path d="M6.5 7l1 12.2A2 2 0 0 0 9.5 21h5a2 2 0 0 0 2-1.8L17.5 7"/>',
    eye:      '<path d="M2.5 12S6 6.5 12 6.5 21.5 12 21.5 12 18 17.5 12 17.5 2.5 12 2.5 12Z"/><circle cx="12" cy="12" r="2.6"/>',
    eyeOff:   '<path d="M4 4.5 20 20.5"/><path d="M9.6 6.9A9.6 9.6 0 0 1 12 6.5c6 0 9.5 5.5 9.5 5.5a15 15 0 0 1-3 3.4"/><path d="M6.2 8.5A15 15 0 0 0 2.5 12S6 17.5 12 17.5a9.4 9.4 0 0 0 3.5-.7"/>',
    link:     '<path d="M10 13a4 4 0 0 0 5.7 0l2.6-2.6a4 4 0 0 0-5.7-5.7L11.4 5.9"/><path d="M14 11a4 4 0 0 0-5.7 0l-2.6 2.6a4 4 0 0 0 5.7 5.7l1.2-1.2"/>',
    chart:    '<path d="M4 20V10"/><path d="M10 20V4"/><path d="M16 20v-7"/><path d="M22 20H2"/>',
    star:     '<path d="m12 4 2.5 5.2 5.5.8-4 3.9 1 5.5-5-2.8-5 2.8 1-5.5-4-3.9 5.5-.8L12 4Z"/>',
    flag:     '<path d="M5.5 21V4"/><path d="M5.5 5h10.8l-1.3 3.5 1.3 3.5H5.5"/>',
    clock:    '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
    calendar: '<rect x="3.5" y="5.5" width="17" height="15" rx="2"/><path d="M3.5 10h17"/><path d="M8 3.5v4M16 3.5v4"/>',
    check2:   '<path d="m4.5 12.5 5 5 10-11"/>',
    alert:    '<path d="M12 4 2.8 20h18.4L12 4Z"/><path d="M12 10v4.5"/><path d="M12 17.4v.1"/>',
    info:     '<circle cx="12" cy="12" r="8.5"/><path d="M12 11v5.5"/><path d="M12 7.9v.1"/>',
    copy:     '<rect x="8.5" y="8.5" width="12" height="12" rx="2"/><path d="M15.5 5.5A2 2 0 0 0 13.5 3.5h-8a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2"/>',
    send:     '<path d="M21 3.5 10.5 14"/><path d="M21 3.5 14.5 21l-4-7.5L3 9.5 21 3.5Z"/>',
    target:   '<circle cx="12" cy="12" r="8.5"/><circle cx="12" cy="12" r="4.6"/><circle cx="12" cy="12" r="1"/>',
    file:     '<path d="M14 3.5H7a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8.5L14 3.5Z"/><path d="M14 3.5v5h5"/>'
  };
  function icon(n, cls) {
    var d = P[n] || P.info;
    return '<svg class="' + (cls || '') + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" ' +
           'stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + d + '</svg>';
  }

  /* ---------- 导航结构（唯一来源） ---------- */
  var NAV = [
    { group: '工作台', items: [
      { id: 'dashboard', label: '总览',     href: 'dashboard.html', icon: 'grid' },
      { id: 'students',  label: '学生管理', href: 'students.html',  icon: 'users' }
    ] },
    { group: '每天要发的', items: [
      { id: 'tasks',  label: '任务发布', href: 'tasks.html',  icon: 'check' },
      { id: 'wordsl', label: '单词表',   href: 'words.html',  icon: 'abc' },
      { id: 'books',  label: '阅读书单', href: 'books.html',  icon: 'book' },
      { id: 'essays', label: '作文批改', href: 'essays.html', icon: 'pen', badge: 'essay' }
    ] },
    { group: '题库', items: [
      { id: 'qbank',  label: '题库与出题', href: 'qbank.html',  icon: 'db' },
      { id: 'review', label: '审核队列',   href: 'review.html', icon: 'shield', badge: 'review' }
    ] },
    { group: '学情', items: [
      { id: 'submissions', label: '作答记录',   href: 'submissions.html', icon: 'check2' },
      { id: 'history',     label: '作答历史',   href: 'history.html',     icon: 'clock' },
      { id: 'report',      label: '今日完成报告', href: 'report.html',     icon: 'chart' },
      { id: 'mistakes',    label: '错题本',     href: 'mistakes.html',    icon: 'alert', badge: 'mks' },
      { id: 'all',         label: '全科掌握度', href: 'all.html',         icon: 'layers', soon: '待实现' }
    ] },
    { group: '其它', items: [
      { id: 'ai',       label: 'AI 中枢',  href: 'ai.html',       icon: 'sparkle' },
      { id: 'posts',    label: '记录管理', href: 'posts.html',    icon: 'image' },
      { id: 'settings', label: '设置',     href: 'settings.html', icon: 'settings' }
    ] }
  ];

  /* ---------- 登录态 ---------- */
  var SES_KEY = 'xjadmin-session';
  function session() {
    try { return JSON.parse(localStorage.getItem(SES_KEY) || 'null'); } catch (e) { return null; }
  }
  function setSession(s) { try { localStorage.setItem(SES_KEY, JSON.stringify(s)); } catch (e) {} }
  function logout() {
    try { localStorage.removeItem(SES_KEY); } catch (e) {}
    location.replace('index.html');
  }

  /* ---------- 后端 API ----------
     开发期经 dev 代理（8792 同源），上线后同端口直连，代码不用改。
     返回 Promise<data>；code!==200 时 reject(Error(message))。
     会话凭据在 HttpOnly Cookie，这里不需要任何 token。 */
  /* ---------- API 基地址 ----------
     默认空串 = 同源（正式版 Spring Boot 单端口托管双端）；
     本地静态预览（8792 等）时请求会打到预览服务器自己 → 404 → 各接口静默回落。
     预览联调后端：在任意管理端页面控制台执行
       localStorage.setItem('xjadmin-apibase', 'http://127.0.0.1:9797')
     刷新生效（跨域需后端配 CORS allowCredentials）；后端 Cookie SameSite 需放宽 */
  var API_BASE = '';
  try { API_BASE = (localStorage.getItem('xjadmin-apibase') || '').replace(/\/+$/, ''); } catch (e) {}

  function api(path, opt) {
    opt = opt || {};
    opt.credentials = API_BASE ? 'include' : 'same-origin';
    opt.headers = Object.assign({ 'Content-Type': 'application/json' }, opt.headers || {});
    return fetch(API_BASE + path, opt)
      .then(function (r) { return r.json().catch(function () { return null; }); })
      .then(function (body) {
        if (body && body.code === 200) return body.data;
        throw new Error((body && body.message) || '请求失败，请稍后再试');
      });
  }

  /* ---------- 科目表：GET /admin/subject/list → [{id, subjectName}] ----------
     建档/编辑抽屉打开前取一次并缓存；空表/未登录/网络异常回落本地九科 */
  var SUBJ_CACHE = null;
  function subjList() {
    if (SUBJ_CACHE) return Promise.resolve(SUBJ_CACHE.slice());
    return api('/admin/subject/list').then(function (data) {
      SUBJ_CACHE = (data || []).map(function (s) {
        return s && s.subjectName ? String(s.subjectName) : '';
      }).filter(Boolean);
      return SUBJ_CACHE.slice();
    }).catch(function (err) {
      /* 回落要可见：静默回落九科会让人误以为「没查后端」 */
      console.warn('[admin] /admin/subject/list 获取失败，回落默认九科：',
        (err && err.message) || err,
        API_BASE ? '' : '（当前同源预览，后端在别端口请先设 xjadmin-apibase）');
      return (typeof DB !== 'undefined' && DB.SUBJ_ALL) ? DB.SUBJ_ALL.slice() : [];
    });
  }

  /* ---------- 文件上传：POST multipart/form-data ----------
     与 api() 同一套凭据/基地址；不能复用 api（它会强塞 JSON Content-Type，
     FormData 必须让浏览器自己带 boundary） */
  function upload(path, fd) {
    var opt = { method: 'POST', body: fd, credentials: API_BASE ? 'include' : 'same-origin' };
    return fetch(API_BASE + path, opt)
      .then(function (r) { return r.json().catch(function () { return null; }); })
      .then(function (body) {
        if (body && body.code === 200) return body.data;
        throw new Error((body && body.message) || '上传失败，请稍后再试');
      });
  }

  /* ---------- 书目分类：GET /admin/book_tag/book_tag → [{id, tagName}] ----------
     书籍抽屉「书单标签」下拉的数据源，页内缓存；
     空表/未登录/网络异常回落 [] → 前端下拉显示提示项（books.html 判断） */
  var BTAG_CACHE = null;
  function bookTagList(force) {
    if (BTAG_CACHE && !force) return Promise.resolve(BTAG_CACHE.slice());
    return api('/admin/book_tag/book_tag').then(function (data) {
      BTAG_CACHE = (data || []).map(function (t) {
        return (t && t.tagName) ? { id: t.id, name: String(t.tagName) } : null;
      }).filter(Boolean);
      return BTAG_CACHE.slice();
    }).catch(function (err) {
      console.warn('[admin] /admin/book_tag/book_tag 获取失败，书单标签下拉显示提示项：',
        (err && err.message) || err,
        API_BASE ? '' : '（当前同源预览，后端在别端口请先设 xjadmin-apibase）');
      return [];
    });
  }

  /* ---------- 主题 ---------- */
  var TH_KEY = 'xjadmin-theme';
  function theme(t) {
    if (t) { document.documentElement.setAttribute('data-theme', t); try { localStorage.setItem(TH_KEY, t); } catch (e) {} }
    return document.documentElement.getAttribute('data-theme') || 'light';
  }
  (function initTheme() {
    var t = 'light';
    try { t = localStorage.getItem(TH_KEY) || 'light'; } catch (e) {}
    document.documentElement.setAttribute('data-theme', t);
  })();

  /* ---------- 当前学生（顶栏切换器，影响总览/任务发布等页） ---------- */
  var CUR_KEY = 'xjadmin-current';
  function currentId() {
    var v = null;
    try { v = localStorage.getItem(CUR_KEY); } catch (e) {}
    var list = DB.get('students', []);
    if (v && list.some(function (s) { return s.id === v; })) return v;
    return list.length ? list[0].id : null;
  }
  function setCurrent(id) { try { localStorage.setItem(CUR_KEY, id); } catch (e) {} }
  function currentStudent() {
    var id = currentId();
    return DB.get('students', []).filter(function (s) { return s.id === id; })[0] || null;
  }

  /* ---------- 后端学生真源：GET /admin/user/list ----------
     右上角选择器 / 任务发布对象的 uid 必须是数据库主键，不能用本地缓存的假 id。
     后端连通时以服务端为准（srvPrune 同款）：account/uid 对得上的本地行回填 uid 保留；
     对不上的（seed 假数据 / 只存过本地的）清出列表，整包备份到 DB 键 studentsTrash 可捞回；
     未连通时静默回落本地缓存。 */
  function gradeOf(g) {
    g = +g;
    if (g >= 13 && g <= 18) return ['初一','初一','初二','初二','初三','初三'][g - 13];
    if (g >= 19 && g <= 24) return ['高一','高一','高二','高二','高三','高三'][g - 19];
    if (g >= 1 && g <= 6) return '小学';
    if (g >= 7 && g <= 12) return '初中';
    return '';
  }
  /* 不缓存：每次进页面都查后端，避免管理端改了学生后下拉还是旧的（请求对/数量对/名字不对）。
     未连通时由 boot 的 catch 静默保留本地缓存。 */
  function srvStudents() {
    return api('/admin/user/list').then(function (data) {
      return (data || []).filter(function (s) { return s && s.id != null; }).map(function (s) {
        return {
          id: 'u' + s.id, uid: s.id, account: s.account || '',
          name: s.nickname || s.account || ('学生' + s.id),
          grade: gradeOf(s.grade), state: s.state,
          initial: (s.nickname || s.account || '学').charAt(0), color: 'c1', avatar: '',
          streak: 0, fromSrv: true
        };
      });
    });
  }
  function syncSrvStudents(list) {
    if (list == null) return false;   // 接口没回数据不动本地
    var kept = [], orphans = [];
    (DB.get('students', []) || []).forEach(function (x) {
      var hit = null;
      for (var i = 0; i < list.length; i++) {
        var s = list[i];
        if ((x.uid != null && String(x.uid) === String(s.uid)) ||
            (x.account && s.account && x.account === s.account)) { hit = s; break; }
      }
      if (hit) {
        /* 服务端为真源：昵称/账号/年级一律用服务端覆盖。
           原来只回填 uid/grade、保留本地 name → 管理端改了昵称后下拉还是旧名字（请求对、数量对、显示不对）。
           本地自建的头像/连续打卡等展示字段保留。 */
        x.uid = hit.uid;
        x.name = hit.name;
        x.account = hit.account;
        if (hit.grade) x.grade = hit.grade;
        x.initial = hit.initial;
        x.fromSrv = true;
        kept.push(x);
      } else {
        orphans.push(x);
      }
    });
    /* 服务端有、本地没有对应行的学生补进 */
    list.forEach(function (s) {
      var has = kept.some(function (k) { return String(k.uid) === String(s.uid); });
      if (!has) kept.push(s);
    });
    /* 清掉的假数据先备份（可捞回），再以服务端为准写入 */
    if (orphans.length) {
      DB.set('studentsTrash', (DB.get('studentsTrash', []) || []).concat(orphans));
    }
    DB.set('students', kept);
    /* 当前选中若被清掉，回退到第一个真学生 */
    var cur = null;
    try { cur = localStorage.getItem(CUR_KEY); } catch (e) {}
    if (!kept.some(function (k) { return k.id === cur; })) {
      try {
        if (kept.length) localStorage.setItem(CUR_KEY, kept[0].id);
        else localStorage.removeItem(CUR_KEY);
      } catch (e) {}
    }
    if (orphans.length) {
      toast('已按数据库清理 ' + orphans.length + ' 个本地缓存学生（可在控制台 DB.get("studentsTrash") 捞回）', 'warn');
    }
    return true;
  }

  /* ---------- 待办数量（侧边栏 / 铃铛红点） ---------- */
  function pendingCounts() {
    var q = DB.get('qbank', []).filter(function (x) { return x.status === 'pending'; }).length;
    var e = DB.get('essays', []).reduce(function (n, t) {
      return n + (t.subs || []).filter(function (s) { return s.status === '待复核'; }).length;
    }, 0);
    var r = DB.get('posts', []).filter(function (p) { return p.status === '被举报'; }).length;
    var m = DB.get('mistakes', []).filter(function (x) { return x.status === 'open'; }).length;
    /* 错题不算「待办」——它是孩子的功课，不是家长要处理的，所以不进 total，只在侧边栏亮个数 */
    return { review: q, essay: e, report: r, mks: m, total: q + e + r };
  }

  /* ---------- 外壳渲染 ---------- */
  function shell() {
    var page = document.body.getAttribute('data-page');
    var title = document.body.getAttribute('data-title') || '';
    var sub = document.body.getAttribute('data-sub') || '';
    var ses = session() || { name: '管理员', account: 'admin' };
    var cnt = pendingCounts();
    var cur = currentStudent();

    /* 侧边栏 */
    var sb = document.getElementById('sb');
    if (sb) {
      var html = '<div class="sb-brand">' +
        '<div class="sb-logo">学</div>' +
        '<div><div class="sb-name">学迹</div><div class="sb-role">管理端 · ' + esc(ses.name) + '</div></div>' +
      '</div><nav class="sb-nav">';
      NAV.forEach(function (g) {
        html += '<div class="sb-group">' + g.group + '</div>';
        g.items.forEach(function (it) {
          var n = cnt[it.badge] || 0;
          html += '<a class="sb-item' + (it.id === page ? ' on' : '') + '" href="' + it.href + '">' +
            icon(it.icon) + '<span class="sb-label">' + it.label + '</span>' +
            (it.soon ? '<span class="sb-soon">' + it.soon + '</span>' : '') +
            (n ? '<span class="sb-badge">' + n + '</span>' : '') +
          '</a>';
        });
      });
      html += '</nav><div class="sb-foot">' +
        '<div class="sb-user" id="sb-user">' +
          '<span class="av sm c1">' + esc((ses.name || '管').charAt(0)) + '</span>' +
          '<div class="sb-user-txt"><div class="sb-user-name">' + esc(ses.name) + '</div>' +
          '<div class="sb-user-sub">' + esc(ses.account) + ' · 管理 ' + DB.get('students', []).length + ' 名学生</div></div>' +
          icon('chevR', '') +
        '</div>' +
      '</div>';
      sb.innerHTML = html;
      sb.insertAdjacentHTML('afterend', '<div class="sb-mask" id="sb-mask"></div>');
      var mask = document.getElementById('sb-mask');
      if (mask) mask.addEventListener('click', function () { document.body.classList.remove('sb-open'); });
    }

    /* 顶栏 */
    var tb = document.getElementById('tb');
    if (tb) {
      var students = DB.get('students', []);
      var menu = students.map(function (s) {
        return '<div class="picker-item' + (cur && s.id === cur.id ? ' on' : '') + '" data-sid="' + s.id + '">' +
          avatar(s, 'sm') +
          '<div class="picker-item-txt"><div>' + esc(s.name) + '</div>' +
          '<div class="picker-item-sub">' + (s.fromSrv ? '数据库 · ' : '本地 · ') + esc(s.grade || '') +
          ' · 连续打卡 ' + (s.streak || 0) + ' 天</div></div>' +
          (cur && s.id === cur.id ? icon('check2') : '') +
        '</div>';
      }).join('') || '<div class="picker-item"><span class="muted">还没有学生</span></div>';

      tb.innerHTML =
        '<button class="tb-btn tb-burger" id="tb-burger" aria-label="打开菜单">' + icon('grid') + '</button>' +
        '<div><div class="tb-title">' + esc(title) + '</div>' +
          (sub ? '<div class="tb-sub">' + esc(sub) + '</div>' : '') + '</div>' +
        '<div class="tb-spacer"></div>' +
        '<div class="picker">' +
          '<button class="picker-btn" id="picker-btn">' +
            (cur ? avatar(cur, 'sm') : '') +
            '<span>' + (cur ? esc(cur.name) : '选择学生') + '</span>' + icon('chev') +
          '</button>' +
          '<div class="picker-menu" id="picker-menu" hidden>' + menu +
            '<div class="picker-sep"></div>' +
            '<div class="picker-foot" id="picker-more">' + icon('plus') + ' 新建学生 / 查看全部</div>' +
          '</div>' +
        '</div>' +
        '<button class="tb-btn" id="tb-bell" aria-label="待办">' + icon('bell') +
          (cnt.total ? '<span class="dot">' + cnt.total + '</span>' : '') + '</button>' +
        '<button class="tb-btn" id="tb-theme" aria-label="切换主题">' +
          icon(theme() === 'dark' ? 'sun' : 'moon') + '</button>';

      var burger = document.getElementById('tb-burger');
      if (burger) burger.addEventListener('click', function () { document.body.classList.toggle('sb-open'); });

      var pb = document.getElementById('picker-btn'), pm = document.getElementById('picker-menu');
      pb.addEventListener('click', function (e) { e.stopPropagation(); pm.hidden = !pm.hidden; });
      pm.addEventListener('click', function (e) {
        var it = e.target.closest('.picker-item');
        if (it && it.getAttribute('data-sid')) {
          setCurrent(it.getAttribute('data-sid'));
          location.reload();
          return;
        }
        if (e.target.closest('#picker-more')) location.href = 'students.html';
      });
      document.addEventListener('click', function () { pm.hidden = true; });

      document.getElementById('tb-bell').addEventListener('click', function () {
        location.href = cnt.essay ? 'essays.html' : (cnt.review ? 'review.html' : 'posts.html');
      });
      document.getElementById('tb-theme').addEventListener('click', function () {
        var t = theme() === 'dark' ? 'light' : 'dark';
        theme(t);
        this.innerHTML = icon(t === 'dark' ? 'sun' : 'moon');
      });
    }

    /* 侧边栏底部的账号入口 */
    var su = document.getElementById('sb-user');
    if (su) su.addEventListener('click', function () { location.href = 'settings.html'; });
  }

  /* ---------- 小工具 ---------- */
  function esc(s) {
    return String(s == null ? '' : s)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  /* ---------- 数学串渲染（LaTeX-lite）----------
     题干里允许写 \(6n^3-2n^2\) 或 $…$（也可裸写 x^2 / a_1）。
     mathRaw：去掉公式定界符 + \times 等符号命令转成 ×/÷ 等 —— 存库/摘要用的纯文本；
     mathHTML：在 mathRaw 之上把 (a)/(b) 转竖式分数、^…/​_… 转成 <sup>/<sub> —— 展示题干/选项用；
     mathPlain：把已有的 <sup>/<sub> 标签还原成 ^/_ 再去掉其余标签 —— 单行摘要用。
     够覆盖代数式/口算/分数（竖式）；根号要真排版再上 KaTeX。 */
  function mathRaw(s) {
    return String(s == null ? '' : s)
      .replace(/\\\(([\s\S]+?)\\\)/g, '$1')          /* \( … \) → 内容 */
      .replace(/\\\[([\s\S]+?)\\\]/g, '$1')          /* \[ … \] → 内容 */
      .replace(/\$\$([\s\S]+?)\$\$/g, '$1')          /* $$ … $$ → 内容 */
      .replace(/\$([^$\n]+?)\$/g, '$1')              /* $ … $ → 内容 */
      .replace(/\\times/g, '×').replace(/\\div/g, '÷').replace(/\\pm/g, '±')
      .replace(/\\cdot/g, '·').replace(/\\approx/g, '≈')
      .replace(/\\leq\b/g, '≤').replace(/\\geq\b/g, '≥').replace(/\\neq?\b/g, '≠')
      .replace(/\\frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}/g, '($1)/($2)')
      .replace(/\\left|\\right|\\quad|\\qquad/g, ' ');
  }
  function mathHTML(s) {
    return mathRaw(s)
      /* (a)/(b) → 竖式分数（\frac 存库后即此形态；上下标在包裹后继续由后两条规则处理） */
      .replace(/\(([^()]+)\)\s*\/\s*\(([^()]+)\)/g,
        '<span class="mfrac"><span class="mfrac-n">$1</span><span class="mfrac-d">$2</span></span>')
      .replace(/\^\s*\{([^{}]*)\}/g, '<sup>$1</sup>')
      .replace(/\^\s*(-?[0-9a-zA-Z]+(?:′|'?)*)/g, '<sup>$1</sup>')
      .replace(/_\s*\{([^{}]*)\}/g, '<sub>$1</sub>')
      .replace(/_\s*([0-9a-zA-Z]+)/g, '<sub>$1</sub>');
  }
  function mathPlain(s) {
    return String(s == null ? '' : s)
      .replace(/<sup>([^<]*)<\/sup>/g, '^$1')
      .replace(/<sub>([^<]*)<\/sub>/g, '_$1')
      .replace(/<[^>]+>/g, '');
  }
  /* 头像：孩子在自己端上传过照片就显示照片，否则用首字母色块兜底 */
  function avatar(s, size) {
    if (!s) return '';
    var cls = 'av ' + (size || '') + ' ' + (s.color || 'c1');
    if (s.avatar) {
      return '<span class="' + cls + ' av-photo"><img src="' + esc(s.avatar) + '" alt=""></span>';
    }
    return '<span class="' + cls + '">' + esc(s.initial || (s.name || '学').charAt(0)) + '</span>';
  }
  function toast(msg, kind) {
    var wrap = document.getElementById('toast-wrap');
    if (!wrap) {
      wrap = document.createElement('div');
      wrap.className = 'toast-wrap';
      wrap.id = 'toast-wrap';
      document.body.appendChild(wrap);
    }
    var el = document.createElement('div');
    el.className = 'toast ' + (kind || 'ok');
    el.innerHTML = icon(kind === 'warn' ? 'alert' : 'check2') + '<span>' + esc(msg) + '</span>';
    wrap.appendChild(el);
    setTimeout(function () { el.style.opacity = '0'; el.style.transition = 'opacity .25s'; }, 1900);
    setTimeout(function () { el.remove(); }, 2250);
  }
  function copy(text, okMsg) {
    var done = function () { toast(okMsg || '已复制'); };
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(done, function () { toast('复制失败，请手动选择', 'warn'); });
    } else {
      var ta = document.createElement('textarea');
      ta.value = text; document.body.appendChild(ta); ta.select();
      try { document.execCommand('copy'); done(); } catch (e) { toast('复制失败', 'warn'); }
      ta.remove();
    }
  }

  /* 抽屉：openDrawer({title, body, foot}) */
  function drawer(opt) {
    closeDrawer();
    var mask = document.createElement('div');
    mask.className = 'drawer-mask';
    mask.id = 'drawer-mask';
    var d = document.createElement('div');
    d.className = 'drawer' + (opt.wide ? ' drawer-lg' : '');
    d.id = 'drawer';
    d.innerHTML =
      '<div class="drawer-head"><h3>' + esc(opt.title || '') + '</h3>' +
        '<div class="right"><button class="btn btn-ghost btn-icon" id="drawer-x" aria-label="关闭">' + icon('x') + '</button></div>' +
      '</div>' +
      '<div class="drawer-body">' + (opt.body || '') + '</div>' +
      (opt.foot ? '<div class="drawer-foot">' + opt.foot + '</div>' : '');
    document.body.appendChild(mask);
    document.body.appendChild(d);
    requestAnimationFrame(function () { mask.classList.add('on'); d.classList.add('on'); });
    mask.addEventListener('click', closeDrawer);
    d.querySelector('#drawer-x').addEventListener('click', closeDrawer);
    document.addEventListener('keydown', escClose);
    if (opt.onMount) opt.onMount(d);
    return d;
  }
  function closeDrawer() {
    var m = document.getElementById('drawer-mask'), d = document.getElementById('drawer');
    if (m) m.remove();
    if (d) d.remove();
    document.removeEventListener('keydown', escClose);
  }
  function escClose(e) { if (e.key === 'Escape') { closeDrawer(); closeModal(); } }

  /* 弹层：openModal({title, body, foot, onMount}) */
  function modal(opt) {
    closeModal();
    var mask = document.createElement('div');
    mask.className = 'modal-mask'; mask.id = 'modal-mask';
    var m = document.createElement('div');
    m.className = 'modal'; m.id = 'modal';
    m.innerHTML =
      '<div class="modal-head"><h3>' + esc(opt.title || '') + '</h3>' +
        '<div class="right"><button class="btn btn-ghost btn-icon" id="modal-x" aria-label="关闭">' + icon('x') + '</button></div>' +
      '</div>' +
      '<div class="modal-body">' + (opt.body || '') + '</div>' +
      (opt.foot ? '<div class="modal-foot">' + opt.foot + '</div>' : '');
    document.body.appendChild(mask); document.body.appendChild(m);
    requestAnimationFrame(function () { mask.classList.add('on'); m.classList.add('on'); });
    mask.addEventListener('click', closeModal);
    m.querySelector('#modal-x').addEventListener('click', closeModal);
    document.addEventListener('keydown', escClose);
    if (opt.onMount) opt.onMount(m);
    return m;
  }
  function closeModal() {
    var mask = document.getElementById('modal-mask'), m = document.getElementById('modal');
    if (mask) mask.remove();
    if (m) m.remove();
    document.removeEventListener('keydown', escClose);
  }

  /* 统一确认框 */
  function confirmBox(opt) {
    var okCls = opt.danger ? 'btn-danger' : 'btn-primary';
    modal({
      title: opt.title || '确认操作',
      body: '<p style="font-size:13.5px;line-height:1.7">' + esc(opt.text || '') + '</p>' +
            (opt.note ? '<p class="hint">' + esc(opt.note) + '</p>' : ''),
      foot: '<button class="btn" data-x="no">取消</button>' +
            '<button class="btn ' + okCls + '" data-x="yes">' + esc(opt.ok || '确定') + '</button>',
      onMount: function (m) {
        m.querySelector('[data-x="no"]').addEventListener('click', closeModal);
        m.querySelector('[data-x="yes"]').addEventListener('click', function () {
          closeModal();
          if (opt.onOk) opt.onOk();
        });
      }
    });
  }

  /* 分段选择：<div class="seg" data-seg="difficulty">…</div> */
  function seg(sel, onChange) {
    document.querySelectorAll(sel).forEach(function (box) {
      box.addEventListener('click', function (e) {
        var b = e.target.closest('button');
        if (!b) return;
        box.querySelectorAll('button').forEach(function (x) { x.classList.remove('on'); });
        b.classList.add('on');
        if (onChange) onChange(b.getAttribute('data-val'), b, box);
      });
    });
  }
  function segVal(box) {
    var b = box.querySelector('button.on');
    return b ? b.getAttribute('data-val') : null;
  }

  /* ============================================================
     学生档案表单（「新建学生」与「编辑档案」共用一套）
     字段口径与用户端「编辑资料」一一对应，九科表同结构：
       subjects = [{ name, on(出题), focus(重点), progress, target }]
     用法：
       ADMIN.drawer({ body: ADMIN.stuForm(s), onMount: function (d) {
         var f = ADMIN.stuFormBind(d);      // 绑交互，返回 { read, validate }
         ...
       }})
     ============================================================ */
  var PERM_LABEL2KEY = {};
  Object.keys(DB.PERM_PRESETS).forEach(function (k) { PERM_LABEL2KEY[DB.PERM_PRESETS[k].label] = k; });

  function segBox(id, vals, cur) {
    return '<div class="seg wrap" id="' + id + '">' + vals.map(function (v) {
      return '<button type="button" data-val="' + esc(v) + '"' +
        (v === cur ? ' class="on"' : '') + '>' + esc(v) + '</button>';
    }).join('') + '</div>';
  }
  function fieldSeg(id, label, vals, cur, hint) {
    return '<div class="field"><label>' + label + '</label>' + segBox(id, vals, cur) +
      (hint ? '<div class="hint">' + hint + '</div>' : '') + '</div>';
  }
  function fieldSel(id, label, vals, cur) {
    return '<div class="field"><label>' + label + '</label><select class="sel" id="' + id + '">' +
      vals.map(function (v) {
        return '<option' + (v === cur ? ' selected' : '') + '>' + esc(v) + '</option>';
      }).join('') + '</select></div>';
  }

  /* 功能权限档 = 后端 user 表 user_access 列（0-3，cumulative 累积式）。
     旧演示数据没有 userAccess，按 perm 预设近似回填；编辑保存时两个口径都回传 */
  var ACCESS_LABELS  = ['仅看记录', '记录 + 阅读', '除九科外全部', '全部权限'];   /* 下标即 user_access 值 */
  var ACCESS_BY_PERM = { full: 3, learn: 2, task: 2, readonly: 0 };
  var PERM_BY_ACCESS = { 3: 'full', 2: 'learn', 1: 'readonly', 0: 'readonly' };
  function accessOf(s) {
    if (s && typeof s.userAccess === 'number') return s.userAccess;
    return (s && s.perm && ACCESS_BY_PERM[s.perm.preset]) || 3;
  }

  /* 学生表单（新建 / 编辑共用）：只渲染 UserAddDTO 的 11 个字段（接口 /admin/user/add），
     新建传空对象；编辑传已有学生记录（各控件按档案预填）。
     签名/单元/大考/作息/头像色等不在 DTO 里，等对应接口启用后再扩 */
  function stuFormAdd(s, subList) {
    s = s || {};
    var isEdit = !!s.id;
    /* 编辑预填：grade/term → 编码（1=一年级上 … 24=高三下） */
    var gCode = 1;
    if (isEdit) {
      var gi = DB.STU_GRADES.indexOf(s.grade);
      if (gi < 0) gi = 6;
      gCode = gi * 2 + (s.term === '下学期' ? 2 : 1);
    }
    var edSel = isEdit ? (typeof s.version === 'number' ? s.version : DB.STU_EDITIONS.indexOf(s.edition)) : 0;
    if (edSel < 0 || isNaN(edSel)) edSel = 0;
    var accCur = isEdit ? accessOf(s) : 3;
    /* 科目目标预填：subjects 里开了「出题」的科 + 目标分 */
    var subs = DB.subjOf(s);
    var hitOf = function (n) { var h = null; subs.forEach(function (x) { if (x.name === n) h = x; }); return h; };
    /* 科目行 = 后端科目表（权威集合与顺序）；subjectGoal 里表外的历史科目追加尾部不丢 */
    var rowList = (subList && subList.length) ? subList.slice() : DB.SUBJ_ALL.slice();
    subs.forEach(function (x) {
      if (x && x.name && rowList.indexOf(x.name) < 0) rowList.push(x.name);
    });

    var h = [];
    h.push('<div class="form-grid">');

    /* account */
    h.push('<div class="sf-g"><h4>用户端账号<span class="sf-tip">' +
      (isEdit ? '改了账号，孩子下次要用新账号登录' : '创建成功后弹窗展示账号和初始密码') + '</span></h4>');
    h.push('<div class="field"><label>登录账号</label>' +
      '<input class="inp" id="f-account" autocomplete="off" value="' + esc(s.account || '') +
      '" placeholder="' + (isEdit ? '' : '留空自动生成，如 xj0004') + '">' +
      '<div class="hint">' + (isEdit
        ? '初始密码在详情页「用户端账号」卡查看 / 重置'
        : '建议用孩子名字的拼音；初始密码由后端生成，只在创建成功后展示一次') + '</div></div>');
    h.push('</div>');

    /* nickname / realName / gender */
    h.push('<div class="sf-g"><h4>身份</h4>');
    h.push('<div class="form-grid two">' +
      '<div class="field"><label>昵称<span class="req">*</span></label>' +
        '<input class="inp" id="f-name" maxlength="12" value="' + esc(s.name || '') + '" placeholder="例：小宇"></div>' +
      '<div class="field"><label>真实姓名<span class="req">*</span></label>' +
        '<input class="inp" id="f-real" maxlength="12" value="' + esc(s.realName || '') + '" placeholder="只有家长能看到"></div>' +
      '</div>');
    var g = (s.gender === '男' || s.gender === '女') ? s.gender : '';
    h.push(fieldSeg('f-gender', '性别<span class="req">*</span>', ['男', '女'], g,
      '对应 gender：男=1 女=2'));
    h.push('</div>');

    /* grade / version / dayCount / subjectGoal */
    h.push('<div class="sf-g"><h4>学业</h4>');
    h.push('<div class="form-grid three">' +
      '<div class="field"><label>年级 / 学期<span class="req">*</span></label><select class="sel" id="f-gradeSel">' +
        DB.STU_GRADES.reduce(function (arr, name, gi) {
          arr.push({ v: gi * 2 + 1, t: name + '上学期' });
          arr.push({ v: gi * 2 + 2, t: name + '下学期' });
          return arr;
        }, []).map(function (o) {
          return '<option value="' + o.v + '"' + (o.v === gCode ? ' selected' : '') + '>' + esc(o.t) + '</option>';
        }).join('') + '</select>' +
        '<div class="hint">一年级到高三共 24 档；提交编码 grade：1=一年级上 … 24=高三下</div></div>' +
      '<div class="field"><label>教材版本<span class="req">*</span></label><select class="sel" id="f-edition">' +
        DB.STU_EDITIONS.map(function (v, i) {
          return '<option value="' + i + '"' + (i === edSel ? ' selected' : '') + '>' + esc(v) + '</option>';
        }).join('') + '</select>' +
        '<div class="hint">数学教材版本，前端固定 9 版；提交编码 version 0–8</div></div>' +
      fieldSeg('f-count', '每日题量', DB.STU_COUNTS.map(function (n) { return n + ' 题'; }),
               (s.dailyCount || '10') + ' 题',
               '提交编码 dayCount，默认 10') +
      '</div>');
    h.push('<div class="field"><label>科目目标<span class="req">*</span></label>' +
      '<div class="sg-grid" id="f-goal">' +
        rowList.map(function (n) {
          var hit = hitOf(n);
          var on = isEdit ? !!(hit && hit.on) : ['语文', '数学', '英语'].indexOf(n) >= 0;
          return '<div class="sg-row' + (on ? '' : ' is-off') + '" data-name="' + esc(n) + '">' +
            '<button type="button" class="sg-btn' + (on ? ' on' : '') + '">' + esc(n) + '</button>' +
            '<input class="inp sg-score" type="number" min="0" max="150" inputmode="numeric"' +
              ' placeholder="目标分" value="' + esc(hit ? hit.target : '') + '"' + (on ? '' : ' disabled') + '>' +
          '</div>';
        }).join('') + '</div>' +
      '<div class="hint">勾选要练的科目，可填单科目标分（满分 150）；提交编码 subjectGoal</div></div>');
    h.push('</div>');

    /* school / className / userAccess */
    h.push('<div class="sf-g"><h4>学校与权限</h4>');
    h.push('<div class="form-grid two">' +
      '<div class="field"><label>学校<span class="req">*</span></label><input class="inp" id="f-school" value="' +
        esc(s.school || '') + '" placeholder="如 实验中学"></div>' +
      '<div class="field"><label>班级<span class="req">*</span></label><input class="inp" id="f-cls" value="' +
        esc(s.cls || '') + '" placeholder="如 初三(3)班"></div>' +
      '</div>');
    h.push('<div class="field"><label>功能权限<span class="req">*</span></label><select class="sel" id="f-access">' +
      ACCESS_LABELS.map(function (v, i) {
        return '<option value="' + i + '"' + (i === accCur ? ' selected' : '') + '>' +
          esc(v) + '（user_access ' + i + '）</option>';
      }).join('') + '</select>' +
      '<div class="hint">0=仅看记录 · 1=记录+阅读 · 2=除九科外全部 · 3=全部权限；之后可在详情页细调</div></div>');
    h.push('</div>');

    h.push('</div>');
    return h.join('');
  }

  function stuForm(s, subList) { return stuFormAdd(s || {}, subList); }

  /* 绑交互 + 读数（新建 / 编辑同一套）。selfId 传正在编辑的学生 id：
     编辑时账号必填、查重排除自己。返回 { read(), validate() } */
  function stuFormBind(d, selfId) {
    return stuFormBindAdd(d, selfId);
  }

  /* UserAddDTO 11 字段的绑定与读数 */
  function stuFormBindAdd(d, selfId) {
    ['#f-gender', '#f-count'].forEach(function (sel) { seg(sel); });

    /* 科目目标：点按钮勾/取消，未勾的目标分禁用 */
    var goal = d.querySelector('#f-goal');
    goal.addEventListener('click', function (e) {
      var btn = e.target.closest('.sg-btn');
      if (!btn) return;
      var row = btn.closest('.sg-row');
      var on = !btn.classList.contains('on');
      if (!on && goal.querySelectorAll('.sg-btn.on').length <= 1) {
        toast('至少保留一科，否则每天没有任务可发', 'warn');
        return;
      }
      btn.classList.toggle('on', on);
      row.classList.toggle('is-off', !on);
      row.querySelector('.sg-score').disabled = !on;
      if (!on) row.querySelector('.sg-score').value = '';
    });
    goal.addEventListener('input', function (e) {
      var inp = e.target;
      if (!inp.classList || !inp.classList.contains('sg-score')) return;
      if (String(inp.value).trim() !== '' && DB.cleanScore(inp.value) === '') {
        inp.value = '';
        toast('单科目标分最多 150 分，已清空', 'warn');
      }
    });

    function readGoals() {
      var out = [];
      Array.prototype.forEach.call(d.querySelectorAll('#f-goal .sg-row'), function (row) {
        if (!row.querySelector('.sg-btn').classList.contains('on')) return;
        out.push({
          name: row.getAttribute('data-name'),
          target: DB.cleanScore(row.querySelector('.sg-score').value)
        });
      });
      return out;
    }

    return {
      read: function () {
        var val  = function (id) { var el = d.querySelector('#' + id); return el ? el.value.trim() : ''; };
        var segv = function (id) { var el = d.querySelector('#' + id); return el ? (segVal(el) || '') : ''; };
        /* 年级/学期下拉：value 即后端 grade 编码（1-24，一年级上 → 高三下） */
        var gSel = d.querySelector('#f-gradeSel');
        var g = gSel ? parseInt(gSel.value, 10) : 1;
        if (isNaN(g)) g = 1;
        var edEl = d.querySelector('#f-edition');
        var version = edEl ? parseInt(edEl.value, 10) : 0;
        if (isNaN(version)) version = 0;
        var accEl = d.querySelector('#f-access');
        var userAccess = accEl ? parseInt(accEl.value, 10) : 3;
        if (isNaN(userAccess)) userAccess = 3;
        var goals = readGoals();
        return {
          name:      val('f-name'),
          realName:  val('f-real'),
          account:   val('f-account').toLowerCase(),
          gender:    segv('f-gender'),           /* 男 / 女 / ''（未选） */
          grade:     DB.STU_GRADES[Math.floor((g - 1) / 2)] || '一年级',
          term:      g % 2 ? '上学期' : '下学期',
          version:   version,
          edition:   DB.STU_EDITIONS[version] || '人教版',
          subjects:  DB.subjOf(goals.map(function (x, i) {   /* 本地演示数据用完整九科表 */
                       return { name: x.name, on: true, focus: i === 0, target: x.target };
                     })),
          goalSel:   goals,                      /* 提交 subjectGoal 用：[{name, target}] 仅勾选科 */
          dailyCount: segv('f-count').replace(/[^0-9]/g, '') || '10',
          school:    val('f-school'),
          cls:       val('f-cls'),
          userAccess: userAccess,
          permPreset: PERM_BY_ACCESS[userAccess] || null
        };
      },
      validate: function () {
        var p = this.read();
        if (!p.name) return '请填写昵称，管理端和学生端都靠它认出这个孩子。';
        if (!p.realName) return '请填写真实姓名，建档必填。';
        if (!p.gender) return '请选择性别（男 / 女）。';
        if (!p.goalSel.length) return '请至少勾选一门科目目标。';
        if (selfId && !p.account) return '登录账号不能为空，孩子要靠它登录用户端。';
        if (p.account) {
          var dup = DB.get('students', []).filter(function (x) {
            return x.id !== selfId && String(x.account || '').toLowerCase() === p.account;
          })[0];
          if (dup) return '账号「' + p.account + '」已经被「' + dup.name + '」用了，换一个。';
        }
        if (!p.school) return '请填写学校，建档必填。';
        if (!p.cls) return '请填写班级，建档必填。';
        return '';
      }
    };
  }

  /* 学生详情页「档案」区的 KV 行（页面自己套 .kv 渲染）。
     口径与 UserAddDTO 11 字段一致，不展示 DTO 之外的旧档案字段 */
  function stuRows(s) {
    var acc = accessOf(s);
    var goals = DB.onSubj(s);
    var gi = DB.STU_GRADES.indexOf(s.grade);
    var gCode = gi >= 0 ? gi * 2 + (s.term === '下学期' ? 2 : 1) : null;
    var dash = function (v) { return v ? esc(v) : '<span class="muted">未填写</span>'; };
    return [
      ['昵称', esc(s.name) + (s.realName ? ' <span class="muted">（' + esc(s.realName) + '）</span>' : '')],
      ['性别', esc(s.gender === '男' || s.gender === '女' ? s.gender : '未填写')],
      ['年级 / 学期', esc(s.grade) + ' ' + esc(s.term || '上学期') +
        (gCode ? ' <span class="muted">· grade ' + gCode + '</span>' : '')],
      ['教材版本', esc(s.edition || '人教版') +
        (typeof s.version === 'number' ? ' <span class="muted">· version ' + s.version + '</span>' : '')],
      ['每日题量', esc(String(s.dailyCount || '10')) + ' 题'],
      ['科目目标', goals.length
        ? goals.map(function (x) { return esc(x.name) + ' <b>' + (x.target || '—') + '</b>'; }).join('　') +
          '　<span class="muted">合计 ' + DB.targetSum(s) + ' 分</span>'
        : '<span class="muted">未设置</span>'],
      ['学校 / 班级', (s.school || s.cls)
        ? esc((s.school || '') + (s.school && s.cls ? ' · ' : '') + (s.cls || ''))
        : '<span class="muted">未填写</span>'],
      ['功能权限', '<span class="chip ' + (acc === 3 ? 'ok' : (acc === 0 ? 'warn' : 'brand')) + '">' +
        esc(ACCESS_LABELS[acc]) + '</span> <span class="muted">· user_access ' + acc + '</span>'],
      ['进 prompt 的字段', '<span class="muted">年级、教材版本、科目目标、每日题量 —— 决定出题方向与数量</span>']
    ];
  }

  /* ============================================================
     题目配图（题干 / 材料 / 子题通用一个「图区」）
     - 入图：点「添加图片」选文件（手机端会调起相册/相机）+ Ctrl+V 粘截图
     - 处理：等比压到最长边 1280 · JPEG 0.8（约 120–250KB/张），透明底压白底
     - 落库：交给 DB.imgPut 存成独立键，题目里只留引用 id
     - 正式版：把 imgCompress+imgPut 换成 multipart 上传 → 返回 URL 即可，其余不动
     ============================================================ */
  var IMG_EDGE = 1280, IMG_Q = 0.8, IMG_MAX = 3;
  var curBox = null;                 /* 当前图区焦点，粘贴时插给它 */

  function imgSrc(ref) {
    if (!ref) return '';
    if (/^(data:|blob:|https?:\/)/.test(ref)) return ref;
    if (ref.charAt(0) === '/') return API_BASE ? API_BASE + ref : ref;   /* /media/... 后端媒体地址：预览模式补 apibase */
    return (window.DB && DB.imgGet) ? DB.imgGet(ref) : '';
  }
  function imgRefs(box) { return box.__imgs || (box.__imgs = []); }

  function imgCompress(file, cb) {
    if (!/^image\//.test(file.type)) { cb(''); return; }
    var fr = new FileReader();
    fr.onload = function () {
      var img = new Image();
      img.onload = function () {
        var w = img.naturalWidth || img.width, h = img.naturalHeight || img.height;
        var s = Math.min(1, IMG_EDGE / Math.max(w, h));
        var c = document.createElement('canvas');
        c.width = Math.max(1, Math.round(w * s));
        c.height = Math.max(1, Math.round(h * s));
        var cx = c.getContext('2d');
        cx.fillStyle = '#FFFFFF';                      /* PNG 透明底 → 白底，免截图黑边 */
        cx.fillRect(0, 0, c.width, c.height);
        cx.drawImage(img, 0, 0, c.width, c.height);
        var out = '';
        try { out = c.toDataURL('image/jpeg', IMG_Q); } catch (e) { out = ''; }
        cb(out);
      };
      img.onerror = function () { cb(''); };
      img.src = fr.result;
    };
    fr.onerror = function () { cb(''); };
    fr.readAsDataURL(file);
  }

  function imgHTML(opt) {
    opt = opt || {};
    var max = opt.max || IMG_MAX;
    var up = opt.upload ? ' data-upload="' + esc(opt.upload) + '"' : '';   /* 选中即传：选图后立即 POST 该端点，图区存返回的 URL */
    return '<div class="imgbox"' + up + ' data-imgs data-max="' + max + '">' +
      '<div class="imgbox-top">' +
        '<span class="imgbox-lb">' + icon('image') + esc(opt.label || '配图') + '</span>' +
        '<span class="imgbox-hint">' + esc(opt.hint || '点添加或直接粘截图') + '</span>' +
        '<span class="imgbox-n">0/' + max + '</span>' +
      '</div>' +
      '<div class="imgbox-grid"></div>' +
      '<button type="button" class="imgbox-add">' + icon('plus') + '添加图片</button>' +
    '</div>';
  }

  function imgRender(box) {
    if (!box) return;
    var refs = imgRefs(box), max = +box.getAttribute('data-max') || IMG_MAX;
    var grid = box.querySelector('.imgbox-grid');
    var cnt = box.querySelector('.imgbox-n');
    var add = box.querySelector('.imgbox-add');
    grid.innerHTML = refs.length ? refs.map(function (r, i) {
      var src = imgSrc(r);
      return '<div class="imgcell" data-i="' + i + '">' +
        (src ? '<img src="' + src + '" alt="配图 ' + (i + 1) + '">' : '') +
        '<span class="imgcell-no">' + (i + 1) + '</span>' +
        '<button type="button" class="imgcell-x" title="删除这张">' + icon('x') + '</button>' +
      '</div>';
    }).join('') : '<div class="imgcell-empty">还没有配图</div>';
    if (cnt) cnt.textContent = refs.length + '/' + max;
    if (add) add.style.display = refs.length >= max ? 'none' : '';
    box.classList.toggle('has', refs.length > 0);
  }

  function focusBox(box) {
    if (curBox && curBox !== box) curBox.classList.remove('act');
    curBox = box;
    if (box) box.classList.add('act');
  }

  function imgSet(box, refs) {
    if (!box) return;
    box.__imgs = (refs || []).slice();
    imgRender(box);
  }
  function imgRead(box) { return (box && box.__imgs) ? box.__imgs.slice() : []; }
  /* 按 DOM 顺序收集 root 内所有图区的引用 */
  function imgReadAll(root) {
    return Array.prototype.map.call(root.querySelectorAll('.imgbox[data-imgs]'), imgRead);
  }

  function imgAdd(box, files) {
    var max = +box.getAttribute('data-max') || IMG_MAX;
    var refs = imgRefs(box);
    var room = max - refs.length;
    var imgs = files.filter(function (f) { return /^image\//.test(f.type); });
    if (!imgs.length) return;
    if (room <= 0) { toast('最多 ' + max + ' 张，先删一张再传', 'warn'); return; }
    if (imgs.length > room) { toast('最多 ' + max + ' 张，多出的已忽略', 'warn'); imgs = imgs.slice(0, room); }
    box.classList.add('busy');

    /* 选中即传：图区带 data-upload 端点时，原图 FormData 直接 POST，成功后图区引用 = 返回的 URL（不落本地键） */
    var up = box.getAttribute('data-upload');
    if (up) {
      var leftUp = imgs.length;
      imgs.forEach(function (f) {
        var fd = new FormData();
        fd.append('file', f, f.name || ('img.' + ((f.type || 'image/jpeg').split('/')[1] || 'jpg')));
        upload(up, fd).then(function (url) {
          leftUp--;
          if (url) refs.push(String(url));
          else toast('这张图上传失败（后端返回为空）', 'warn');
          if (leftUp <= 0) { box.classList.remove('busy'); imgRender(box); }
        }, function () {
          leftUp--;
          toast('图片上传失败，请检查后端服务', 'warn');
          if (leftUp <= 0) { box.classList.remove('busy'); imgRender(box); }
        });
      });
      return;
    }

    var left = imgs.length;
    imgs.forEach(function (f) {
      imgCompress(f, function (dataURL) {
        left--;
        if (!dataURL) { toast('有 1 张图片读取失败', 'warn'); }
        else {
          var id = (window.DB && DB.imgPut) ? DB.imgPut(dataURL) : dataURL;
          if (!id) toast('本地存储已满，这张没能存下', 'warn');
          else refs.push(id);
        }
        if (left <= 0) { box.classList.remove('busy'); imgRender(box); }
      });
    });
  }

  function imgPick(box) {
    var input = document.createElement('input');
    input.type = 'file';
    input.accept = 'image/*';
    input.multiple = true;
    input.style.display = 'none';
    document.body.appendChild(input);
    input.addEventListener('change', function () {
      var fs = Array.prototype.slice.call(input.files || []);
      input.remove();
      if (fs.length) { focusBox(box); imgAdd(box, fs); }
    });
    input.click();
  }

  /* 图区事件：全局委托（抽屉里的图区是动态插入的） */
  document.addEventListener('click', function (e) {
    var add = e.target.closest('.imgbox-add');
    if (add) { var b = add.closest('.imgbox'); focusBox(b); imgPick(b); return; }

    var x = e.target.closest('.imgcell-x');
    if (x) {
      var box = x.closest('.imgbox');
      var i = +x.closest('.imgcell').getAttribute('data-i');
      var gone = imgRefs(box).splice(i, 1)[0];
      if (gone && window.DB && DB.imgDel && !/^(data:|blob:|https?:\/|\/)/.test(gone)) DB.imgDel(gone);   /* URL 引用（/media/...）不是本地键，不清 */
      imgRender(box);
      return;
    }

    var big = e.target.closest('.imgcell img');
    if (big) {
      modal({ title: '配图预览', body: '<div class="imgbig"><img src="' + big.getAttribute('src') + '" alt="配图"></div>' });
      return;
    }

    var box2 = e.target.closest('.imgbox');
    if (box2) focusBox(box2);
  });

  /* 粘贴：剪贴板里是图片才接管，纯文字粘贴照常走默认行为 */
  document.addEventListener('paste', function (e) {
    var dt = e.clipboardData || window.clipboardData;
    if (!dt || !dt.items) return;
    var files = [];
    for (var i = 0; i < dt.items.length; i++) {
      var it = dt.items[i];
      if (it.kind === 'file' && /^image\//.test(it.type)) {
        var f = it.getAsFile();
        if (f) files.push(f);
      }
    }
    if (!files.length) return;
    var scope = document.getElementById('drawer') || document.getElementById('modal') || document;
    var boxes = scope.querySelectorAll('.imgbox[data-imgs]');
    if (!boxes.length) return;
    var box = (curBox && scope.contains(curBox)) ? curBox : boxes[0];
    /* 多个图区且没点过：落到第一个并说清楚粘到哪了（T4 材料 + 各子题时避免粘错） */
    if (boxes.length > 1 && !(curBox && scope.contains(curBox))) {
      var lb = box.querySelector('.imgbox-lb');
      toast('已粘到「' + (lb ? lb.textContent.trim() : '配图') + '」，点其它框可切换', 'ok');
    }
    e.preventDefault();
    focusBox(box);
    imgAdd(box, files);
  });

  /* 日期：今天 / N 天前 / 中文日期 */
  function today() { var d = new Date(); return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function dayLabel(off) {
    var d = new Date(); d.setDate(d.getDate() + (off || 0));
    return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()];
  }
  function dateLabel(off) {
    var d = new Date(); d.setDate(d.getDate() + (off || 0));
    return (d.getMonth() + 1) + '月' + d.getDate() + '日';
  }
  function ago(ts) {
    var s = (Date.now() - ts) / 1000;
    if (s < 3600) return Math.max(1, Math.round(s / 60)) + ' 分钟前';
    if (s < 86400) return Math.round(s / 3600) + ' 小时前';
    if (s < 86400 * 30) return Math.round(s / 86400) + ' 天前';
    return dateLabel(Math.round(-s / 86400));
  }

  /* ---------- 启动 ---------- */
  function boot() {
    var page = document.body.getAttribute('data-page');
    if (page === 'auth') return;
    /* ?preview：无头截图/演示用，自动建立会话（不影响正常登录流程） */
    if (!session() && /preview/.test(location.search)) {
      setSession({ account: 'admin', name: '妈妈', role: 'admin', loginAt: Date.now() });
    }
    if (!session()) { location.replace('index.html'); return; }
    shell();
    /* 后端连通：用数据库里的学生刷新选择器与当前 uid；失败/未连通保留本地缓存 */
    srvStudents().then(function (list) {
      if (syncSrvStudents(list)) shell();
    }).catch(function () {});
    var y = document.getElementById('year');
    if (y) y.textContent = new Date().getFullYear();
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
  else boot();

  return {
    icon: icon, esc: esc, math: mathHTML, mathRaw: mathRaw, mathPlain: mathPlain, avatar: avatar, toast: toast, copy: copy,
    drawer: drawer, closeDrawer: closeDrawer, modal: modal, closeModal: closeModal, confirm: confirmBox,
    seg: seg, segVal: segVal, theme: theme, logout: logout, session: session, setSession: setSession, api: api, upload: upload,
    stuForm: stuForm, stuFormBind: stuFormBind, stuRows: stuRows, subjList: subjList, bookTagList: bookTagList,
    accessOf: accessOf, ACCESS_LABELS: ACCESS_LABELS,
    currentId: currentId, setCurrent: setCurrent, currentStudent: currentStudent, srvStudents: srvStudents, pending: pendingCounts,
    imgs: { html: imgHTML, render: imgRender, read: imgRead, readAll: imgReadAll, set: imgSet,
            src: imgSrc, pick: imgPick, add: imgAdd, focus: focusBox, MAX: IMG_MAX, EDGE: IMG_EDGE },
    today: today, dayLabel: dayLabel, dateLabel: dateLabel, ago: ago, NAV: NAV
  };
})();
