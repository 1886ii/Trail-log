package org.example.trai.entity.DTO;

import lombok.Data;

import java.util.Map;

/** 管理端发布每日任务：mode=one 只发给 userId；mode=all 发给该管理员关联的全部学生 */
@Data
public class TaskPublishDTO {
    private String date;              // yyyy-MM-dd，缺省今天
    private String mode;              // one / all（缺省 one）
    private Long userId;              // mode=one 时必填（必须是当前管理员关联的学生）
    private Map<String, Object> opt;  // k=任务类型名或id，v=对应任务（与 task 表 opt 列同构，整包覆盖）
}
