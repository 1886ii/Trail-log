package org.example.trai.entity.DTO;

import lombok.Data;

@Data
public class WordAddDTO {
    private String word;
    private String meaning;
    private String phonetic;
    private String sentence;
    private Long vocabId;
    private Long unitTagId;
}
