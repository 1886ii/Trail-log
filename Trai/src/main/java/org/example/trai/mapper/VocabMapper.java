package org.example.trai.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.example.trai.entity.DTO.VocabUpdateDTO;
import org.example.trai.entity.PO.VocabPO;

import java.util.List;

@Mapper
public interface VocabMapper {
    int insertOneVocab(VocabPO vocabPO);
    List<VocabPO> queryAll();
    int updateVocab(VocabUpdateDTO vocabUpdateDTO);
}
