package org.example.trai.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.example.trai.entity.DTO.WordListDTO;
import org.example.trai.entity.PO.WordPO;

import java.util.List;

@Mapper
public interface WordMapper {
    int insertOneWord(WordPO wordPO);

    WordPO queryByWord(String word);

    List<WordPO> queryByIds(@Param("ids") List<Long> ids);

    int updateWord(WordPO po);

}
