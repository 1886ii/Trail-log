package org.example.trai.controller.user;

import jakarta.annotation.Resource;
import org.example.trai.annotation.ModuleAccess;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.enmus.UserAccessTier;
import org.example.trai.entity.DTO.WordCheckDTO;
import org.example.trai.interceptor.UserLoginInterceptor;
import org.example.trai.service.TaskService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 学生端·单词默写检测
 * ------------------------------------------------------------
 * · POST /user/word/check   核对拼写（词必须在当日任务快照 opt.words 里）
 *
 * 词单来源：管理端发布任务时快照在 task.opt 的 words 数组（{w, mean, phon}），
 * 学生端只背这份清单；默写判定在服务端做（归一化比对，防伪造）。
 * 全部默写正确后由前端调用 POST /user/task/finish 结合 task_finished 记完成。
 */
@ModuleAccess(UserAccessTier.ALL_BUT_SUBJECT)
@RestController
@RequestMapping("/user/word")
public class UserWordController {

    @Resource
    private TaskService taskService;

    /** 默写检测：词不在任务里 → correct=false；拼写归一化比对（忽略大小写/首尾空格/连续空格） */
    @PostMapping("/check")
    public Return<Map<String, Object>> check(@RequestBody WordCheckDTO dto) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        Map<String, Object> r = taskService.checkWord(userId, dto);
        if (r == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(r, Codes.SUCCESS_NORMAL);
    }
}
