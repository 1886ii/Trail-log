package org.example.trai.entity.DTO;

import lombok.Data;

import java.util.List;

/** 学生端·按 id 批量取题面（报告页/练习页回查题面用；无 join，Mapper 已有 queryByIds） */
@Data
public class UserProblemByIdsDTO {
    private List<Long> ids;
}
