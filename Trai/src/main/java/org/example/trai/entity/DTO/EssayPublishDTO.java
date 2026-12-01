package org.example.trai.entity.DTO;

import lombok.Data;

import java.util.List;

/** 管理端发布作文：题目复用 problem 表已录好的简答/作文题 */
@Data
public class EssayPublishDTO {
    private Long problemId;          // 已录入的作文题 id
    private String dueTime;          // "2026-11-30 20:00:00"，后端格式化
    private Integer minWords;        // 0 不限
    private Integer enableGuide;     // 1 开 0 关
    private List<Long> userIds;      // 发布对象，null/空 = 全体
}
