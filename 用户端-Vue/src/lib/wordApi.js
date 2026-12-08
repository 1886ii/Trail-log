/* ============================================================
   单词默写检测 · 用户端 API 层
   ------------------------------------------------------------
   · POST /user/word/check   服务端核对拼写（词必须在当日任务快照里）
   返回 { ok, correct, answer }：
     ok=false  → 断网/接口异常，调用方回落本地比对
     correct   → 服务端判定拼写是否正确
     answer    → 正确拼写（服务端回带，便于展示）
   ============================================================ */

function good(body) { return !!(body && body.code === 200); }

async function req(path, opt) {
  try {
    const res = await fetch(path, Object.assign({ credentials: 'same-origin' }, opt || {}));
    return await res.json().catch(() => null);
  } catch (e) { return null; }
}

/* 服务端检测单词拼写（词必须在当日任务快照里，否则 correct=false）。
   taskId 可空（后端默认查当天任务）。断网/异常 → ok:false 由组件回落本地比对。 */
export async function checkWord(word, input, taskId) {
  const body = await req('/user/word/check', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ word: String(word || ''), input: String(input || ''), taskId: taskId == null ? null : +taskId })
  });
  if (!good(body) || !body.data || typeof body.data.correct !== 'boolean') {
    return { ok: false, correct: false, answer: '' };
  }
  return { ok: true, correct: body.data.correct, answer: String(body.data.answer || '') };
}
