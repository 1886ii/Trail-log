package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

/** 佳作库（学生入选 + 手动录入范文），正文是快照，不引用 submit */
@Data
public class FeaturedPO {
    private Long id;
    private Integer sourceType;      // 1学生作文入选 2手动录入范文
    private Long recordId;           // 来源 problem_record.id，手录为 null
    private Long problemId;          // 来源题目 id 冗余便于展示
    private String title;
    private String author;
    private String content;          // 正文快照
    private Integer wordCount;
    private String recommend;        // 推荐语/点评
    private String tags;             // JSON 数组 List<String>
    private Integer state;           // 0正常 -1移出
    private LocalDateTime createTime;
}
