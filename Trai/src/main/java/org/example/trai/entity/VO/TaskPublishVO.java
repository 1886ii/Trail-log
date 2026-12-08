package org.example.trai.entity.VO;

import lombok.Data;

/** 发布结果 */
@Data
public class TaskPublishVO {
    private String date;       // 任务日期 yyyy-MM-dd
    private Integer published; // 发给几个学生
}
