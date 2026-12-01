package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class KnowledgeTagPO {
    private Long id;
    private String tagName;
    private Long subjectId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer state;
}
