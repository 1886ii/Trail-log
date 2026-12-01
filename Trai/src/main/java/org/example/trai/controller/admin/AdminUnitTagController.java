package org.example.trai.controller.admin;

import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.DTO.UnitTagAddDTO;
import org.example.trai.entity.VO.UnitListByVocabIdVO;
import org.example.trai.entity.VO.UnitTagAddResVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.service.UnitTagService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/unit_tag")
public class AdminUnitTagController {
    @Resource
    private UnitTagService unitTagService;

    @PostMapping("/add")
    public Return<UnitTagAddResVO> addUnit(@RequestBody UnitTagAddDTO unitTagAddDTO) {
        if (AdminLoginInterceptor.current().getId() == null || unitTagAddDTO == null || !StringUtils.hasLength(unitTagAddDTO.getUnitName())
                || unitTagAddDTO.getVocabId() == null || unitTagAddDTO.getVocabId() <= 0) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(unitTagService.addUnit(unitTagAddDTO), Codes.SUCCESS_NORMAL);
    }

    @GetMapping("/unit_list")
    public Return<List<UnitListByVocabIdVO>> getUnitsByVocabId(Long vocabId) {
        if (AdminLoginInterceptor.current().getId() == null || vocabId == null || vocabId <= 0) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(unitTagService.getUnitsByVocabId(vocabId), Codes.SUCCESS_NORMAL);
    }
}
