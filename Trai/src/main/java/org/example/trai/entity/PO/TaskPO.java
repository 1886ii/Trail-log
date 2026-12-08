package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

/** 每日任务（一人一天一行：uk_task_user_day；任务明细在 opt JSON，k=任务类型名/id，v=对应任务） */
@Data
public class TaskPO {
    private Long id;
    private Long adminId;
    private Long userId;
    private String opt;              // JSON 字符串（与 problem_record.submit 同口径，PO 不做 typeHandler）
    private LocalDateTime taskTime;  // 发布当天 00:00:00（按天去重靠这个约定）
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer state;
}
