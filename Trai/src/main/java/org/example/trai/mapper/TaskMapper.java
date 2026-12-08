package org.example.trai.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.example.trai.entity.PO.TaskPO;
import org.example.trai.entity.VO.ActivityDayVO;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TaskMapper {
    /** 某学生某天的任务（order by id desc：表里万一有多行取最新，防止读到旧任务） */
    @Select("select id, admin_id, user_id, opt, task_time, state from task " +
            "where user_id = #{userId} and task_time = #{taskTime} order by id desc limit 1")
    TaskPO queryByUserAndDay(@Param("userId") Long userId, @Param("taskTime") LocalDateTime taskTime);


    @Select("select id, admin_id, user_id, opt, task_time, state from task where id = #{id} limit 1")
    TaskPO queryById(@Param("id") Long id);

    /** 学习活跃度：按天统计完成任务数（单表 group by，无 join） */
    @Select("select date_format(task_time, '%Y-%m-%d') as day, ifnull(sum(finished_count), 0) as cnt " +
            "from task_finished where user_id = #{userId} and state = 0 and task_time >= #{startTime} " +
            "group by date_format(task_time, '%Y-%m-%d') order by day asc")
    List<ActivityDayVO> queryActiveDays(@Param("userId") Long userId, @Param("startTime") LocalDateTime startTime);

    /** 学生端·回写每日任务完成情况（uk_tf_task 幂等：绝对值覆盖，重复上报不累加） */
    @Insert("insert into task_finished(task_id, user_id, task_time, finished_count, state) " +
            "values (#{taskId}, #{userId}, #{taskTime}, #{finishedCount}, 0) " +
            "on duplicate key update finished_count = values(finished_count), state = 0")
    int upsertFinished(@Param("taskId") Long taskId, @Param("userId") Long userId,
                       @Param("taskTime") LocalDateTime taskTime, @Param("finishedCount") Integer finishedCount);


    /** 幂等 upsert：uk_task_user_day 冲突时整包覆盖 opt（重复发布=覆盖草稿，不按 rows 判错） */
    @Insert("insert into task(admin_id, user_id, opt, task_time, state) " +
            "values (#{adminId}, #{userId}, #{opt}, #{taskTime}, 0) " +
            "on duplicate key update admin_id = values(admin_id), opt = values(opt), state = 0")
    int upsert(TaskPO po);

    /** 该管理员关联的全部学生（禁用的不发） */
    @Select("select id from user where admin_id = #{adminId} and state != 2 order by id")
    List<Long> queryUserIdsByAdmin(@Param("adminId") Long adminId);

    /** 学生归属校验：mode=one 时确认 userId 确实挂在当前管理员名下 */
    @Select("select count(1) from user where id = #{userId} and admin_id = #{adminId}")
    int countUserByAdmin(@Param("userId") Long userId, @Param("adminId") Long adminId);

    /** 当日完成个数（没写过 task_finished 时为 0） */
    @Select("select coalesce(finished_count, 0) from task_finished where task_id = #{taskId} limit 1")
    Integer queryFinishedCount(@Param("taskId") Long taskId);
}
