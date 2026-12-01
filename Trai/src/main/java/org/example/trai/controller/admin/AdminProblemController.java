package org.example.trai.controller.admin;

import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.DTO.KnowledgeTagAddDTO;
import org.example.trai.entity.DTO.ProblemAddDTO;
import org.example.trai.entity.DTO.ProblemListDTO;
import org.example.trai.entity.DTO.ProblemUpdateDTO;
import org.example.trai.entity.VO.KnowledgeTagVO;
import org.example.trai.entity.VO.ProblemListVO;
import org.example.trai.entity.VO.ProblemTypeVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.service.ProblemService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/admin/problem")
public class AdminProblemController {
    @Resource
    private ProblemService problemService;

    @GetMapping("/problem_types")
    public Return<List<ProblemTypeVO>> getProblemTypes() {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(problemService.getProblemTypes(), Codes.SUCCESS_NORMAL);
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
