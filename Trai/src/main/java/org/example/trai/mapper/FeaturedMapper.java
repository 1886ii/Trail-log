package org.example.trai.mapper;

import org.apache.ibatis.annotations.*;
import org.example.trai.entity.PO.FeaturedPO;

import java.util.List;

@Mapper
public interface FeaturedMapper {
    @Select("select id, source_type, record_id, problem_id, title, author, content, word_count, " +
            "recommend, tags, state, create_time from featured where state = 0 " +
            "order by create_time desc, id desc")
    List<FeaturedPO> queryActive();

    /** 幂等：学生来源按 record_id 查（uk_featured_record，手录 record_id 为 null 不走这条） */
    @Select("select id, source_type, record_id, problem_id, title, author, content, word_count, " +
            "recommend, tags, state, create_time from featured where record_id = #{recordId} limit 1")
    FeaturedPO queryByRecordId(@Param("recordId") Long recordId);

    @Insert("insert into featured(source_type, record_id, problem_id, title, author, content, " +
            "word_count, recommend, tags, state) values (#{sourceType}, #{recordId}, #{problemId}, " +
            "#{title}, #{author}, #{content}, #{wordCount}, #{recommend}, #{tags}, 0)")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(FeaturedPO po);

    @Update("update featured set state = #{state} where id = #{id}")
    int updateState(@Param("id") Long id, @Param("state") Integer state);
}
