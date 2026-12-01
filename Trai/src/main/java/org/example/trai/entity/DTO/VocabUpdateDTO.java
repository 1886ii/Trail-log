package org.example.trai.entity.DTO;

import lombok.Data;

@Data
public class VocabUpdateDTO {
    private Long id;
    private String vocabName;
    private Integer grade;
    private String description;
}
