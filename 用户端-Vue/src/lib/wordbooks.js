/* ============================================================
   每日单词 · 词书数据 + 艾宾浩斯排程（用户端原型）
   ------------------------------------------------------------
   口径对齐正式版四表（words / vocab / word_study / word_plan）：
   · 词书 = vocab，词 = words（word 唯一）
   · 进度 = word_study：stage/streak/wrong/next（滚动日期）/done
   · 今日词单 = word_plan：到期复习（next<=今天）+ 新词补足 perDay
   · gap = [1,2,4,7,15,30]，答对 stage+1，答错退 2 阶，stage6 → done
   · 新词闸门：到期复习 ≥ perDay×3 时今天不发新词（先消化复习）
   正式版：排程移到服务端（新词闸门在服务端逻辑），本地引擎只做
   原型演示；接口替换点全部集中在本文件。
   存储键：xj-word-book（当前词书）/ xj-word-study（学习进度，按书分桶）
   ============================================================ */

export const PER_DAY = 8;             /* 每日新词目标（原型固定；正式版学生在设置里调） */
const GAP = [1, 2, 4, 7, 15, 30];     /* 艾宾浩斯间隔天数，下标 = stage */
const STAGE_DONE = 6;                 /* stage 到 6 视为掌握，退出排程 */

/* ---------- 内置演示词书（正式版从后端词书接口拉取） ---------- */
export const WORD_BOOKS = [
  {
    id: 'vb-1',
    name: '初一上 · Starter 必备词',
    words: [
      { word: 'pen',       phon: '/pen/',            mean: 'n. 钢笔',                     eg: 'This is my new pen.',            egCn: '这是我的新钢笔。' },
      { word: 'ruler',     phon: '/ˈruːlə/',         mean: 'n. 尺子',                     eg: 'Can I borrow your ruler?',       egCn: '我能借下你的尺子吗？' },
      { word: 'map',       phon: '/mæp/',            mean: 'n. 地图',                     eg: 'Look at the map of China.',      egCn: '看这张中国地图。' },
      { word: 'quilt',     phon: '/kwɪlt/',          mean: 'n. 被子',                     eg: 'The quilt is on the bed.',       egCn: '被子在床上。' },
      { word: 'orange',    phon: '/ˈɒrɪndʒ/',        mean: 'n. 橙子；橙色',               eg: 'An orange a day keeps doctors away.', egCn: '一天一个橙子身体好。' },
      { word: 'jacket',    phon: '/ˈdʒækɪt/',        mean: 'n. 夹克衫',                   eg: 'Your jacket is very cool.',      egCn: '你的夹克真酷。' },
      { word: 'evening',   phon: '/ˈiːvnɪŋ/',        mean: 'n. 晚上',                     eg: 'Good evening, everyone.',        egCn: '大家晚上好。' },
      { word: 'family',    phon: '/ˈfæməli/',        mean: 'n. 家庭；家人',               eg: 'I love my family.',              egCn: '我爱我的家人。' },
      { word: 'cousin',    phon: '/ˈkʌzn/',          mean: 'n. 表（堂）兄弟姊妹',         eg: 'My cousin lives in Beijing.',    egCn: '我表哥住在北京。' },
      { word: 'library',   phon: '/ˈlaɪbrəri/',      mean: 'n. 图书馆',                   eg: 'We read books in the library.',  egCn: '我们在图书馆看书。' },
      { word: 'hospital',  phon: '/ˈhɒspɪtl/',       mean: 'n. 医院',                     eg: 'The hospital is near the park.', egCn: '医院在公园附近。' },
      { word: 'delicious', phon: '/dɪˈlɪʃəs/',       mean: 'adj. 美味的',                 eg: 'The noodles are delicious.',     egCn: '这面条很好吃。' },
      { word: 'expensive', phon: '/ɪkˈspensɪv/',     mean: 'adj. 昂贵的',                 eg: 'The bag is too expensive.',      egCn: '这个包太贵了。' },
      { word: 'favorite',  phon: '/ˈfeɪvərɪt/',      mean: 'adj. 最喜爱的',               eg: 'Blue is my favorite color.',     egCn: '蓝色是我最喜欢的颜色。' },
      { word: 'weekend',   phon: '/ˌwiːkˈend/',      mean: 'n. 周末',                     eg: 'I play football at weekends.',   egCn: '我周末踢足球。' },
      { word: 'birthday',  phon: '/ˈbɜːθdeɪ/',       mean: 'n. 生日',                     eg: 'Happy birthday to you!',         egCn: '祝你生日快乐！' }
    ]
  },
  {
    id: 'vb-2',
    name: '初二上 · Unit 1-2 高频词',
    words: [
      { word: 'abandon',   phon: '/əˈbændən/',       mean: 'v. 放弃；抛弃',               eg: 'He abandoned his car in the snow.', egCn: '他把车丢在雪地里不管了。' },
      { word: 'absorb',    phon: '/əbˈzɔːb/',        mean: 'v. 吸收；使专心',             eg: 'Plants absorb water through roots.', egCn: '植物通过根吸收水分。' },
      { word: 'academic',  phon: '/ˌækəˈdemɪk/',     mean: 'adj. 学业的；学术的',         eg: 'Her academic record is amazing.',   egCn: '她的学业成绩非常出色。' },
      { word: 'accent',    phon: '/ˈæksent/',        mean: 'n. 口音',                     eg: 'He speaks with a southern accent.', egCn: '他说话带南方口音。' },
      { word: 'achieve',   phon: '/əˈtʃiːv/',        mean: 'v. 达到；实现',               eg: 'You can achieve your goal.',        egCn: '你能实现自己的目标。' },
      { word: 'adapt',     phon: '/əˈdæpt/',         mean: 'v. 适应；改编',               eg: 'She adapted quickly to city life.', egCn: '她很快适应了城市生活。' },
      { word: 'benefit',   phon: '/ˈbenɪfɪt/',       mean: 'n./v. 好处；有益于',          eg: 'Exercise benefits our health.',     egCn: '锻炼有益健康。' },
      { word: 'certain',   phon: '/ˈsɜːtn/',         mean: 'adj. 确定的；某一',           eg: 'I am certain of the answer.',       egCn: '我确定这个答案。' },
      { word: 'compare',   phon: '/kəmˈpeə/',        mean: 'v. 比较',                     eg: 'Compare the two pictures.',         egCn: '比较这两幅图。' },
      { word: 'decision',  phon: '/dɪˈsɪʒn/',        mean: 'n. 决定',                     eg: 'It is a wise decision.',            egCn: '这是个明智的决定。' },
      { word: 'efficient', phon: '/ɪˈfɪʃnt/',        mean: 'adj. 高效的',                 eg: 'She is an efficient worker.',       egCn: '她是个高效的员工。' },
      { word: 'environment', phon: '/ɪnˈvaɪrənmənt/', mean: 'n. 环境',                    eg: 'We should protect the environment.', egCn: '我们应该保护环境。' },
      { word: 'graduate',  phon: '/ˈɡrædʒueɪt/',     mean: 'v. 毕业 n. 毕业生',           eg: 'He graduated from Peking University.', egCn: '他毕业于北京大学。' },
      { word: 'improve',   phon: '/ɪmˈpruːv/',       mean: 'v. 改善；提高',               eg: 'Reading improves your writing.',    egCn: '阅读能提高写作。' },
      { word: 'influence', phon: '/ˈɪnfluəns/',      mean: 'n./v. 影响',                  eg: 'Parents influence kids deeply.',    egCn: '父母对孩子影响很深。' },
      { word: 'possible',  phon: '/ˈpɒsəbl/',        mean: 'adj. 可能的',                 eg: 'It is possible to finish today.',   egCn: '今天完成是可能的。' }
    ]
  }
];

/* ---------- 日期工具 ---------- */
export function ymd(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0');
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
}

function shiftDate(days) {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return ymd(d);
}

/* ---------- 进度存取（word_study 原型：按书分桶） ---------- */
const STUDY_KEY = 'xj-word-study';

function allStudy() {
  try {
    const v = JSON.parse(localStorage.getItem(STUDY_KEY) || '{}');
    return (v && typeof v === 'object') ? v : {};
  } catch (e) { return {}; }
}

function saveStudy(all) {
  try { localStorage.setItem(STUDY_KEY, JSON.stringify(all)); } catch (e) { /* 存储满不影响学习 */ }
}

function studyOf(bookId) { return allStudy()[bookId] || {}; }

/* ---------- 今日词单（word_plan 原型） ---------- */
/**
 * 返回 { due, fresh, blocked, doneN, total }
 * due：到期的复习词（带 stage）；fresh：今天要学的新词；
 * blocked：复习太多触发了新词闸门；doneN/total：本书已掌握/总词数
 */
export function todayPlan(book, perDay = PER_DAY) {
  const st = studyOf(book.id);
  const today = ymd();
  const due = [];
  const fresh = [];
  let doneN = 0;

  book.words.forEach((w) => {
    const s = st[w.word];
    if (!s) { fresh.push(w); return; }
    if (s.done) { doneN++; return; }
    if (s.next <= today) due.push({ ...w, stage: s.stage, wrong: s.wrong || 0 });
  });

  /* 新词闸门：到期复习 ≥ perDay×3 → 今天不发新词 */
  const blocked = due.length >= perDay * 3 && fresh.length > 0;
  const freshN = blocked ? 0 : Math.max(0, Math.min(fresh.length, perDay - due.length));

  /* 主动录入：今天手动加的词必须出现在词单里（排在自动新词前面，不受闸门限制）。
     已在 due/自动 fresh 里的不重复；学完(done)的手动词也不再出现 */
  const seen = new Set([...due, ...fresh.slice(0, freshN)].map((w) => String(w.word).toLowerCase()));
  const manual = customOf(book.id)
    .filter((w) => w.addDate === today && !st[w.word]?.done)
    .filter((w) => !seen.has(String(w.word).toLowerCase()))
    .map((w) => ({ ...w, manual: true }));

  return {
    due: due.slice(0, perDay),
    fresh: [...manual, ...fresh.slice(0, freshN)],
    blocked,
    doneN,
    total: book.words.length
  };
}

/** 今日词单 → 卡片列表（复习在前、新词在后，各带 tag） */
export function planCards(plan) {
  return [
    ...plan.due.map((w) => ({ ...w, tag: 'rev' })),
    ...plan.fresh.map((w) => ({ ...w, tag: 'new' }))
  ];
}

/* ---------- 打分（word_study 滚动） ---------- */
/** ok=答对：stage+1；答错：退 2 阶并记 wrong；stage 到 6 → done 退出排程 */
export function gradeWord(bookId, word, ok) {
  const all = allStudy();
  const st = all[bookId] || (all[bookId] = {});
  const s = st[word] || { stage: 0, wrong: 0 };
  if (ok) s.stage += 1;
  else { s.stage = Math.max(0, s.stage - 2); s.wrong = (s.wrong || 0) + 1; }
  if (s.stage >= STAGE_DONE) {
    s.done = true;
  } else {
    s.next = shiftDate(GAP[Math.min(s.stage, GAP.length - 1)]);
  }
  st[word] = s;
  saveStudy(all);
  return s;
}

/* ---------- 当前词书（xj-word-book） ---------- */
const BOOK_KEY = 'xj-word-book';

export function currentBookId() {
  return localStorage.getItem(BOOK_KEY) || '';
}

export function setCurrentBook(id) {
  try {
    if (id) localStorage.setItem(BOOK_KEY, id);
    else localStorage.removeItem(BOOK_KEY);
  } catch (e) { /* 忽略 */ }
}

/* ---------- 主动录入（xj-word-custom：手动加进今天背诵的词，按书分桶） ----------
   与排程引擎解耦：录入的词当天必须出现在词单里（不受新词闸门限制），
   学习进度照走 word_study（按 word 字符串滚动）。正式版换 POST /user/word/custom。 */
const CUSTOM_KEY = 'xj-word-custom';

function allCustom() {
  try {
    const v = JSON.parse(localStorage.getItem(CUSTOM_KEY) || '{}');
    return (v && typeof v === 'object') ? v : {};
  } catch (e) { return {}; }
}

export function customOf(bookId) {
  const v = allCustom()[bookId];
  return Array.isArray(v) ? v : [];
}

function saveCustom(all) {
  try { localStorage.setItem(CUSTOM_KEY, JSON.stringify(all)); } catch (e) { /* 存储满不影响学习 */ }
}

/**
 * 手动加一个词到指定词书（当天生效）。
 * 返回 { ok, err }：word 必填；同书内按 word 不区分大小写去重（与 words 表 uk_word 同口径）。
 */
export function addCustomWord(bookId, w) {
  if (!bookId || !w || !String(w.word || '').trim()) return { ok: false, err: '请填写单词' };
  const word = String(w.word).trim();
  const key = word.toLowerCase();
  const all = allCustom();
  const list = Array.isArray(all[bookId]) ? all[bookId] : [];
  if (list.some((x) => String(x.word || '').toLowerCase() === key)) return { ok: false, err: '「' + word + '」已经在本书里了' };
  list.push({
    word,
    phon: String(w.phon || '').trim(),
    mean: String(w.mean || '').trim() || '（未填释义）',
    eg: String(w.eg || '').trim(),
    egCn: String(w.egCn || '').trim(),
    addDate: ymd()
  });
  all[bookId] = list;
  saveCustom(all);
  return { ok: true };
}

/** 从本书删掉一个手动录入的词（只在还是录入词时允许；词书内置词删不了） */
export function removeCustomWord(bookId, word) {
  const all = allCustom();
  const list = Array.isArray(all[bookId]) ? all[bookId] : [];
  const next = list.filter((x) => x.word !== word);
  const hit = next.length !== list.length;
  all[bookId] = next;
  saveCustom(all);
  return hit;
}

/** 这个词是否是手动录入的（卡片上标「手动添加」，可删除） */
export function isCustomWord(bookId, word) {
  const key = String(word || '').toLowerCase();
  return customOf(bookId).some((x) => String(x.word || '').toLowerCase() === key);
}
