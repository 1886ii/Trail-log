package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VocabWordPO {
    private Long id;
    private Long vocabId;
    private Long wordId;
    private Long unitTagId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer state;
}
