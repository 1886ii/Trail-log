package org.example.trai.entity.DTO;

import lombok.Data;

import java.util.List;

/** 管理端手动录入范文 / 学生作文入选佳作库 */
@Data
public class FeaturedAddDTO {
    private Integer sourceType;      // 1学生入选 2手动录入
    private Long recordId;           // sourceType=1 时必填，2 时为 null
    private Long problemId;          // 来源题目，可空
    private String title;
    private String author;
    private String content;          // 正文快照
    private Integer wordCount;
    private String recommend;        // 推荐语/点评
    private List<String> tags;       // 标签数组
}
