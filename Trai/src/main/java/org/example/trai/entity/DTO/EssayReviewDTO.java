package org.example.trai.entity.DTO;

import lombok.Data;

/** 管理端人工复核（AI 审核 TODO 占位，人工先能评分） */
@Data
public class EssayReviewDTO {
    private Long recordId;           // problem_record.id
    private Integer rescore;         // 人工分
    private String recomment;        // 人工评语
}
