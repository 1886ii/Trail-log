package org.example.trai.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.example.trai.entity.PO.VocabWordPO;

import java.util.List;

@Mapper
public interface VocabWordMapper {
    int insertOne(VocabWordPO vocabWordPO);
    List<Long> queryWordIds(@Param("vocabId") Long vocabId, @Param("unitTagId") Long unitTagId);
}
