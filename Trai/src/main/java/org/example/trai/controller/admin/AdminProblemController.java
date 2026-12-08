package org.example.trai.controller.admin;

import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.DTO.KnowledgeTagAddDTO;
import org.example.trai.entity.DTO.ProblemAddDTO;
import org.example.trai.entity.DTO.ProblemListDTO;
import org.example.trai.entity.DTO.ProblemUpdateDTO;
import org.example.trai.entity.VO.KnowledgeTagVO;
import org.example.trai.entity.VO.ProblemAttemptVO;
import org.example.trai.entity.VO.ProblemListVO;
import org.example.trai.entity.VO.ProblemTypeVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.mapper.TaskMapper;
import org.example.trai.service.ProblemService;
import org.example.trai.service.TaskService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/admin/problem")
public class AdminProblemController {
    @Resource
    private ProblemService problemService;

    @Resource
    private TaskMapper taskMapper;

    @GetMapping("/problem_types")
    public Return<List<ProblemTypeVO>> getProblemTypes() {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(problemService.getProblemTypes(), Codes.SUCCESS_NORMAL);
    }

    /** 管理端·作答历史（作答历史页）：查指定学生最近 days 天的作答流水（含题面/作答/答案/解析/得分）。
     *  userId 必须是当前管理员关联的学生，否则返回空（归属校验）。days 缺省 90，传 0 不限。 */
    @GetMapping("/records")
    public Return<List<ProblemAttemptVO>> records(@RequestParam Long userId,
                                                  @RequestParam(required = false, defaultValue = "90") Integer days) {
        Long adminId = AdminLoginInterceptor.current().getId();
        if (adminId == null || userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        /* 归属校验：只查自己关联的学生，防越权 */
        if (taskMapper.countUserByAdmin(userId, adminId) == 0) {
            return Return.success(new ArrayList<>(), Codes.SUCCESS_NORMAL);
        }
        int d = days == null ? 90 : Math.max(0, days);
        return Return.success(problemService.historyAttempts(userId, d), Codes.SUCCESS_NORMAL);
    }


    /** 管理端·编辑任务回显：按 id 批量取题（含类型/知识点/科目名；ids=1,2,3 逗号分隔） */
    @GetMapping("/by_ids")
    public Return<List<ProblemListVO>> byIds(@RequestParam(required = false) String ids) {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        if (!StringUtils.hasLength(ids)) return Return.success(new ArrayList<>(), Codes.SUCCESS_NORMAL);
        List<Long> idList = new ArrayList<>();
        for (String s : ids.split(",")) {
            try {
                Long n = Long.valueOf(s.trim());
                if (n != null && !idList.contains(n)) idList.add(n);
            } catch (NumberFormatException ignore) { /* 非数字片段跳过 */ }
        }
        if (idList.isEmpty()) return Return.success(new ArrayList<>(), Codes.SUCCESS_NORMAL);
        return Return.success(problemService.listVOByIds(idList), Codes.SUCCESS_NORMAL);
    }





    @PostMapping("/add_knowledge_tag")
    public Return<KnowledgeTagVO> addKnowledgeTag(@RequestBody KnowledgeTagAddDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null || dto == null
                || dto.getSubjectId() == null
                || !StringUtils.hasLength(dto.getTagName())) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.addKnowledgeTag(dto), Codes.SUCCESS_NORMAL);
    }


    @GetMapping("/knowledge_tags")
    public Return<List<KnowledgeTagVO>> getKnowledgeTags(@RequestParam(required = false)Long subjectId) {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(problemService.getKnowledgeTags(subjectId), Codes.SUCCESS_NORMAL);

    }

    @PostMapping("/update_problem")
    public Return<Boolean> updateProblem(@RequestBody ProblemUpdateDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null || dto == null || dto.getId() == null
                || dto.getSubjectId() == null || dto.getProblemTypeId() == null
                || !StringUtils.hasLength(dto.getProblem())) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.updateProblem(dto), Codes.SUCCESS_NORMAL);
    }


    @PostMapping("/upload")
    public Return<String> uploadProblemImg(@RequestParam("file") MultipartFile file) {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        String url = problemService.uploadImg(file);
        return url == null ? Return.fail(null, Codes.FAIL_NORMAL)
                : Return.success(url, Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/add_problem")
    public Return<Boolean> addProblem(@RequestBody ProblemAddDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null || dto == null
                || dto.getSubjectId() == null || dto.getProblemTypeId() == null
                || !StringUtils.hasLength(dto.getProblem())) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.addProblem(dto), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/list")
    public Return<List<ProblemListVO>> list(@RequestBody ProblemListDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(problemService.getProblemList(dto == null ? new ProblemListDTO() : dto),
                Codes.SUCCESS_NORMAL);
    }


}
