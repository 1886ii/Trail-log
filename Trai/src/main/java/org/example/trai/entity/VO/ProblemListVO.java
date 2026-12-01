package org.example.trai.entity.VO;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class ProblemListVO {
    private Long id;
    private String subjectName;      // Service 里用 subjectService.getSubjectList() 建 Map 组装，不 join
    private String problemTypeName;  // 同理 getProblemTypes() 建 Map
    private String knowledgeTagName; // 同理 getKnowledgeTags(null) 建 Map
    private Integer grade;
    private Integer difficultyLevel;
    private Integer score;
    private String problem;
    private String options;          // JSON 字符串原样回，前端 parse
    private String photo;
    private String answer;
    private String scorePoints;
    private String analysis;
    private String subProblemIds;    // 父题回子题 id 数组 JSON，前端需要详情时按 ids 再查
    private LocalDateTime createTime;
    private List<ProblemListVO> subProblems;   // T4 父题才有，其它题型为 null
}

