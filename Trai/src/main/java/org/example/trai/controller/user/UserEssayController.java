package org.example.trai.controller.user;

import jakarta.annotation.Resource;
import org.example.trai.annotation.ModuleAccess;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.enmus.UserAccessTier;
import org.example.trai.entity.DTO.EssaySubmitDTO;
import org.example.trai.entity.VO.EssayDetailVO;
import org.example.trai.entity.VO.EssayTaskVO;
import org.example.trai.entity.VO.FeaturedVO;
import org.example.trai.interceptor.UserLoginInterceptor;
import org.example.trai.service.EssayService;
import org.example.trai.service.FeaturedService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@ModuleAccess(UserAccessTier.ALL_BUT_SUBJECT)
/** 学生端作文模块（独立模块，不挂每日任务钩子） */
@RestController
@RequestMapping("/user/essay")
public class UserEssayController {
    @Resource private EssayService essayService;
    @Resource private FeaturedService featuredService;

    /** 作文任务列表 */
    @GetMapping("/list")
    public Return<List<EssayTaskVO>> list() {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(essayService.myTasks(userId), Codes.SUCCESS_NORMAL);
    }

    /** 作文详情：?essayId= */
    @GetMapping("/detail")
    public Return<EssayDetailVO> detail(@RequestParam Long essayId) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null || essayId == null) return Return.fail(null, Codes.FAIL_NORMAL);
        EssayDetailVO vo = essayService.detail(userId, essayId);
        return vo == null ? Return.fail(null, Codes.FAIL_NORMAL) : Return.success(vo, Codes.SUCCESS_NORMAL);
    }

    /** 提交作文（AI 审核 TODO） */
    @PostMapping("/submit")
    public Return<Long> submit(@RequestBody EssaySubmitDTO dto) {
        Long userId = UserLoginInterceptor.current().getId();
        if (userId == null || dto == null || dto.getEssayId() == null
                || !StringUtils.hasLength(dto.getSubmit())) return Return.fail(null, Codes.FAIL_NORMAL);
        Long recordId = essayService.submit(userId, dto);
        return recordId == null ? Return.fail(null, Codes.FAIL_NORMAL)
                                : Return.success(recordId, Codes.SUCCESS_NORMAL);
    }

    /** 佳作库 */
    @GetMapping("/featured")
    public Return<List<FeaturedVO>> featured() {
        if (UserLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(featuredService.list(), Codes.SUCCESS_NORMAL);
    }
}
