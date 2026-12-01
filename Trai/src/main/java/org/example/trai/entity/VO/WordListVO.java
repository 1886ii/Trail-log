package org.example.trai.entity.VO;

import lombok.Data;

@Data
public class WordListVO {
    private Long id;
    private String word;
    private String meaning;
    private String phonetic;
    private String sentence;
}
