package org.example.trai.controller.admin;

import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.DTO.EssayPublishDTO;
import org.example.trai.entity.DTO.EssayReviewDTO;
import org.example.trai.entity.DTO.FeaturedAddDTO;
import org.example.trai.entity.VO.AdminEssayVO;
import org.example.trai.entity.VO.FeaturedVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.service.EssayService;
import org.example.trai.service.FeaturedService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 管理端作文模块：列表 / 发布 / 状态 / 人工复核 / 佳作维护 */
@RestController
@RequestMapping("/admin/essay")
public class AdminEssayController {
    @Resource private EssayService essayService;
    @Resource private FeaturedService featuredService;

    /** 已发布作文任务列表（1 进行中 / 2 已结束，含题面科目名；每日任务「选已发布作文」下拉用） */
    @GetMapping("/list")
    public Return<List<AdminEssayVO>> list() {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(essayService.adminList(), Codes.SUCCESS_NORMAL);
    }

    /** 佳作库列表（管理端 essays.html 佳作库区渲染；与 /user/essay/featured 同一份 FeaturedService.list） */
    @GetMapping("/featured/list")
    public Return<List<FeaturedVO>> featuredList() {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(featuredService.list(), Codes.SUCCESS_NORMAL);
    }

    /** 发布作文（一题一任务，uk_essay_problem 幂等） */
    @PostMapping("/publish")
    public Return<Long> publish(@RequestBody EssayPublishDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null || dto == null) return Return.fail(null, Codes.FAIL_NORMAL);
        Long id = essayService.publish(AdminLoginInterceptor.current().getId(), dto);
        return id == null ? Return.fail(null, Codes.FAIL_NORMAL) : Return.success(id, Codes.SUCCESS_NORMAL);
    }

    /** 改任务状态：1进行 2结束 -1删除 */
    @PostMapping("/state")
    public Return<Boolean> changeState(@RequestParam Long id, @RequestParam Integer state) {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return essayService.changeState(id, state)
                ? Return.success(true, Codes.SUCCESS_NORMAL) : Return.fail(null, Codes.FAIL_NORMAL);
    }

    /** 人工复核（AI 审核 TODO 正式接入前，老师先手动评分） */
    @PostMapping("/review")
    public Return<Boolean> review(@RequestBody EssayReviewDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null || dto == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return essayService.review(dto)
                ? Return.success(true, Codes.SUCCESS_NORMAL) : Return.fail(null, Codes.FAIL_NORMAL);
    }

    /** 佳作库新增（学生入选 or 手录范文） */
    @PostMapping("/featured/add")
    public Return<Long> featuredAdd(@RequestBody FeaturedAddDTO dto) {
        if (AdminLoginInterceptor.current().getId() == null || dto == null) return Return.fail(null, Codes.FAIL_NORMAL);
        Long id = featuredService.add(dto);
        return id == null ? Return.fail(null, Codes.FAIL_NORMAL) : Return.success(id, Codes.SUCCESS_NORMAL);
    }

    /** 佳作移出（软删 state=-1） */
    @PostMapping("/featured/remove")
    public Return<Boolean> featuredRemove(@RequestParam Long id) {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);
        return featuredService.remove(id)
                ? Return.success(true, Codes.SUCCESS_NORMAL) : Return.fail(null, Codes.FAIL_NORMAL);
    }
}
