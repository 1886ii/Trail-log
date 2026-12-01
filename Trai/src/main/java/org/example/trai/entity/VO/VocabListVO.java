package org.example.trai.entity.VO;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VocabListVO {
    private Long id;
    private String vocabName;
    private Integer grade;
    private String description;
    private LocalDateTime createTime;
}
