package org.example.trai.service;

import jakarta.annotation.Resource;
import org.example.trai.entity.DTO.UnitTagAddDTO;
import org.example.trai.entity.PO.UnitTagPO;
import org.example.trai.entity.VO.UnitListByVocabIdVO;
import org.example.trai.entity.VO.UnitTagAddResVO;
import org.example.trai.entity.VO.VocabListVO;
import org.example.trai.mapper.UnitTagMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class UnitTagService {
    @Resource
    private UnitTagMapper unitTagMapper;


    public UnitTagAddResVO addUnit(UnitTagAddDTO unitTagAddDTO) {
        UnitTagPO po = new UnitTagPO();
        BeanUtils.copyProperties(unitTagAddDTO, po);

        UnitTagAddResVO vo = new UnitTagAddResVO();
        int res = unitTagMapper.insert(po);
        if (res != 1) return vo;

        BeanUtils.copyProperties(po, vo);
        return vo;
    }

    public List<UnitListByVocabIdVO> getUnitsByVocabId(Long vocabId) {
        List<UnitListByVocabIdVO> res = new ArrayList<>();
        List<UnitTagPO> unitTagPOS = unitTagMapper.queryByVocabId(vocabId);

        return unitTagPOS.stream()
                .map(po -> {
                    UnitListByVocabIdVO vo = new UnitListByVocabIdVO();
                    BeanUtils.copyProperties(po, vo);
                    return vo;
                })
                .toList();
    }
}
