package org.example.trai.controller.admin;

import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.DTO.UserAddDTO;
import org.example.trai.entity.VO.AdminStudentVO;
import org.example.trai.entity.VO.UserAddVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.service.UserService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/user")
public class AdminUserController {

    @Resource
    private UserService userService;

    /** 管理端右上角学生选择器 / 任务发布对象：查当前管理员关联的学生（数据库真源） */
    @GetMapping("/list")
    public Return<List<AdminStudentVO>> list() {
        Long adminId = AdminLoginInterceptor.current().getId();
        if (adminId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(userService.listByAdmin(adminId), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/add")
    public Return<UserAddVO> addUser(@RequestBody UserAddDTO userAddDTO) {
        if (AdminLoginInterceptor.current().getId() == null || userAddDTO == null) return Return.fail(null, Codes.FAIL_NORMAL);
        if (userAddDTO.getGrade() == null || userAddDTO.getGrade() <=0
                || userAddDTO.getGrade() >= 30 || !StringUtils.hasLength(userAddDTO.getAccount())
                || userAddDTO.getUserAccess() < 0 || userAddDTO.getUserAccess() >= 4) return Return.fail(null, Codes.FAIL_NORMAL);


        String password = userService.addUser(userAddDTO);

        return password != null ? Return.success(new UserAddVO(password), Codes.SUCCESS_NORMAL) : Return.fail(null, Codes.FAIL_NORMAL);
    }
}
