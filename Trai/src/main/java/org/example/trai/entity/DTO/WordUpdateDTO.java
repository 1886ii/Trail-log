package org.example.trai.entity.DTO;


import lombok.Data;

@Data
public class WordUpdateDTO {
    private Long id;
    private String word;
    private String phonetic;
    private String meaning;
    private String sentence;
}
