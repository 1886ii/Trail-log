package org.example.trai.service;

import jakarta.annotation.Resource;
import org.example.trai.entity.DTO.SubjectAddDTO;
import org.example.trai.entity.PO.SubjectPO;
import org.example.trai.entity.VO.SubjectAddResVO;
import org.example.trai.entity.VO.SubjectGetVO;
import org.example.trai.mapper.SubjectMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SubjectService {
    @Resource
    private SubjectMapper subjectMapper;

    public List<SubjectGetVO> getSubjectList() {
        List<SubjectPO> subjectPOS = subjectMapper.queryAll();

        return subjectPOS.stream()
                .map(po -> {
                    SubjectGetVO vo = new SubjectGetVO();
                    BeanUtils.copyProperties(po, vo);
                    return vo;
                })
                .toList();
    }

    public SubjectAddResVO addSubject(SubjectAddDTO subjectAddDTO) {
        SubjectAddResVO vo = new SubjectAddResVO();
        SubjectPO po = new SubjectPO();
        BeanUtils.copyProperties(subjectAddDTO, po);
        int insert = subjectMapper.insert(po);
        if (insert != 1) return vo;

        vo.setId(po.getId());
        vo.setSubjectName(subjectAddDTO.getSubjectName());
        return vo;
    }
}
