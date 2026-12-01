package org.example.trai.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.example.trai.entity.PO.UnitTagPO;

import java.util.List;

@Mapper
public interface UnitTagMapper {
    int insert(UnitTagPO unitTagPO);
    List<UnitTagPO> queryByVocabId(Long vocabId);
}
