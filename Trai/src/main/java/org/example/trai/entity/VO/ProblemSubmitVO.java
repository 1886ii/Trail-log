package org.example.trai.entity.VO;

import lombok.Data;

import java.util.Map;

/**
 * 学生端·提交判分结果（服务端算，前端自报的判分一律忽略）
 * result 结构：{ok, score, max, mode, marks?, hits?, miss?, requiredMiss, answered}
 *   mode = objective（客观题答案比对）| rubric（主观题采分点原型分，AI 接入后变 ai）
 */
@Data
public class ProblemSubmitVO {
    private Long problemId;
    private String typeName;        // 题型名（客观/主观判定依据，前端展示用）
    private Map<String, Object> result;
}
