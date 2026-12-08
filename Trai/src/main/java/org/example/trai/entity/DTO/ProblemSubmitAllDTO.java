package org.example.trai.entity.DTO;

import lombok.Data;

import java.util.List;

/**
 * 学生端·整体提交（一次交一个题组的全部小题）
 * items 每项 = 一次单题提交（problemId + submit JSON），服务端逐题判分逐条落库。
 */
@Data
public class ProblemSubmitAllDTO {
    /** 题组 id（前端 blockId，如 sv9），报告页分组用；可选 */
    private String blockId;
    private List<Item> items;

    @Data
    public static class Item {
        private Long problemId;      // problem.id（子题也是 problem 表一行，用子题 id）
        private String submit;       // JSON 原文 {ans, ms, from, ...}
    }
}
