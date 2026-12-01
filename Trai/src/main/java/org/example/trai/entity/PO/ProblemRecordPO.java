package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

/** 作文作答/批改记录（复用现有 problem_record 表） */
@Data
public class ProblemRecordPO {
    private Long id;
    private Long userId;
    private Long problemId;
    private String submit;           // JSON：文本或图片 id
    private LocalDateTime submitTime;
    private Integer aiScore;         // 0 表示未评
    private String aiComment;
    private LocalDateTime aiTime;
    private Integer rescore;         // 0 表示未人工复核
    private String recomment;
    private LocalDateTime recommentTime;
    private Integer state;
}
