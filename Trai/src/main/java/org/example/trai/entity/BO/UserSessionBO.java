package org.example.trai.entity.BO;

import lombok.Data;

@Data
public class UserSessionBO {
    private Long id;
    private String account;
    private String nickname;
    private Integer userAccess;
    private Integer state;      // ← 新增：0未激活 1已激活 2禁用，拦截器用
    private String avatar;
    private Integer grade;
}
