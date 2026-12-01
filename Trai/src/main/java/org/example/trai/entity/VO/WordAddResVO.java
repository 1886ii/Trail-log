package org.example.trai.entity.VO;

import lombok.Data;

@Data
public class WordAddResVO {
    private Long id;
    private String word;
    private String meaning;
    private String phonetic;
    private String sentence;
    private Long vocabId;
    private Long unitTagId;
}
