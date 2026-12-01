package org.example.trai.entity.DTO;

import lombok.Data;

@Data
public class SubProblemDTO {
    private Long problemTypeId;
    private Integer score;
    private String problem;
    private String options;
    private String photo;
    private String answer;
    private String scorePoints;
    private String analysis;
}
