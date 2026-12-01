package org.example.trai.service;

import jakarta.annotation.Resource;
import org.example.trai.entity.DTO.FeaturedAddDTO;
import org.example.trai.entity.PO.FeaturedPO;
import org.example.trai.entity.VO.FeaturedVO;
import org.example.trai.mapper.FeaturedMapper;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class FeaturedService {
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Resource private FeaturedMapper featuredMapper;
    @Resource private ObjectMapper objectMapper;   // Jackson 3

    /** 学生端佳作库：单表查询 + Java 解析 tags */
    public List<FeaturedVO> list() {
        List<FeaturedPO> pos = featuredMapper.queryActive();
        List<FeaturedVO> out = new ArrayList<>();
        for (FeaturedPO po : pos) {
            FeaturedVO vo = new FeaturedVO();
            vo.setId(po.getId());
            vo.setTitle(po.getTitle());
            vo.setAuthor(po.getAuthor());
            vo.setContent(po.getContent());
            vo.setWordCount(po.getWordCount() == null ? 0 : po.getWordCount());
            vo.setRecommend(po.getRecommend());
            List<String> tags = readTags(po.getTags());
            vo.setTags(tags);
            vo.setCat(tags.isEmpty() ? "" : tags.get(0));
            vo.setCreateTime(po.getCreateTime() == null ? null : po.getCreateTime().format(DTF));
            out.add(vo);
        }
        return out;
    }

    /** 管理端新增：sourceType=1 按 record_id 幂等（uk_featured_record），手录每次新行 */
    public Long add(FeaturedAddDTO dto) {
        if (dto.getContent() == null || dto.getContent().isBlank()) return null;
        if (Integer.valueOf(1).equals(dto.getSourceType()) && dto.getRecordId() != null) {
            FeaturedPO exist = featuredMapper.queryByRecordId(dto.getRecordId());
            if (exist != null) return exist.getId();   // 幂等：已入选不重复插
        }
        FeaturedPO po = new FeaturedPO();
        po.setSourceType(dto.getSourceType() == null ? 2 : dto.getSourceType());
        po.setRecordId(dto.getRecordId());
        po.setProblemId(dto.getProblemId());
        po.setTitle(dto.getTitle());
        po.setAuthor(dto.getAuthor());
        po.setContent(dto.getContent());
        po.setWordCount(dto.getWordCount() == null ? 0 : dto.getWordCount());
        po.setRecommend(dto.getRecommend());
        try {
            po.setTags(dto.getTags() == null ? null : objectMapper.writeValueAsString(dto.getTags()));
        } catch (JacksonException ex) {
            po.setTags(null);
        }
        featuredMapper.insert(po);   // useGeneratedKeys 回填 id
        return po.getId();
    }

    public boolean remove(Long id) {
        if (id == null) return false;
        return featuredMapper.updateState(id, -1) > 0;   // -1 移出，软删
    }

    private List<String> readTags(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<String> t = objectMapper.readValue(json, new TypeReference<List<String>>() {});
            return t == null ? List.of() : t;
        } catch (JacksonException ex) {
            return List.of();
        }
    }
}
