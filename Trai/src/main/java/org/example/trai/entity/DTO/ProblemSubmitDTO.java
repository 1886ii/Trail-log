package org.example.trai.entity.DTO;

import lombok.Data;

/**
 * 学生端·题目作答提交
 * submit 前端序列化 JSON：{ans, ok, score, max, ms, from, subject, kp, qid}
 *   —— 判分在原型期由前端 qbank.js 算，后端只做存储/转发；正式版接判分服务后改后端算。
 */
@Data
public class ProblemSubmitDTO {
    private Long problemId;      // problem.id（数字主键，正式版题目 id 统一用数字）
    private String submit;       // JSON 原文，见上
}
