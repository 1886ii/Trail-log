package org.example.trai.controller.admin;


import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.DTO.TaskTypeAddDTO;
import org.example.trai.entity.VO.TaskTypeVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.service.TaskTypeService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/task_type")
public class AdminTaskTypeController {
    @Resource
    private TaskTypeService taskTypeService;

    @GetMapping("/list")
    public Return<List<TaskTypeVO>> list() {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(taskTypeService.list(), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/add")
    public Return<TaskTypeVO> add(@RequestBody TaskTypeAddDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null || dto == null
                || !StringUtils.hasLength(dto.getTaskName())) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(taskTypeService.add(dto), Codes.SUCCESS_NORMAL);
    }
}
