package org.example.trai.entity.VO;


import lombok.Data;

/** 学生端作文详情：题目本体 + 作文任务 + 我这次的作答 */
@Data
public class EssayDetailVO {
    private Long essayId;
    private Long problemId;
    private String title;
    private String subjectName;
    private String dueTime;
    private Integer minWords;
    private Integer enableGuide;
    private String scorePoints;
    private String analysis;

    private String state;            // todo / audit / done / closed
    private Integer step;
    private Integer score;
    private String submit;
    private String submitTime;
    private Integer aiScore;
    private String aiComment;
    private Integer rescore;
    private String recomment;

    /** 未提交且已到点为 true：前端只读、禁止提交 */
    private Boolean closed;
}

