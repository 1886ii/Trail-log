package org.example.trai.entity.VO;


import lombok.Data;

/** 管理端·已发布作文任务列表行（GET /admin/essay/list）：tasks.html 布置每日作文时「选已发布作文」下拉用 */
@Data
public class AdminEssayVO {
    private Long id;             // essay 表行 id（= essayRowId，移除连动 state 用）
    private Long problemId;      // 题库题 id（发布幂等键）
    private String title;        // 题干（problem.problem）
    private String subjectName;  // 科目名（语文/英语）
    private String dueTime;      // 截止时间 'yyyy-MM-dd HH:mm:ss'
    private Integer minWords;    // 最低字数 0 不限
    private Integer state;       // 1 进行中 2 已结束
}
