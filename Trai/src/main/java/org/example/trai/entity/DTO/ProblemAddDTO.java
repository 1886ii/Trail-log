package org.example.trai.entity.DTO;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class ProblemAddDTO {
    private Long subjectId;
    private Long problemTypeId;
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
    private List<SubProblemDTO> subProblemDTOS;
}
