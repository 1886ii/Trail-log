package org.example.trai.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.example.trai.entity.PO.KnowledgeTagPO;

import java.util.List;

@Mapper
public interface KnowledgeTagMapper {
    @Insert("insert into knowledge_tag(tag_name, subject_id) values (#{tagName}, #{subjectId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")   // ← 缺这个：insert 后 id 不回填
    int insert(KnowledgeTagPO knowledgeTagPO);



    @Select("select id,tag_name,subject_id from knowledge_tag where (#{subjectId} is null or subject_id = #{subjectId})")
    List<KnowledgeTagPO> query(Long subjectId);
}
