package org.example.trai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 服务端判分引擎（学生端题目作答）
 * ============================================================
 * 题型分两类（按 problem_type.type_name 关键词判定，不用数字 id —— 库里题型 id 无 seed、不固定）：
 *   1) 客观题·答案明确：选择 / 填空 / 判断 / 材料题里的选填子题
 *      → 服务端直接比对标准答案，给分精确可复核。
 *   2) 主观题·开放作答：简答 / 问答 / 作文 / 材料里的简答子题
 *      → 先按采分点关键词命中给「原型分」（与前端 qbank.js qGradeShort 同口径），
 *        真正 AI 判分在 gradeSubjective() 里用 // TODO 预留，接 Spring AI 时只替换该方法。
 *
 * 口径与前端 qbank.js 完全一致：
 *   · qNorm    去标点/空白/转小写
 *   · qNumEq   数值等值（20 = 20.0 = 20N）
 *   · 选择     比 option_id，不比选项位置
 *   · 填空     {{n}} 逐空比对，按空均分；mode=numeric/synonym/strict
 *   · 简答     采分点关键词命中；必答点没中 → 整题 0 分
 *
 * 零 Spring 依赖：只用 Jackson 解析 JSON，可在纯 JDK 下单测（见 GraderTest.java）。
 */
public final class AnswerGrader {
    private static final ObjectMapper M = new ObjectMapper();
    private AnswerGrader() {}

    /* ---------- 归一化（同 qbank.js qNorm） ---------- */
    static String norm(String s) {
        if (s == null) return "";
        String t = s.replace('\u3000', ' ');
        return t.replaceAll("[，。；：、,.;:!?！？\"'“”‘’（）()【】\\[\\]《》\\s]", "")
                .toLowerCase(Locale.ROOT);
    }

    /* 数值等值：抽数字部分比（20 = 20.0 = 20N = ２０） */
    static boolean numEq(String a, String b) {
        Double x = numOf(a), y = numOf(b);
        return x != null && y != null && Math.abs(x - y) < 1e-6;
    }
    private static Double numOf(String s) {
        if (s == null) return null;
        /* 全角数字先转半角 */
        String t = s.replaceAll("[０-９]", "0").replaceAll("[．]", ".");
        t = t.replaceAll("[^0-9.\\-]", "");
        if (t.isEmpty() || t.equals("-") || t.equals(".")) return null;
        try { return Double.valueOf(t); } catch (NumberFormatException e) { return null; }
    }

    /* ---------- 题型分类（按名称关键词；与管理端 TYPE_KW /选/ /填/ 同口径，单字匹配防"多选题"漏判） ---------- */
    /** true = 客观题（答案明确，服务端直接比对）；false = 主观题（开放作答，走 AI） */
    public static boolean isObjective(String typeName) {
        String s = String.valueOf(typeName == null ? "" : typeName);
        return s.matches(".*(选|判断|填|choice|fill|blank).*");
    }
    public static boolean isMaterial(String typeName) {
        String s = String.valueOf(typeName == null ? "" : typeName);
        return s.matches(".*(材料|综合|阅读|material).*");
    }

    /* ---------- 判分结果 ---------- */
    public static class Result {
        public boolean ok;
        public double score;
        public double max;
        public String mode;          /* objective | rubric | ai */
        public List<Map<String, Object>> marks;   /* 填空逐空明细 */
        public List<String> hits;               /* 简答命中的采分点 */
        public List<String> miss;               /* 简答未命中的采分点 */
        public boolean requiredMiss;            /* 必答点缺失 */
        public boolean answered;
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ok", ok); m.put("score", score); m.put("max", max); m.put("mode", mode);
            if (marks != null) m.put("marks", marks);
            if (hits != null) m.put("hits", hits);
            if (miss != null) m.put("miss", miss);
            m.put("requiredMiss", requiredMiss); m.put("answered", answered);
            return m;
        }
    }

    /* ---------- 统一入口 ----------
     * @param typeName     题型名（problemType.type_name）
     * @param answerStr    标准答案原文（选择=JSON数组/逗号串；填空={{1}} A {{2}} B；简答可空）
     * @param scorePoints  采分点 JSON（简答用）
     * @param fullScore    该题满分
     * @param ans          学生作答（choice=List；fill=Map；short=String）
     */
    public static Result grade(String typeName, String answerStr, String scorePoints,
                               double fullScore, Object ans) {
        String t = String.valueOf(typeName == null ? "" : typeName);
        /* 与 isObjective 同口径（单字「选/填」，防"多选题/选填"漏判） */
        if (t.matches(".*(选|判断|choice).*")) return gradeChoice(answerStr, fullScore, ans);
        if (t.matches(".*(填|fill|blank).*")) return gradeFill(answerStr, fullScore, ans);
        /* 简答 / 问答 / 作文 / 未识别 → 主观题 */
        return gradeSubjective(scorePoints, fullScore, ans);
    }

    /* ---------- 客观题·选择：比 option_id，不比位置 ---------- */
    private static Result gradeChoice(String answerStr, double fullScore, Object ans) {
        Result r = new Result();
        r.mode = "objective"; r.max = fullScore;
        Set<String> right = idSet(answerStr);
        Set<String> picked = idSet(ans);
        r.answered = !picked.isEmpty();
        r.ok = r.answered && picked.equals(right);
        r.score = r.ok ? fullScore : 0;
        return r;
    }

    /* 答案 → id 集合：兼容 JSON 数组 ["o1","A"] / 逗号串 "o1,A" / 单值 "A" */
    private static Set<String> idSet(Object v) {
        Set<String> out = new LinkedHashSet<>();
        if (v == null) return out;
        if (v instanceof Collection<?> c) {
            for (Object o : c) if (o != null) out.add(String.valueOf(o).trim());
            return out;
        }
        String s = String.valueOf(v).trim();
        if (s.startsWith("[")) {
            try {
                List<?> l = M.readValue(s, new TypeReference<List<?>>() {});
                for (Object o : l) if (o != null) out.add(String.valueOf(o).trim());
                return out;
            } catch (Exception ignore) { /* 坏 JSON 落到逗号串解析 */ }
        }
        for (String p : s.split("[,，\\s]+")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    /* ---------- 客观题·填空：{{n}} 逐空比对，按空均分 ---------- */
    private static Result gradeFill(String answerStr, double fullScore, Object ans) {
        Result r = new Result();
        r.mode = "objective"; r.max = fullScore;
        r.marks = new ArrayList<>();
        /* 标准答案 "{{1}} 答案A {{2}} 答案B" → 空号 → 可接受答案 */
        Map<Integer, List<String>> accept = parseBlanks(answerStr);
        Map<String, Object> given = new HashMap<>();
        if (ans instanceof Map<?, ?> map) {
            map.forEach((k, v) -> given.put(String.valueOf(k), v));
        } else if (ans != null) {
            given.put("1", ans);   /* 单空直接给文本 */
        }
        int n = Math.max(1, accept.size());
        double per = fullScore / n;
        double sum = 0;
        boolean anyAnswered = false, allOk = !accept.isEmpty();
        for (Map.Entry<Integer, List<String>> e : accept.entrySet()) {
            String key = String.valueOf(e.getKey());
            String val = given.get(key) == null ? "" : String.valueOf(given.get(key));
            boolean hit = blankOk(val, e.getValue());
            if (hit) sum += per; else allOk = false;
            if (!norm(val).isEmpty()) anyAnswered = true;
            Map<String, Object> mark = new LinkedHashMap<>();
            mark.put("n", e.getKey()); mark.put("ok", hit); mark.put("val", val);
            mark.put("need", e.getValue().isEmpty() ? "" : e.getValue().get(0));
            r.marks.add(mark);
        }
        r.answered = anyAnswered;
        r.ok = allOk && anyAnswered;
        r.score = anyAnswered ? round1(sum) : 0;
        return r;
    }

    /* 解析 {{1}} xxx {{2}} yyy → {1:[xxx],2:[yyy]} */
    static Map<Integer, List<String>> parseBlanks(String s) {
        Map<Integer, List<String>> out = new LinkedHashMap<>();
        if (s == null) return out;
        Matcher m = Pattern.compile("\\{\\{(\\d+)\\}\\}\\s*([^{}]+)").matcher(s);
        while (m.find()) {
            int n;
            try { n = Integer.parseInt(m.group(1)); } catch (NumberFormatException ex) { continue; }
            String[] opts = m.group(2).trim().split("[/／|]");
            List<String> vals = new ArrayList<>();
            for (String o : opts) if (!o.trim().isEmpty()) vals.add(o.trim());
            out.put(n, vals);
        }
        /* 没 {{n}} 但有纯文本答案 → 当第 1 空 */
        if (out.isEmpty() && !norm(s).isEmpty()) out.put(1, Collections.singletonList(s.trim()));
        return out;
    }

    /* 单空是否算对（answer 文本可用 "num:" / "syn:" 前缀声明模式，无前缀默认 strict + 数值兜底：
       严格比对不等、但两边都能提取出数字且相等 → 算对（20 = 20.0 = 20N），文字答案不受影响） */
    private static boolean blankOk(String val, List<String> accepts) {
        String nv = norm(val);
        if (nv.isEmpty()) return false;
        for (String a : accepts) {
            String mode = "strict", cand = a;
            if (a.startsWith("num:")) { mode = "numeric"; cand = a.substring(4); }
            else if (a.startsWith("syn:")) { mode = "synonym"; cand = a.substring(4); }
            String na = norm(cand);
            if ("numeric".equals(mode)) { if (numEq(val, cand)) return true; }
            else if ("synonym".equals(mode)) {
                if (na.equals(nv) || (!na.isEmpty() && (nv.contains(na) || na.contains(nv)))) return true;
            } else {
                if (na.equals(nv)) return true;
                if (numEq(val, cand)) return true;   /* 数值兜底：mode 未声明时也不误伤 20N=20 */
            }
        }
        return false;
    }

    /* ---------- 主观题：采分点关键词命中 ----------
     * TODO(AI): 接 Spring AI 时在下方 aiJudge() 里调用大模型判分，
     *           返回 {score, hits, miss, comment} 后合并进 Result；
     *           现在先用关键词命中给「原型分」，保证链路可跑、可测、可回退。 */
    private static Result gradeSubjective(String scorePoints, double fullScore, Object ans) {
        Result r = new Result();
        r.mode = "rubric"; r.max = fullScore;
        r.hits = new ArrayList<>(); r.miss = new ArrayList<>();
        String text = ans == null ? "" : String.valueOf(ans);
        String nt = norm(text);
        r.answered = !nt.isEmpty();
        List<Map<String, Object>> points = parsePoints(scorePoints);
        double sum = 0;
        boolean requiredMiss = false;
        for (Map<String, Object> p : points) {
            Object keysObj = p.get("keys");
            List<String> keys = new ArrayList<>();
            if (keysObj instanceof Collection<?> c) {
                for (Object k : c) if (k != null) keys.add(String.valueOf(k));
            } else if (keysObj != null) {
                String ks = String.valueOf(keysObj);
                if (ks.startsWith("[")) {
                    try {
                        List<?> l = M.readValue(ks, new TypeReference<List<?>>() {});
                        for (Object o : l) if (o != null) keys.add(String.valueOf(o));
                    } catch (Exception ignore) {}
                }
            }
            boolean hit;
            if (!keys.isEmpty()) {
                hit = false;
                for (String k : keys) if (!norm(k).isEmpty() && nt.contains(norm(k))) { hit = true; break; }
            } else {
                /* 无关键词的采分点（如「语言条理清楚」）：按作答字数给分的原型替身 */
                hit = nt.length() >= 20;
            }
            double ps = p.get("score") == null ? 0 : ((Number) p.get("score")).doubleValue();
            boolean required = Boolean.TRUE.equals(p.get("required"));
            if (hit) { sum += ps; r.hits.add(String.valueOf(p.get("point") == null ? (p.get("label") == null ? "" : p.get("label")) : p.get("point"))); }
            else { r.miss.add(String.valueOf(p.get("point") == null ? (p.get("label") == null ? "" : p.get("label")) : p.get("point"))); if (required) requiredMiss = true; }
        }
        if (points.isEmpty()) {
            /* 没有采分点 → 主观题无法客观判：留 0 分等 AI（见 TODO），不误给满分 */
            sum = 0;
        }
        r.requiredMiss = requiredMiss;
        /* 采分点总分可能超过题目满分（采分点配置失误）→ clamp 封顶 */
        r.score = !r.answered || requiredMiss ? 0 : Math.min(round1(sum), fullScore);
        r.ok = r.answered && !requiredMiss && fullScore > 0 && r.score >= fullScore * 0.6;
        /* TODO(AI): r = aiJudge(text, points, fullScore, r);  // 接 Spring AI 后替换本行 */
        return r;
    }

    /* TODO(AI): 主观题 AI 判分接口（Spring AI）
     * 入参：学生作答 text、采分点 points、满分 fullScore
     * 出参：合并判分结果 Result（score/hits/miss/comment）
     * 接入步骤：
     *   1) 注入 AiClient（Spring AI ChatClient），prompt 里带采分点 + 学生作答；
     *   2) 解析模型返回的 JSON {score, hitPoints:[], comment}；
     *   3) 用 hitPoints 覆盖 r.hits/r.miss，score 写回 r.score，comment 写 ai_comment；
     *   4) 失败回退：保留下面的关键词命中分，不阻塞提交。
     * 预留方法签名：
     * private static Result aiJudge(String text, List<Map<String,Object>> points, double fullScore, Result fallback) {
     *     // TODO: call Spring AI ChatClient, merge into fallback
     *     return fallback;
     * } */

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parsePoints(String scorePoints) {
        if (scorePoints == null || scorePoints.isBlank()) return new ArrayList<>();
        try {
            Object v = M.readValue(scorePoints, Object.class);
            if (v instanceof List<?> l) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Object o : l) if (o instanceof Map<?, ?> mm) out.add((Map<String, Object>) mm);
                return out;
            }
        } catch (Exception ignore) {}
        return new ArrayList<>();
    }

    private static double round1(double x) { return Math.round(x * 10) / 10.0; }
}
