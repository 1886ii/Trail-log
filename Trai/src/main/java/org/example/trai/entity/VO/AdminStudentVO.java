package org.example.trai.entity.VO;

import lombok.Data;

/** 管理端学生选择器：从 user 表按 admin_id 查真实学生（禁用账号不返回） */
@Data
public class AdminStudentVO {
    private Long id;          // 数据库主键 —— 发布任务时 userId 就用这个
    private String nickname;
    private String account;
    private Integer grade;    // 1..24 学段编码（13/14 初一 … 17/18 初三）
    private Integer state;    // 0 未激活 / 1 激活 / 2 禁用（已过滤）
}
