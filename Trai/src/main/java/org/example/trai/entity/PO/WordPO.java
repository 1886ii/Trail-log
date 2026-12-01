package org.example.trai.entity.PO;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class WordPO {
    private Long id;
    private String word;
    private String meaning;
    private String phonetic;
    private String sentence;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer state;
}
