package org.example.trai.entity.VO;


import lombok.Data;

/** 学生端作文任务卡（列表项） */
@Data
public class EssayTaskVO {
    private Long essayId;
    private Long problemId;
    private String title;
    private String subjectName;
    private String dueTime;
    private Integer minWords;
    private Integer enableGuide;

    /** todo 待写 / audit 已提交待审核 / done 已通过 / closed 已截止 */
    private String state;
    private Integer step;
    private Integer score;
    /** 未提交且已到点为 true：不可再写/提交 */
    private Boolean closed;
}
