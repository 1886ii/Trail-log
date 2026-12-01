package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ProblemPO {
    private Long id;
    private Long problemTypeId;
    private Long subjectId;
    private Long knowledgeTagId;
    private Integer grade;
    private Integer difficultyLevel;
    private Integer score;
    private String problem;
    private String options;
    private String photo;
    private String answer;
    private String scorePoints;
    private String analysis;
    private String subProblemIds;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer state;
}
