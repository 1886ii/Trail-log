package org.example.trai.entity.VO;

import lombok.Data;

import java.util.List;

/** 学生端佳作卡 */
@Data
public class FeaturedVO {
    private Long id;
    private String title;
    private String author;
    private String content;          // 正文快照（全文）
    private Integer wordCount;
    private String recommend;        // 点评
    private List<String> tags;       // 标签数组
    private String cat;              // 分类 = tags[0]，无则空串
    private String createTime;
}
