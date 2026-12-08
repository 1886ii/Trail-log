package org.example.trai.entity.VO;

import lombok.Data;

import java.util.List;
import java.util.Map;

/** 每日任务（学生端列表/详情共用；items 保持发布时的顺序） */
@Data
public class TaskVO {
    private Long id;
    private String taskTime;                        // yyyy-MM-dd
    private Integer finishedCount;                  // task_finished.finished_count（当日已完成个数）
    private List<Map<String, Object>> items;        // opt JSON 解析后的任务明细
}
