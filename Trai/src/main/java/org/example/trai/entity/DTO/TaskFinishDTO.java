package org.example.trai.entity.DTO;

/** 学生端·回写每日任务完成情况（POST /user/task/finish） */
public class TaskFinishDTO {
    private Long taskId;            // task 主键（一人一天一行，即当天那行）
    private Integer finishedCount;  // 当天已完成条目数（绝对值幂等，重复上报不累加）

    public Long getTaskId() { return taskId; }
    public void setTaskId(Long taskId) { this.taskId = taskId; }

    public Integer getFinishedCount() { return finishedCount; }
    public void setFinishedCount(Integer finishedCount) { this.finishedCount = finishedCount; }
}
