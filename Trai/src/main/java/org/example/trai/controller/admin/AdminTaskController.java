package org.example.trai.controller.admin;

import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.BO.AdminSessionBO;
import org.example.trai.entity.DTO.TaskPublishDTO;
import org.example.trai.entity.VO.TaskPublishVO;
import org.example.trai.entity.VO.TaskVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.service.TaskService;
import org.springframework.web.bind.annotation.*;

/** 管理端每日任务：发布 + 查当天已发布（供管理端进页面回显，不用本地旧缓存） */
@RestController
@RequestMapping("/admin/task")
public class AdminTaskController {

    @Resource
    private TaskService taskService;

    /** 发布每日任务：mode=one 给当前学生 / mode=all 给该管理员关联的全部学生 */
    @PostMapping("/publish")
    public Return<TaskPublishVO> publish(@RequestBody TaskPublishDTO dto) {
        AdminSessionBO admin = AdminLoginInterceptor.current();
        if (admin == null || admin.getId() == null || dto == null
                || dto.getOpt() == null || dto.getOpt().isEmpty()) return Return.fail(null, Codes.FAIL_NORMAL);
        TaskPublishVO vo = taskService.publish(admin.getId(), dto);
        return vo == null ? Return.fail(null, Codes.FAIL_NORMAL)
                : Return.success(vo, Codes.SUCCESS_NORMAL);
    }

    /** 新增：查指定学生「今天」的任务。今天没发布 → data=null，前端按「今天还没发布」显示空草稿 */
    @GetMapping("/today")
    public Return<TaskVO> today(@RequestParam Long userId) {
        AdminSessionBO admin = AdminLoginInterceptor.current();
        if (admin == null || admin.getId() == null || userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(taskService.adminToday(admin.getId(), userId), Codes.SUCCESS_NORMAL);
    }
}
