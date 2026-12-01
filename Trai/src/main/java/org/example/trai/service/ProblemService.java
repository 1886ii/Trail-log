package org.example.trai.service;


import org.example.trai.entity.DTO.*;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.example.trai.entity.VO.ProblemListVO;
import org.example.trai.entity.VO.SubjectGetVO;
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
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import jakarta.annotation.Resource;
import org.example.trai.entity.PO.KnowledgeTagPO;
import org.example.trai.entity.PO.ProblemPO;
import org.example.trai.entity.PO.ProblemTypePO;
import org.example.trai.entity.VO.KnowledgeTagVO;
import org.example.trai.entity.VO.ProblemTypeVO;
import org.example.trai.mapper.KnowledgeTagMapper;
import org.example.trai.mapper.ProblemMapper;
import org.example.trai.mapper.ProblemTypeMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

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

}
