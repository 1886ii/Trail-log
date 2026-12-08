package org.example.trai.entity.VO;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 学生端·作答流水（一条 = 学生一次提交，含题面回查结果）
 * 组装口径：problem_record 取提交 → problem 表批量回题面 → 三条单表查询建 Map 补名称，全程无 join。
 */
@Data
public class ProblemAttemptVO {
    private Long id;                  // problem_record.id
    private Long problemId;           // 题目 id
    private String submit;            // JSON 原文 {ans, ok, score, max, ms, from, subject, kp, qid}
    private LocalDateTime submitTime;

    /* 题面（回查 problem 表，可能 null = 题已从题库删除） */
    private String problem;           // 题干
    private String options;           // JSON 字符串
    private String answer;
    private String scorePoints;       // JSON 字符串
    private String analysis;
    private String subProblemIds;     // 材料题子题 id JSON
    private String subjectName;
    private String problemTypeName;
    private String knowledgeTagName;
}
