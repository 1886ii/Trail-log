package org.example.trai.service;

import jakarta.annotation.Resource;
import org.example.trai.entity.DTO.*;
import org.example.trai.entity.PO.VocabPO;
import org.example.trai.entity.PO.VocabWordPO;
import org.example.trai.entity.PO.WordPO;
import org.example.trai.entity.VO.ExamsGetVO;
import org.example.trai.entity.VO.VocabListVO;
import org.example.trai.entity.VO.WordAddResVO;
import org.example.trai.entity.VO.WordListVO;
import org.example.trai.mapper.VocabMapper;
import org.example.trai.mapper.VocabWordMapper;
import org.example.trai.mapper.WordMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Service
public class WordService {
    @Resource
    private VocabMapper vocabMapper;

    @Resource
    private WordMapper wordMapper;

    @Resource
    private VocabWordMapper vocabWordMapper;


    public Boolean addVocab(VocabAddDTO vocabAddDTO) {
        VocabPO po = new VocabPO();
        BeanUtils.copyProperties(vocabAddDTO, po);
        return vocabMapper.insertOneVocab(po) == 1;
    }

    public List<VocabListVO> getVocabs() {
        List<VocabPO> vocabPOS = vocabMapper.queryAll();
        return vocabPOS.stream()
                .map(po -> {
                    VocabListVO vo = new VocabListVO();
                    BeanUtils.copyProperties(po, vo);
                    return vo;
                })
                .toList();
    }

    public Boolean updateVocab(VocabUpdateDTO vocabUpdateDTO) {
        return vocabMapper.updateVocab(vocabUpdateDTO) == 1;
    }


    @Transactional(rollbackFor = Exception.class)
    public WordAddResVO addWord(WordAddDTO wordAddDTO) {
        WordAddResVO vo = new WordAddResVO();
        // 0. 查询是否已经存在
        WordPO query = wordMapper.queryByWord(wordAddDTO.getWord());
        // 1. 添加单词表
        WordPO wordPO = new WordPO();
        BeanUtils.copyProperties(wordAddDTO, vo);
        if (query == null || query.getId() == null) {
            BeanUtils.copyProperties(wordAddDTO, wordPO);
            int insertOneWord = wordMapper.insertOneWord(wordPO);
            if (insertOneWord != 1) throw new RuntimeException("插入单词失败");
            if (wordPO.getId() == null) throw new RuntimeException("插入单词失败,id回填失败");
        }

        // 2. 添加word-vocab-unit关联
        VocabWordPO vocabWordPO = new VocabWordPO();
        BeanUtils.copyProperties(wordAddDTO, vocabWordPO);
        Long wordId = (query == null || query.getId() == null) ? wordPO.getId() : query.getId();
        vocabWordPO.setWordId(wordId);
        vo.setId(wordId);

        int insert = vocabWordMapper.insertOne(vocabWordPO);
        if (insert != 1) throw new RuntimeException("插入单词失败");

        return vo;
    }

    public Boolean addMount(MountAddDTO mountAddDTO) {
        VocabWordPO po = new VocabWordPO();
        BeanUtils.copyProperties(mountAddDTO, po);
        return vocabWordMapper.insertOne(po) == 1;
    }

    public List<WordListVO> getWordsByVocabIdAndUnitTagId(WordListDTO wordListDTO) {
        // 1. 根据vocabId 和 unitTagId 查询所有单词的ids
        List<Long> wordIds = vocabWordMapper.queryWordIds(wordListDTO.getVocabId(), wordListDTO.getUnitTagId());
        if (wordIds == null || wordIds.isEmpty()) return new ArrayList<>();
        // 2. 根据ids查询单词信息
        List<WordPO> wordList = wordMapper.queryByIds(wordIds);
        // 3. 组装返回的vos
        List<WordListVO> vos = new ArrayList<>(wordList.size());
        for (WordPO po : wordList) {
            WordListVO vo = new WordListVO();
            BeanUtils.copyProperties(po, vo);
            vos.add(vo);
        }
        return vos;
    }

    public Boolean updateWord(WordUpdateDTO wordUpdateDTO) {
        // 改了词名才查重（uk_word 唯一）；queryByWord 只回 id，比较 id 排除自己
        if (StringUtils.hasLength(wordUpdateDTO.getWord())) {
            WordPO query = wordMapper.queryByWord(wordUpdateDTO.getWord());
            if (query != null && query.getId() != null && !query.getId().equals(wordUpdateDTO.getId()))
                throw new RuntimeException("单词已存在");
        }
        WordPO po = new WordPO();
        BeanUtils.copyProperties(wordUpdateDTO, po);
        return wordMapper.updateWord(po) == 1;
    }

}
