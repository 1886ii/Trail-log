package org.example.trai.mapper;

import org.apache.ibatis.annotations.*;
import org.example.trai.entity.DTO.ProblemListDTO;
import org.example.trai.entity.PO.ProblemPO;

import java.util.List;

@Mapper
public interface ProblemMapper {

    @Insert("insert into problem(subject_id, problem_type_id, knowledge_tag_id, grade, difficulty_level, " +
            "score, problem, options, photo, answer, score_points, analysis, sub_problem_ids, state) values(" +
            "#{subjectId}, #{problemTypeId}, #{knowledgeTagId}, #{grade}, #{difficultyLevel}, " +
            "#{score}, #{problem}, #{options}, #{photo}, #{answer}, #{scorePoints}, #{analysis}, #{subProblemIds}, #{state})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ProblemPO po);

    List<ProblemPO> queryList(ProblemListDTO dto);

    List<ProblemPO> queryByIds(@Param("ids") List<Long> ids);

    @Select("select * from problem where id = #{id}")
    ProblemPO queryById(@Param("id") Long id);

    @Delete("<script>delete from problem where id in " +
            "<foreach item='i' collection='ids' open='(' separator=',' close=')'>#{i}</foreach></script>")
    int deleteByIds(@Param("ids") List<Long> ids);

    int update(ProblemPO parent);
}
