package org.example.trai.entity.DTO;

import lombok.Data;

/** 学生提交作文 */
@Data
public class EssaySubmitDTO {
    private Long essayId;            // essay.id，不是 problemId
    private String submit;           // JSON 字符串：文本直接传串，手写稿传图片 id 数组
}
