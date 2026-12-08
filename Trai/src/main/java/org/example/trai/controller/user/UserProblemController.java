package org.example.trai.controller.user;

import jakarta.annotation.Resource;
import org.example.trai.annotation.ModuleAccess;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.enmus.UserAccessTier;
import org.example.trai.entity.DTO.ProblemListDTO;
import org.example.trai.entity.DTO.ProblemSubmitAllDTO;
import org.example.trai.entity.DTO.ProblemSubmitDTO;
import org.example.trai.entity.DTO.UserProblemByIdsDTO;
import org.example.trai.entity.PO.ProblemPO;
import org.example.trai.entity.VO.ActivityDayVO;
import org.example.trai.entity.VO.ProblemAttemptVO;
import org.example.trai.entity.VO.ProblemListVO;
import org.example.trai.entity.VO.ProblemSubmitVO;
import org.example.trai.interceptor.UserLoginInterceptor;
import org.example.trai.service.ProblemService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 学生端·题库与作答
 * ------------------------------------------------------------
 * · GET  /user/problem/daily    今日题目（查 task 表取当日布置的 qids → 查题面，一个接口返回）
 * · GET  /user/problem/list     题库列表（按学科/知识点/题型/年级/关键字筛选，分页）
 * · POST /user/problem/by_ids   按 id 批量取题面（练习/报告回查）
 * · POST /user/problem/submit   提交作答（幂等：一天一题一条）
 * · GET  /user/problem/records  今日作答流水（含题面）
 *
 * 权限：题目/练习属九科学科内容 → @ModuleAccess(ALL)（档位 3），与 UserExamsController 同档。
 * 题目按学生年级过滤：student.grade 与 problem.grade 同为 1~24 编码（0=不限）。
 */
@ModuleAccess(UserAccessTier.ALL_BUT_SUBJECT)
@RestController
@RequestMapping("/user/problem")
public class UserProblemController {
    @Resource private ProblemService problemService;

    /**
     * 今日题目：服务端查当天 task 表 → 取当日题目的 qids → 批量查题面 → 返回。
     * 学生端点「每日题目」只需这一个请求；student_id/日期全在服务端算，前端无法伪造。
     */
    @GetMapping("/daily")
    public Return<List<ProblemListVO>> daily() {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.dailyProblems(userId), Codes.SUCCESS_NORMAL);
    }


    /** 题库列表：年级取当前学生（Session 里有 grade），前端可覆盖 grade 字段 */
    @GetMapping("/list")
    public Return<List<ProblemListVO>> list(ProblemListDTO dto) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        ProblemListDTO q = dto == null ? new ProblemListDTO() : dto;
        if (q.getGrade() == null) q.setGrade(UserLoginInterceptor.current().getGrade());
        return Return.success(problemService.getProblemList(q), Codes.SUCCESS_NORMAL);
    }

    /** 作答历史（统一作答记录页）：当前学生最近 days 天的作答流水（含题面/作答/答案/解析/得分）。
     *  days 缺省 90 天，传 0 表示不限。student_id 取 session，前端无法伪造。 */
    @GetMapping("/history")
    public Return<List<ProblemAttemptVO>> history(@RequestParam(required = false, defaultValue = "90") Integer days) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        int d = days == null ? 90 : Math.max(0, days);
        return Return.success(problemService.historyAttempts(userId, d), Codes.SUCCESS_NORMAL);
    }


    /** 按 id 批量取题面：沿用 ProblemPO 原样回（options/answer/score_points 是 JSON 字符串） */
    @PostMapping("/by_ids")
    public Return<List<ProblemPO>> byIds(@RequestBody UserProblemByIdsDTO dto) {
        if (UserLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.byIds(dto == null ? null : dto.getIds()), Codes.SUCCESS_NORMAL);
    }

    /** 提交作答（一道题一提交）：服务端判分后落库，返回判分结果 */
    @PostMapping("/submit")
    public Return<ProblemSubmitVO> submit(@RequestBody ProblemSubmitDTO dto) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        ProblemSubmitVO vo = problemService.submit(userId, dto);
        if (vo == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(vo, Codes.SUCCESS_NORMAL);
    }

    /** 整体提交（一次交一个题组）：批量判分，逐题幂等落库 */
    @PostMapping("/submit_all")
    public Return<List<ProblemSubmitVO>> submitAll(@RequestBody ProblemSubmitAllDTO dto) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.submitAll(userId, dto), Codes.SUCCESS_NORMAL);
    }


    /** 今日作答流水（含题面），按 student_id + 当天聚合，前端无法伪造 */
    @GetMapping("/records")
    public Return<List<ProblemAttemptVO>> records() {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.todayAttempts(userId), Codes.SUCCESS_NORMAL);
    }
}
