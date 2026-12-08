package org.example.trai.service;


import org.example.trai.entity.DTO.*;
import org.example.trai.entity.PO.*;
import org.example.trai.entity.VO.*;
import org.example.trai.mapper.*;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import jakarta.annotation.Resource;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class ProblemService {
    @Resource
    private ProblemMapper problemMapper;

    @Resource
    private ProblemTypeMapper problemTypeMapper;

    @Resource
    private KnowledgeTagMapper knowledgeTagMapper;

    @Resource
    private ObjectMapper objectMapper;   // Spring Boot 自动配置好的 bean，直接注入


    @Value("${trai.media.save_photo_path}")
    private String savePhotoPath;

    @Value("${trai.media.save_photo_size}")
    private Integer savePhotoSize;

    @Resource
    private SubjectService subjectService;

    @Resource private ProblemRecordMapper problemRecordMapper;
    @Resource private TaskMapper taskMapper;



    /** 按 id 批量取题面（练习/报告回查；无 join） */
    public List<ProblemPO> byIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return new ArrayList<>();
        return problemMapper.queryByIds(ids);
    }

    /** 今日题目：查当天 task → 取布置的 qids → 批量回题面（无 join） */
    /** 今日题目：查当天 task → 取布置的 qids → 批量回题面（无 join） */
    public List<ProblemListVO> dailyProblems(Long userId) {
        TaskPO task = taskMapper.queryByUserAndDay(userId, LocalDate.now().atStartOfDay());
        if (task == null || task.getOpt() == null || task.getOpt().isBlank()) return new ArrayList<>();

        // 1) 解析 opt JSON，按 opt 顺序抽 qids（practice/calc 都存里层 opt.qids）
        Map<String, Object> opt;
        try {
            opt = objectMapper.readValue(task.getOpt(), new TypeReference<Map<String, Object>>() {});
        } catch (JacksonException e) {
            return new ArrayList<>();
        }
        List<Long> qids = new ArrayList<>();
        if (opt != null) {
            for (Object v : opt.values()) {
                if (!(v instanceof Map<?, ?>)) continue;
                Map<?, ?> item = (Map<?, ?>) v;
                // 管理端发布口径：opt[tid] = { tid, kind, title, ..., opt: { qids: [...] } }
                // qids 在里层 opt.qids；兼容外层 item.qids（旧数据 / 其它口径）
                Object raw = null;
                Object inner = item.get("opt");
                if (inner instanceof Map<?, ?> innerMap) raw = innerMap.get("qids");
                if (!(raw instanceof List<?>) && item.get("qids") instanceof List<?>) raw = item.get("qids");
                if (!(raw instanceof List<?>)) continue;
                for (Object id : (List<?>) raw) {
                    if (id == null) continue;
                    try {
                        Long n = Long.valueOf(String.valueOf(id).trim());
                        if (!qids.contains(n)) qids.add(n);
                    } catch (NumberFormatException ignore) { /* 原型字符串 id（Q-1042）跳过，正式版全是数字 */ }
                }
            }
        }
        if (qids.isEmpty()) return new ArrayList<>();

        // 2) 一次批量回题面（无 N+1 / 无 join）
        Map<Long, ProblemPO> pMap = new HashMap<>();
        for (ProblemPO po : problemMapper.queryByIds(qids)) pMap.put(po.getId(), po);

        // 3) 三条单表查询建 Map 补名称（与 todayAttempts 同口径）
        Map<Long, String> subjMap = subjectService.getSubjectList().stream()
                .collect(Collectors.toMap(SubjectGetVO::getId, SubjectGetVO::getSubjectName, (a, b) -> a));
        Map<Long, String> typeMap = problemTypeMapper.queryAll().stream()
                .collect(Collectors.toMap(ProblemTypePO::getId, ProblemTypePO::getTypeName, (a, b) -> a));
        Map<Long, String> kpMap = knowledgeTagMapper.query(null).stream()
                .collect(Collectors.toMap(KnowledgeTagPO::getId, KnowledgeTagPO::getTagName, (a, b) -> a));

        // 4) 材料题(T4)：收集所有父题的 sub_problem_ids，去重后一次批量查子题（无 join、无 N+1）
        Map<Long, ProblemPO> subMap = new HashMap<>();
        List<Long> allSubIds = new ArrayList<>();
        for (ProblemPO p : pMap.values()) {
            if (p.getSubProblemIds() == null || p.getSubProblemIds().isBlank()) continue;
            try {
                List<Long> ids = objectMapper.readValue(p.getSubProblemIds(), new TypeReference<List<Long>>() {});
                for (Long sid : ids) if (!subMap.containsKey(sid) && !allSubIds.contains(sid)) allSubIds.add(sid);
            } catch (JacksonException ignore) { /* 单个 sub_problem_ids 坏掉只影响该题，不炸整批 */ }
        }
        if (!allSubIds.isEmpty()) {
            for (ProblemPO sub : problemMapper.queryByIds(allSubIds)) subMap.put(sub.getId(), sub);
        }

        // 5) 按 qids 顺序组装（保持管理端选题顺序）；T4 把子题内容一起装进 subProblems
        List<ProblemListVO> vos = new ArrayList<>(qids.size());
        for (Long id : qids) {
            ProblemPO p = pMap.get(id);
            if (p == null) continue;   // 题已删，跳过
            ProblemListVO vo = new ProblemListVO();
            BeanUtils.copyProperties(p, vo);
            vo.setSubjectName(subjMap.getOrDefault(p.getSubjectId(), ""));
            vo.setProblemTypeName(typeMap.getOrDefault(p.getProblemTypeId(), ""));
            vo.setKnowledgeTagName(kpMap.getOrDefault(p.getKnowledgeTagId(), ""));
            // T4：子题随父题一起返回（前端要的是子题内容，不是只有 id）
            if (p.getSubProblemIds() != null && !p.getSubProblemIds().isBlank()) {
                try {
                    List<Long> sids = objectMapper.readValue(p.getSubProblemIds(), new TypeReference<List<Long>>() {});
                    List<ProblemListVO> subs = new ArrayList<>(sids.size());
                    for (Long sid : sids) {
                        ProblemPO sp = subMap.get(sid);
                        if (sp == null) continue;   // 子题被删：跳过不炸
                        ProblemListVO svo = new ProblemListVO();
                        BeanUtils.copyProperties(sp, svo);
                        svo.setSubjectName(subjMap.getOrDefault(sp.getSubjectId(), ""));
                        svo.setProblemTypeName(typeMap.getOrDefault(sp.getProblemTypeId(), ""));
                        svo.setKnowledgeTagName(kpMap.getOrDefault(sp.getKnowledgeTagId(), ""));
                        subs.add(svo);
                    }
                    vo.setSubProblems(subs);
                } catch (JacksonException ignore) { /* 坏数据只丢该题子题 */ }
            }
            vos.add(vo);
        }
        return vos;
    }


    /** 今日作答流水（含题面回查）。student_id / 日期全在服务端算，前端无法伪造。 */
    public List<ProblemAttemptVO> todayAttempts(Long userId) {
        List<ProblemRecordPO> recs =
                problemRecordMapper.queryByUserDay(userId, LocalDate.now().atStartOfDay());
        if (recs.isEmpty()) return new ArrayList<>();

        // 一次批量回题面（无 N+1 / 无 join）
        List<Long> ids = recs.stream().map(ProblemRecordPO::getProblemId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, ProblemPO> pMap = new HashMap<>();
        for (ProblemPO po : problemMapper.queryByIds(ids)) pMap.put(po.getId(), po);

        // 三条单表查询建 Map 补名称（与管理端 ProblemService 同口径）
        Map<Long, String> subjMap = subjectService.getSubjectList().stream()
                .collect(Collectors.toMap(SubjectGetVO::getId, SubjectGetVO::getSubjectName, (a, b) -> a));
        Map<Long, String> typeMap = problemTypeMapper.queryAll().stream()
                .collect(Collectors.toMap(ProblemTypePO::getId, ProblemTypePO::getTypeName, (a, b) -> a));
        Map<Long, String> kpMap = knowledgeTagMapper.query(null).stream()
                .collect(Collectors.toMap(KnowledgeTagPO::getId, KnowledgeTagPO::getTagName, (a, b) -> a));

        List<ProblemAttemptVO> vos = new ArrayList<>(recs.size());
        for (ProblemRecordPO r : recs) {
            ProblemAttemptVO vo = new ProblemAttemptVO();
            BeanUtils.copyProperties(r, vo);
            ProblemPO p = pMap.get(r.getProblemId());
            if (p != null) {
                vo.setProblem(p.getProblem());
                vo.setOptions(p.getOptions());
                vo.setAnswer(p.getAnswer());
                vo.setScorePoints(p.getScorePoints());
                vo.setAnalysis(p.getAnalysis());
                vo.setSubProblemIds(p.getSubProblemIds());
                vo.setSubjectName(subjMap.getOrDefault(p.getSubjectId(), ""));
                vo.setProblemTypeName(typeMap.getOrDefault(p.getProblemTypeId(), ""));
                vo.setKnowledgeTagName(kpMap.getOrDefault(p.getKnowledgeTagId(), ""));
            }
            vos.add(vo);
        }
        return vos;
    }

    @Transactional
    public Boolean updateProblem(ProblemUpdateDTO dto) {
        // 只改父题（state=0）；查不到直接失败
        ProblemPO old = problemMapper.queryById(dto.getId());
        if (old == null || old.getState() == null || old.getState() != 0) return false;

        // 旧子题整组删掉（T4 修改 = 全量替换；T4↔其它题型互转也走这条路）
        if (StringUtils.hasLength(old.getSubProblemIds())) {
            try {
                List<Long> oldIds = objectMapper.readValue(old.getSubProblemIds(), new TypeReference<List<Long>>() {});
                if (!oldIds.isEmpty()) problemMapper.deleteByIds(oldIds);
            } catch (JacksonException e) {
                // 旧 JSON 坏了定位不到子题：继续更新父题，残留子题不影响查询（查询恒 state=0）
            }
        }

        ProblemPO parent = new ProblemPO();
        BeanUtils.copyProperties(dto, parent);      // options/photo/scorePoints String 直拷 JSON 列
        parent.setId(dto.getId());
        parent.setState(0);

        if (dto.getSubProblemDTOS() != null && !dto.getSubProblemDTOS().isEmpty()) {
            List<Long> subIds = new ArrayList<>();
            for (SubProblemDTO s : dto.getSubProblemDTOS()) {
                ProblemPO sub = new ProblemPO();
                BeanUtils.copyProperties(s, sub);
                sub.setSubjectId(dto.getSubjectId());       // 子题随父：科目/知识点/年级继承
                sub.setKnowledgeTagId(dto.getKnowledgeTagId());
                sub.setGrade(dto.getGrade());
                sub.setState(1);
                problemMapper.insert(sub);                  // useGeneratedKeys 回填 sub.id
                subIds.add(sub.getId());
            }
            parent.setSubProblemIds(objectMapper.writeValueAsString(subIds));
        } else {
            parent.setSubProblemIds(null);                  // 非 T4：清空子题引用
        }
        return problemMapper.update(parent) == 1;
    }


    public List<ProblemListVO> getProblemList(ProblemListDTO dto) {
        // 分页默认值：pageNum/pageSize 前端暂未传，别 NPE；pageNum 复用作 offset
        int pageNum  = dto.getPageNum()  == null || dto.getPageNum()  < 1 ? 1  : dto.getPageNum();
        int pageSize = dto.getPageSize() == null || dto.getPageSize() < 1 ? 50 : dto.getPageSize();
        dto.setPageNum((pageNum - 1) * pageSize);
        dto.setPageSize(pageSize);

        List<ProblemPO> pos = problemMapper.queryList(dto);
        if (pos.isEmpty()) return new ArrayList<>();

        // 三个名称用三条已有单表查询建 Map 组装，无 join
        Map<Long, String> subjMap = subjectService.getSubjectList().stream()
                .collect(Collectors.toMap(SubjectGetVO::getId, SubjectGetVO::getSubjectName, (a, b) -> a));
        Map<Long, String> typeMap = problemTypeMapper.queryAll().stream()
                .collect(Collectors.toMap(ProblemTypePO::getId, ProblemTypePO::getTypeName, (a, b) -> a));
        Map<Long, String> kpMap = knowledgeTagMapper.query(null).stream()
                .collect(Collectors.toMap(KnowledgeTagPO::getId, KnowledgeTagPO::getTagName, (a, b) -> a));

        // ===== 第二段：收集本页所有父题的子题 id，去重后一次批量查（无 join、无 N+1） =====
        Map<Long, ProblemPO> subMap = new HashMap<>();
        List<Long> allSubIds = new ArrayList<>();
        for (ProblemPO po : pos) {
            if (StringUtils.hasLength(po.getSubProblemIds())) {
                try {
                    List<Long> ids = objectMapper.readValue(po.getSubProblemIds(), new TypeReference<List<Long>>() {});
                    for (Long id : ids) {
                        if (!subMap.containsKey(id)) allSubIds.add(id);
                    }
                } catch (JacksonException  e) {
                    // 某题 sub_problem_ids 坏了只影响该题，不炸整页
                }
            }
        }
        if (!allSubIds.isEmpty()) {
            for (ProblemPO sub : problemMapper.queryByIds(allSubIds)) {
                subMap.put(sub.getId(), sub);
            }
        }

        List<ProblemListVO> vos = new ArrayList<>(pos.size());
        for (ProblemPO po : pos) {
            ProblemListVO vo = new ProblemListVO();
            BeanUtils.copyProperties(po, vo);
            vo.setSubjectName(subjMap.getOrDefault(po.getSubjectId(), ""));
            vo.setProblemTypeName(typeMap.getOrDefault(po.getProblemTypeId(), ""));
            vo.setKnowledgeTagName(kpMap.getOrDefault(po.getKnowledgeTagId(), ""));

            // T4：子题随父题带回（其它题型 subProblemIds 为 null，跳过）
            if (StringUtils.hasLength(po.getSubProblemIds())) {
                try {
                    List<Long> ids = objectMapper.readValue(po.getSubProblemIds(), new TypeReference<List<Long>>() {});
                    List<ProblemListVO> subs = new ArrayList<>(ids.size());
                    for (Long id : ids) {
                        ProblemPO sub = subMap.get(id);
                        if (sub == null) continue;              // 子题被删：跳过不炸页
                        ProblemListVO svo = new ProblemListVO();
                        BeanUtils.copyProperties(sub, svo);
                        subs.add(svo);
                    }
                    vo.setSubProblems(subs);
                } catch (JacksonException  e) {
                    // 同上，坏数据只丢子题
                }
            }
            vos.add(vo);
        }
        return vos;
    }



    public String uploadImg(MultipartFile file) {
        // 1. 校验：非空 + 图片类型 + 大小（与 book/cover 同口径）
        if (file == null || file.isEmpty()) return null;
        String ct = file.getContentType();
        if (ct == null || !ct.startsWith("image/")) return null;
        if (file.getSize() > savePhotoSize) return null;

        // 2. 解码验证：读不出来就不是真图（顺带挡掉 HEIC）
        BufferedImage src;
        try (InputStream in = file.getInputStream()) {
            src = ImageIO.read(in);
        } catch (IOException e) {
            return null;
        }
        if (src == null) return null;

        // 3. 统一转 RGB + 白底 + 最长边压到 1280（与前端压缩口径一致，双保险）
        int w = src.getWidth(), h = src.getHeight();
        int longSide = Math.max(w, h);
        int nw = w, nh = h;
        if (longSide > 1280) {
            double scale = 1280.0 / longSide;
            nw = Math.max(1, (int) Math.round(w * scale));
            nh = Math.max(1, (int) Math.round(h * scale));
        }
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, Color.WHITE, null);
        g.dispose();

        // 4. 落盘 {savePhotoPath}/problem/img/{uuid}.jpg → 返回 /media/problem/img/{uuid}.jpg
        String relPath = "problem/img/" + UUID.randomUUID() + ".jpg";
        Path target = Paths.get(savePhotoPath, "problem", "img",
                relPath.substring(relPath.lastIndexOf('/') + 1));
        try {
            Files.createDirectories(target.getParent());
            try (OutputStream os = Files.newOutputStream(target,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                if (!ImageIO.write(out, "jpg", os)) {        // 防御：写失败删掉空文件
                    Files.deleteIfExists(target);
                    return null;
                }
            }
        } catch (IOException e) {
            try {
                Files.deleteIfExists(target);                // 半截文件也别留
            } catch (IOException ex) {
                throw new RuntimeException(ex);
            }
            return null;
        }
        return "/media/" + relPath;
    }


    public List<ProblemTypeVO> getProblemTypes() {
        List<ProblemTypePO> problemTypePOS = problemTypeMapper.queryAll();
        return problemTypePOS.stream()
                .map(po -> {
                    ProblemTypeVO vo = new ProblemTypeVO();
                    BeanUtils.copyProperties(po, vo);
                    return vo;
                })
                .toList();
    }

    public List<KnowledgeTagVO> getKnowledgeTags(Long subjectId) {
        List<KnowledgeTagPO> knowledgeTagPOS = knowledgeTagMapper.query(subjectId);
        return knowledgeTagPOS.stream()
                .map(po -> {
                    KnowledgeTagVO vo = new KnowledgeTagVO();
                    BeanUtils.copyProperties(po, vo);
                    return vo;
                })
                .toList();
    }

    @Transactional
    public Boolean addProblem(ProblemAddDTO dto) {
        ProblemPO parent = new ProblemPO();
        BeanUtils.copyProperties(dto, parent);          // options/photo/scorePoints 是 String，直拷进 JSON 列
        parent.setState(0);

        if (dto.getSubProblemDTOS() != null && !dto.getSubProblemDTOS().isEmpty()) {
            List<Long> subIds = new ArrayList<>();
            for (SubProblemDTO s : dto.getSubProblemDTOS()) {
                ProblemPO sub = new ProblemPO();
                BeanUtils.copyProperties(s, sub);
                sub.setSubjectId(dto.getSubjectId());   // 子题随父：科目/年级/知识点继承
                sub.setKnowledgeTagId(dto.getKnowledgeTagId());
                sub.setGrade(dto.getGrade());
                sub.setState(1);
                problemMapper.insert(sub);              // useGeneratedKeys 回填 sub.id
                subIds.add(sub.getId());
            }
            parent.setSubProblemIds(objectMapper.writeValueAsString(subIds)); // fastjson2；用 Jackson 就 objectMapper.writeValueAsString
        }
        return problemMapper.insert(parent) == 1;
    }

    public KnowledgeTagVO addKnowledgeTag(KnowledgeTagAddDTO dto) {
        // 幂等：同科同名已存在 → 直接返回已有标签，不插新行
        for (KnowledgeTagPO po : knowledgeTagMapper.query(dto.getSubjectId())) {
            if (po.getTagName().equals(dto.getTagName())) {
                KnowledgeTagVO vo = new KnowledgeTagVO();
                BeanUtils.copyProperties(po, vo);
                return vo;
            }
        }
        KnowledgeTagPO po = new KnowledgeTagPO();
        po.setSubjectId(dto.getSubjectId());
        po.setTagName(dto.getTagName());
        knowledgeTagMapper.insert(po);          // useGeneratedKeys 回填 po.id
        KnowledgeTagVO vo = new KnowledgeTagVO();
        BeanUtils.copyProperties(po, vo);
        return vo;
    }

    /**
     * 单题提交（一道题一提交）：服务端判分 → 判分结果写回 submit JSON → 幂等落库 → 回传前端。
     * submit 原文仍是前端 JSON {ans, ms, from, ...}；ok/score/max/hits 由服务端算，
     * 前端自报的判分字段一律忽略（防伪造）。返回 null = 题不存在/参数非法。
     */
    public ProblemSubmitVO submit(Long userId, ProblemSubmitDTO dto) {
        if (dto == null || dto.getProblemId() == null || dto.getProblemId() <= 0
                || dto.getSubmit() == null || dto.getSubmit().isBlank()) return null;

        ProblemPO p = problemMapper.queryById(dto.getProblemId());
        if (p == null) return null;

        // 解析学生作答（submit JSON 里的 ans 字段；不是 map 就是数组/字符串，原样给判分器）
        Object ans = null;
        String typeName = typeNameOf(p.getProblemTypeId());
        try {
            Map<String, Object> s = objectMapper.readValue(dto.getSubmit(), new TypeReference<Map<String, Object>>() {});
            ans = s.get("ans");
            s.remove("ok"); s.remove("score"); s.remove("max"); s.remove("hits");   // 前端自报字段一律丢弃
        } catch (JacksonException e) {
            return null;    // submit 坏 JSON：拒收
        }

        // 服务端判分（客观题规则比对 / 主观题采分点原型分，AI 见 AnswerGrader TODO）
        AnswerGrader.Result g = AnswerGrader.grade(typeName, p.getAnswer(), p.getScorePoints(),
                p.getScore() == null ? 0 : p.getScore(), ans);

        // 判分结果写回 submit JSON 一起落库（报告页直接可读，不用再判一遍）
        Map<String, Object> record = new LinkedHashMap<>();
        try { record.putAll(objectMapper.readValue(dto.getSubmit(), new TypeReference<Map<String, Object>>() {})); }
        catch (JacksonException ignore) {}
        record.put("ans", ans);
        record.putAll(g.toMap());

        ProblemRecordPO po = new ProblemRecordPO();
        po.setUserId(userId);
        po.setProblemId(dto.getProblemId());
        try { po.setSubmit(objectMapper.writeValueAsString(record)); }
        catch (JacksonException e) { po.setSubmit("{}"); }
        po.setSubmitTime(LocalDate.now().atStartOfDay());   // 归一到当天 00:00
        po.setAiScore((int) Math.round(g.score));           // 客观题=精确得分；主观题=原型分（AI 接入后覆盖）
        problemRecordMapper.upsertDay(po);                  // 0 行=重交覆盖；唯一失败=SQL 异常

        ProblemSubmitVO vo = new ProblemSubmitVO();
        vo.setProblemId(dto.getProblemId());
        vo.setTypeName(typeName);
        vo.setResult(g.toMap());
        return vo;
    }

    /**
     * 整体提交：一次交一个题组的全部小题（材料题=父题+子题各一条；普通题=单条）。
     * 复用单题链路逐题判分（口径完全一致），单题坏数据只丢该题不炸整批。
     */
    public List<ProblemSubmitVO> submitAll(Long userId, ProblemSubmitAllDTO dto) {
        if (dto == null || dto.getItems() == null || dto.getItems().isEmpty()) return new ArrayList<>();
        List<ProblemSubmitVO> vos = new ArrayList<>(dto.getItems().size());
        for (ProblemSubmitAllDTO.Item item : dto.getItems()) {
            if (item == null || item.getProblemId() == null) continue;
            ProblemSubmitDTO one = new ProblemSubmitDTO();
            one.setProblemId(item.getProblemId());
            one.setSubmit(item.getSubmit());
            ProblemSubmitVO vo = submit(userId, one);
            if (vo != null) vos.add(vo);
        }
        return vos;
    }

    /** 题型 id → 名称（表里无 seed、id 不固定，判分一律按名称关键词） */
    private String typeNameOf(Long problemTypeId) {
        if (problemTypeId == null) return "";
        for (ProblemTypePO t : problemTypeMapper.queryAll()) {
            if (problemTypeId.equals(t.getId())) return t.getTypeName();
        }
        return "";
    }

    /** 管理端·编辑任务回显：按 id 批量取题 VO（类型/知识点/科目名一起补上；无 join，三条单表建映射） */
    public List<ProblemListVO> listVOByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return new ArrayList<>();
        Map<Long, ProblemPO> pMap = new HashMap<>();
        for (ProblemPO po : problemMapper.queryByIds(ids)) pMap.put(po.getId(), po);

        Map<Long, String> subjMap = subjectService.getSubjectList().stream()
                .collect(Collectors.toMap(SubjectGetVO::getId, SubjectGetVO::getSubjectName, (a, b) -> a));
        Map<Long, String> typeMap = problemTypeMapper.queryAll().stream()
                .collect(Collectors.toMap(ProblemTypePO::getId, ProblemTypePO::getTypeName, (a, b) -> a));
        Map<Long, String> kpMap = knowledgeTagMapper.query(null).stream()
                .collect(Collectors.toMap(KnowledgeTagPO::getId, KnowledgeTagPO::getTagName, (a, b) -> a));

        List<ProblemListVO> vos = new ArrayList<>(ids.size());
        for (Long id : ids) {
            ProblemPO p = pMap.get(id);
            if (p == null) continue;   // 题已删，跳过
            ProblemListVO vo = new ProblemListVO();
            BeanUtils.copyProperties(p, vo);
            vo.setSubjectName(subjMap.getOrDefault(p.getSubjectId(), ""));
            vo.setProblemTypeName(typeMap.getOrDefault(p.getProblemTypeId(), ""));
            vo.setKnowledgeTagName(kpMap.getOrDefault(p.getKnowledgeTagId(), ""));
            vos.add(vo);
        }
        return vos;
    }


        /* ==================== 作答历史（学生端统一记录页 + 管理端历史页共用） ====================
       某个学生最近 days 天的作答流水（含题面回查），无 join：
       problem_record 取提交 → problem 表批量回题面 → 三条单表查询建 Map 补名称。
       days<=0 表示不限天数（全部）。倒序返回（最近在前）。
       学生端 /user/problem/history 与管理端 /admin/problem/records 都调这个方法。 */

    public List<ProblemAttemptVO> historyAttempts(Long userId, int days) {
        if (userId == null) return new ArrayList<>();
        List<ProblemRecordPO> recs = problemRecordMapper.queryByUser(userId);   // 已按 submit_time desc, id desc
        if (recs.isEmpty()) return new ArrayList<>();

        // 天数过滤（submit_time 归一到当天 00:00，用本地零点比较即可）
        if (days > 0) {
            java.time.LocalDateTime floor =
                    LocalDate.now().minusDays(days - 1L).atStartOfDay();
            recs = recs.stream().filter(r -> r.getSubmitTime() != null && !r.getSubmitTime().isBefore(floor))
                    .toList();
            if (recs.isEmpty()) return new ArrayList<>();
        }

        // 一次批量回题面（无 N+1 / 无 join）
        List<Long> ids = recs.stream().map(ProblemRecordPO::getProblemId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, ProblemPO> pMap = new HashMap<>();
        for (ProblemPO po : problemMapper.queryByIds(ids)) pMap.put(po.getId(), po);

        // 三条单表查询建 Map 补名称（与 todayAttempts 同口径）
        Map<Long, String> subjMap = subjectService.getSubjectList().stream()
                .collect(Collectors.toMap(SubjectGetVO::getId, SubjectGetVO::getSubjectName, (a, b) -> a));
        Map<Long, String> typeMap = problemTypeMapper.queryAll().stream()
                .collect(Collectors.toMap(ProblemTypePO::getId, ProblemTypePO::getTypeName, (a, b) -> a));
        Map<Long, String> kpMap = knowledgeTagMapper.query(null).stream()
                .collect(Collectors.toMap(KnowledgeTagPO::getId, KnowledgeTagPO::getTagName, (a, b) -> a));

        List<ProblemAttemptVO> vos = new ArrayList<>(recs.size());
        for (ProblemRecordPO r : recs) {
            ProblemAttemptVO vo = new ProblemAttemptVO();
            BeanUtils.copyProperties(r, vo);
            ProblemPO p = pMap.get(r.getProblemId());
            if (p != null) {
                vo.setProblem(p.getProblem());
                vo.setOptions(p.getOptions());
                vo.setAnswer(p.getAnswer());
                vo.setScorePoints(p.getScorePoints());
                vo.setAnalysis(p.getAnalysis());
                vo.setSubProblemIds(p.getSubProblemIds());
                vo.setSubjectName(subjMap.getOrDefault(p.getSubjectId(), ""));
                vo.setProblemTypeName(typeMap.getOrDefault(p.getProblemTypeId(), ""));
                vo.setKnowledgeTagName(kpMap.getOrDefault(p.getKnowledgeTagId(), ""));
            }
            vos.add(vo);
        }
        return vos;
    }


}
