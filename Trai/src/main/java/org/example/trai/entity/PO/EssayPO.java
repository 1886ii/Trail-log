package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

/** 作文任务状态表（题目本体在 problem 表，本表只管发布/status） */
@Data
public class EssayPO {
    private Long id;
    private Long problemId;          // 作文题 = problem 表简答类型
    private Long adminId;            // 发布管理员
    private LocalDateTime dueTime;   // 截止时间
    private Integer minWords;        // 最低字数 0 不限
    private Integer enableGuide;     // 写作引导 1开 0关
    private String userIds;          // JSON 快照 List<Long>，null/空=全体；永不进 WHERE
    private Integer state;           // 0草稿 1进行中 2已结束 -1删除
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
