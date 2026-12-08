package org.example.trai.service;

import jakarta.annotation.Resource;
import org.example.trai.entity.DTO.EssayPublishDTO;
import org.example.trai.entity.DTO.EssayReviewDTO;
import org.example.trai.entity.DTO.EssaySubmitDTO;
import org.example.trai.entity.PO.EssayPO;
import org.example.trai.entity.PO.ProblemPO;
import org.example.trai.entity.PO.ProblemRecordPO;
import org.example.trai.entity.PO.SubjectPO;
import org.example.trai.entity.VO.AdminEssayVO;
import org.example.trai.entity.VO.EssayDetailVO;
import org.example.trai.entity.VO.EssayTaskVO;
import org.example.trai.mapper.EssayMapper;
import org.example.trai.mapper.ProblemMapper;
import org.example.trai.mapper.ProblemRecordMapper;
import org.example.trai.mapper.SubjectMapper;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EssayService {
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String MIDNIGHT = " 00:00:00";

    @Resource private EssayMapper essayMapper;
    @Resource private ProblemMapper problemMapper;
    @Resource private ProblemRecordMapper problemRecordMapper;
    @Resource private SubjectMapper subjectMapper;
    @Resource private ObjectMapper objectMapper;   // Jackson 3：tools.jackson.databind.ObjectMapper

    /* ============================ 学生端 ============================ */

    /** 我的作文任务列表：essay 全表（小数据）→ problem 批量 → subject 全表 → record 按用户一次拉取，Java 组装无 join */
    public List<EssayTaskVO> myTasks(Long userId) {
        // 到点自动结束：先把已过期的进行中任务惰性落库为已结束，再读，保证列表状态与库一致
        essayMapper.closeExpired(LocalDateTime.now());
        List<EssayPO> essays = essayMapper.queryActive();
        if (essays.isEmpty()) return List.of();

        List<Long> problemIds = essays.stream().map(EssayPO::getProblemId).filter(Objects::nonNull).distinct().toList();
        Map<Long, ProblemPO> problemMap = problemIds.isEmpty() ? Map.of()
                : problemMapper.queryByIds(problemIds).stream()
                    .collect(Collectors.toMap(ProblemPO::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> subjectName = subjectMapper.queryAll().stream()
                .filter(s -> s.getId() != null)
                .collect(Collectors.toMap(SubjectPO::getId, SubjectPO::getSubjectName, (a, b) -> a));

        // 每个学生所有记录一次拉回，按 problemId 分组（组内已按时间倒序，第一条即最新）
        Map<Long, ProblemRecordPO> latestByProblem = new HashMap<>();
        for (ProblemRecordPO r : problemRecordMapper.queryByUser(userId)) {
            latestByProblem.putIfAbsent(r.getProblemId(), r);
        }

        List<EssayTaskVO> out = new ArrayList<>();
        for (EssayPO e : essays) {
            if (!visibleTo(e, userId)) continue;             // user_ids 快照在 Java 端过滤，不进 WHERE
            ProblemPO p = problemMap.get(e.getProblemId());
            if (p == null) continue;
            EssayTaskVO vo = new EssayTaskVO();
            vo.setEssayId(e.getId());
            vo.setProblemId(p.getId());
            vo.setTitle(p.getProblem());
            vo.setSubjectName(subjectName.getOrDefault(p.getSubjectId(), ""));
            vo.setDueTime(fmt(e.getDueTime()));
            vo.setMinWords(nvl(e.getMinWords()));
            vo.setEnableGuide(nvl(e.getEnableGuide()));
            fillMyState(vo, latestByProblem.get(e.getProblemId()), duePassed(e));
            out.add(vo);
        }
        return out;
    }

    /** 作文详情：任务 + 题目本体 + 我这次的作答 */
    public EssayDetailVO detail(Long userId, Long essayId) {
        essayMapper.closeExpired(LocalDateTime.now());   // 到点自动结束：与列表同口径
        EssayPO e = essayMapper.queryById(essayId);
        if (e == null || !visibleTo(e, userId)) return null;
        ProblemPO p = problemMapper.queryById(e.getProblemId());
        if (p == null) return null;

        EssayDetailVO vo = new EssayDetailVO();
        vo.setEssayId(e.getId());
        vo.setProblemId(p.getId());
        vo.setTitle(p.getProblem());
        vo.setScorePoints(p.getScorePoints());
        vo.setAnalysis(p.getAnalysis());
        vo.setDueTime(fmt(e.getDueTime()));
        vo.setMinWords(nvl(e.getMinWords()));
        vo.setEnableGuide(nvl(e.getEnableGuide()));
        List<SubjectPO> subs = subjectMapper.queryAll().stream().filter(s -> p.getSubjectId().equals(s.getId())).toList();
        vo.setSubjectName(subs.isEmpty() ? "" : subs.get(0).getSubjectName());

        List<ProblemRecordPO> mine = problemRecordMapper.queryMine(userId, p.getId());
        fillDetailMyState(vo, mine.isEmpty() ? null : mine.get(0), duePassed(e));
        return vo;
    }

    /** 提交作文：写 problem_record；AI 审核 TODO 占位 */
    public Long submit(Long userId, EssaySubmitDTO dto) {
        EssayPO e = essayMapper.queryById(dto.getEssayId());
        if (e == null || !visibleTo(e, userId)) return null;
        // 到点自动结束：due_time 已过即拒收（已提交的学生仍可查看评语/结果，见状态口径）
        if (duePassed(e)) return null;

        ProblemRecordPO po = new ProblemRecordPO();
        po.setUserId(userId);
        po.setProblemId(e.getProblemId());
        po.setSubmit(dto.getSubmit());
        po.setSubmitTime(LocalDateTime.now());
        po.setState(0);
        problemRecordMapper.insert(po);   // useGeneratedKeys 回填 id

        // TODO(AI 审核)：接 Spring AI 后，在此异步评阅并 update ai_score/ai_comment/ai_time。
        //  目前 ai_score=0，学生端 state=audit、step=3，等人工复核后再置 done。
        return po.getId();
    }

    /* ============================ 管理端 ============================ */

    /** 发布作文：一题一任务，uk_essay_problem 幂等（存在则改，不重复插） */
    public Long publish(Long adminId, EssayPublishDTO dto) {
        if (dto.getProblemId() == null) return null;
        EssayPO exist = essayMapper.queryByProblemId(dto.getProblemId());
        EssayPO po = exist == null ? new EssayPO() : exist;
        po.setProblemId(dto.getProblemId());
        po.setAdminId(adminId);
        po.setDueTime(parseDue(dto.getDueTime()));
        po.setMinWords(nvl(dto.getMinWords()));
        po.setEnableGuide(dto.getEnableGuide() == null ? 1 : dto.getEnableGuide());
        po.setUserIds(writeJson(dto.getUserIds()));
        po.setState(exist == null ? 1 : exist.getState());
        if (exist == null) essayMapper.insert(po);
        else essayMapper.update(po);
        // insert 非 duplicate 语义：正常回填 id；重复发布走 update 分支，id 本来就有
        return po.getId();
    }

    public boolean changeState(Long id, Integer state) {
        if (id == null || state == null) return false;
        return essayMapper.updateState(id, state) > 0;
    }

    public boolean review(EssayReviewDTO dto) {
        if (dto.getRecordId() == null || dto.getRescore() == null) return false;
        return problemRecordMapper.updateReview(dto.getRecordId(), dto.getRescore(), dto.getRecomment()) > 0;
    }

    /* ============================ 状态口径 ============================ */

    /** 到点判定：now >= due_time 即视为已截止（与 Mapper.closeExpired 的 due_time <= now 同口径）
     *  注意：只影响"能否新提交"，不影响已提交学生查看评语/结果。 */
    private boolean duePassed(EssayPO e) {
        return e.getDueTime() != null && !LocalDateTime.now().isBefore(e.getDueTime());
    }

    /** 列表卡状态：未提交 todo / 已截止 closed / 提交未复核 audit / 已复核 done；分数人工优先 */
    private void fillMyState(EssayTaskVO vo, ProblemRecordPO r, boolean closed) {
        vo.setClosed(closed);
        if (r == null) {
            if (closed) { vo.setState("closed"); vo.setStep(1); vo.setScore(null); return; }
            vo.setState("todo");
            vo.setStep(1);
            vo.setScore(null);
            return;
        }
        if (r.getRescore() != null && r.getRescore() > 0) {
            vo.setState("done");
            vo.setStep(4);
            vo.setScore(r.getRescore());
        } else {
            vo.setState("audit");
            vo.setStep(3);
            vo.setScore(r.getAiScore() != null && r.getAiScore() > 0 ? r.getAiScore() : null);
        }
    }

    /** 详情状态：字段比列表多带提交/评语原文 */
    private void fillDetailMyState(EssayDetailVO vo, ProblemRecordPO r, boolean closed) {
        vo.setClosed(closed);
        if (r == null) {
            if (closed) { vo.setState("closed"); vo.setStep(1); return; }
            vo.setState("todo");
            vo.setStep(1);
            return;
        }
        vo.setSubmit(r.getSubmit());
        vo.setSubmitTime(fmt(r.getSubmitTime()));
        vo.setAiScore(nvl(r.getAiScore()));
        vo.setAiComment(r.getAiComment());
        vo.setRescore(nvl(r.getRescore()));
        vo.setRecomment(r.getRecomment());
        if (r.getRescore() != null && r.getRescore() > 0) {
            vo.setState("done");
            vo.setStep(4);
            vo.setScore(r.getRescore());
        } else {
            vo.setState("audit");
            vo.setStep(3);
            vo.setScore(r.getAiScore() != null && r.getAiScore() > 0 ? r.getAiScore() : null);
        }
    }

    /** user_ids JSON 是全体(null/空)还是指定名单 */
    private boolean visibleTo(EssayPO e, Long userId) {
        if (e.getUserIds() == null || e.getUserIds().isBlank()) return true;
        try {
            List<Long> ids = objectMapper.readValue(e.getUserIds(), new TypeReference<List<Long>>() {});
            return ids == null || ids.isEmpty() || ids.contains(userId);
        } catch (JacksonException ex) {
            return true;   // JSON 坏了按全体放行，不误伤学生
        }
    }

    /* ============================ 小工具 ============================ */
    private String fmt(LocalDateTime t) { return t == null ? null : t.format(DTF); }
    private int nvl(Integer n) { return n == null ? 0 : n; }

    private LocalDateTime parseDue(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            String v = s.trim().replace('T', ' ');
            if (v.length() == 16) v += ":00";
            return LocalDateTime.parse(v, DTF);
        } catch (Exception ex) {
            return null;
        }
    }

    private String writeJson(Object v) {
        if (v == null) return null;
        try {
            return objectMapper.writeValueAsString(v);
        } catch (JacksonException ex) {
            return null;
        }
    }

    /* ============================ 管理端·任务列表 ============================ */

    /** 管理端：已发布作文任务列表（state 1 进行中 / 2 已结束，含题面与科目名；无 join，批量单表 Java 组装）
     *  用途：tasks.html 布置每日作文时「选已发布作文」下拉、essays.html 任务列表对账。 */
    public List<AdminEssayVO> adminList() {
        essayMapper.closeExpired(LocalDateTime.now());           // 到点自动结束：与列表同口径
        List<EssayPO> essays = essayMapper.queryActive();
        if (essays.isEmpty()) return List.of();

        List<Long> problemIds = essays.stream().map(EssayPO::getProblemId).filter(Objects::nonNull).distinct().toList();
        Map<Long, ProblemPO> problemMap = problemIds.isEmpty() ? Map.of()
                : problemMapper.queryByIds(problemIds).stream()
                .collect(Collectors.toMap(ProblemPO::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> subjectName = subjectMapper.queryAll().stream()
                .filter(s -> s.getId() != null)
                .collect(Collectors.toMap(SubjectPO::getId, SubjectPO::getSubjectName, (a, b) -> a));

        List<AdminEssayVO> out = new ArrayList<>(essays.size());
        for (EssayPO e : essays) {
            ProblemPO p = problemMap.get(e.getProblemId());
            if (p == null) continue;                              // 题已删，跳过
            AdminEssayVO vo = new AdminEssayVO();
            vo.setId(e.getId());
            vo.setProblemId(e.getProblemId());
            vo.setTitle(p.getProblem());
            vo.setSubjectName(subjectName.getOrDefault(p.getSubjectId(), ""));
            vo.setDueTime(fmt(e.getDueTime()));
            vo.setMinWords(nvl(e.getMinWords()));
            vo.setState(e.getState());
            out.add(vo);
        }
        return out;
    }

}
