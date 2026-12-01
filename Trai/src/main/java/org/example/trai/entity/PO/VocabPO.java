package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VocabPO {
    private Long id;
    private String vocabName;
    private Integer grade;
    private String description;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer state;
}
