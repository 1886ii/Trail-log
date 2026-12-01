package org.example.trai.mapper;

import org.apache.ibatis.annotations.*;
import org.example.trai.entity.PO.ProblemRecordPO;

import java.util.List;

@Mapper
public interface ProblemRecordMapper {
    /** 某学生对某题的全部提交（重交=新行，按时间倒序取第一条即最新） */
    @Select("select id, user_id, problem_id, submit, submit_time, ai_score, ai_comment, ai_time, " +
            "rescore, recomment, recomment_time, state from problem_record " +
            "where user_id = #{userId} and problem_id = #{problemId} order by submit_time desc, id desc")
    List<ProblemRecordPO> queryMine(@Param("userId") Long userId, @Param("problemId") Long problemId);

    /** 一次拉某学生所有题目记录，Java 端按 problemId 分组成 Map（无 join / 无 N+1） */
    @Select("select id, user_id, problem_id, submit, submit_time, ai_score, ai_comment, ai_time, " +
            "rescore, recomment, recomment_time, state from problem_record " +
            "where user_id = #{userId} order by submit_time desc, id desc")
    List<ProblemRecordPO> queryByUser(@Param("userId") Long userId);

    @Select("select id, user_id, problem_id, submit, submit_time, ai_score, ai_comment, ai_time, " +
            "rescore, recomment, recomment_time, state from problem_record where id = #{id}")
    ProblemRecordPO queryById(@Param("id") Long id);

    @Insert("insert into problem_record(user_id, problem_id, submit, submit_time, state) " +
            "values (#{userId}, #{problemId}, #{submit}, #{submitTime}, 0)")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ProblemRecordPO po);

    /** 人工复核；AI 审核 TODO 接入后另加 updateAi 方法 */
    @Update("update problem_record set rescore = #{rescore}, recomment = #{recomment}, " +
            "recomment_time = now() where id = #{id}")
    int updateReview(@Param("id") Long id, @Param("rescore") Integer rescore,
                     @Param("recomment") String recomment);
}
