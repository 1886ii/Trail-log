package org.example.trai.controller.user;

import jakarta.annotation.Resource;
import org.example.trai.annotation.ModuleAccess;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.enmus.UserAccessTier;
import org.example.trai.entity.DTO.TaskFinishDTO;
import org.example.trai.entity.VO.ActivityDayVO;
import org.example.trai.entity.VO.TaskVO;
import org.example.trai.interceptor.UserLoginInterceptor;
import org.example.trai.service.TaskService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 学生端每日任务：今天的任务列表 + 单条任务详情（记录类，0 档可用 → 不加 @ModuleAccess） */
@ModuleAccess(UserAccessTier.ALL_BUT_SUBJECT)
@RestController
@RequestMapping("/user/task")
public class UserTaskController {

    @Resource
    private TaskService taskService;

    /** 回写每日任务完成情况（完成环 / 活跃度热力图的数据源），绝对值幂等 */
    @PostMapping("/finish")
    public Return<Boolean> finish(@RequestBody TaskFinishDTO dto) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        if (!taskService.finish(userId, dto)) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(true, Codes.SUCCESS_NORMAL);
    }

    /** 学习活跃度（个人页热力图）：最近 days 天每天完成任务数，缺省 182 天 */
    @GetMapping("/active_days")
    public Return<List<ActivityDayVO>> activeDays(@RequestParam(required = false) Integer days) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(taskService.activeDays(userId, days), Codes.SUCCESS_NORMAL);
    }


    /** 今天的任务（没发布过返回 data=null，前端回落本地演示数据） */
    @GetMapping("/today")
    public Return<TaskVO> today() {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(taskService.today(userId), Codes.SUCCESS_NORMAL);
    }

    /** 任务详情：?id= 只能看自己的 */
    @GetMapping("/detail")
    public Return<TaskVO> detail(@RequestParam Long id) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null || id == null) return Return.fail(null, Codes.FAIL_NORMAL);
        TaskVO vo = taskService.detail(userId, id);
        return vo == null ? Return.fail(null, Codes.FAIL_NORMAL)
                          : Return.success(vo, Codes.SUCCESS_NORMAL);
    }
}
