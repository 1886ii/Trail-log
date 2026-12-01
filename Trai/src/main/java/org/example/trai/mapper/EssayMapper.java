package org.example.trai.mapper;

import org.apache.ibatis.annotations.*;
import org.example.trai.entity.PO.EssayPO;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface EssayMapper {
    /** 学生端：进行中 + 已结束的任务（排除草稿/删除） */
    @Select("select id, problem_id, admin_id, due_time, min_words, enable_guide, user_ids, state, create_time, update_time " +
            "from essay where state in (1, 2) order by due_time asc, id asc")
    List<EssayPO> queryActive();

    @Select("select id, problem_id, admin_id, due_time, min_words, enable_guide, user_ids, state, create_time, update_time " +
            "from essay where id = #{id} and state in (1, 2)")
    EssayPO queryById(@Param("id") Long id);

    /** 管理端发布幂等：按题目查（uk_essay_problem） */
    @Select("select id, problem_id, admin_id, due_time, min_words, enable_guide, user_ids, state, create_time, update_time " +
            "from essay where problem_id = #{problemId} limit 1")
    EssayPO queryByProblemId(@Param("problemId") Long problemId);

    @Insert("insert into essay(problem_id, admin_id, due_time, min_words, enable_guide, user_ids, state) " +
            "values (#{problemId}, #{adminId}, #{dueTime}, #{minWords}, #{enableGuide}, #{userIds}, #{state})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(EssayPO po);

    @Update("update essay set due_time = #{dueTime}, min_words = #{minWords}, enable_guide = #{enableGuide}, " +
            "user_ids = #{userIds}, state = #{state} where id = #{id}")
    int update(EssayPO po);

    @Update("update essay set state = #{state} where id = #{id}")
    int updateState(@Param("id") Long id, @Param("state") Integer state);

    /** 到点自动结束：把已过截止时间、仍在进行中(state=1)的任务批量置为已结束(state=2)。
     *  惰性触发（学生每次 list/detail 前调用一次），单条 SQL 不依赖定时任务。
     *  now(3) 与表 datetime(3) 精度一致；返回受影响行数。 */
    @Update("update essay set state = 2, update_time = now(3) " +
            "where state = 1 and due_time is not null and due_time <= #{now}")
    int closeExpired(@Param("now") LocalDateTime now);

    /** 管理端：仍在进行中且已过期的任务数，用于展示/对账（可选） */
    @Select("select count(1) from essay where state = 1 and due_time is not null and due_time <= #{now}")
    int countExpired(@Param("now") LocalDateTime now);
}
