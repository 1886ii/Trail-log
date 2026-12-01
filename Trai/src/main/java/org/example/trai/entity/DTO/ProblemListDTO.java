package org.example.trai.entity.DTO;


import lombok.Data;

@Data
public class ProblemListDTO {
    private Long subjectId;        // 学科，不传=全部
    private Integer grade;         // 0~24，不传=全部
    private Integer problemTypeId; // 1选择/2填空/3简答/4材料，不传=全部
    private Long knowledgeTagId;   // 知识点标签，不传=全部
    private String keyword;        // 题干模糊搜索，不传=不过滤
    private Integer pageNum;       // 默认 1
    private Integer pageSize;      // 默认 50
}
