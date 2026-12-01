package org.example.trai.controller.admin;

import jakarta.annotation.Resource;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.DTO.*;
import org.example.trai.entity.VO.VocabListVO;
import org.example.trai.entity.VO.WordAddResVO;
import org.example.trai.entity.VO.WordListVO;
import org.example.trai.interceptor.AdminLoginInterceptor;
import org.example.trai.service.WordService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/word")
public class AdminWordController {
    @Resource
    private WordService wordService;

    @PostMapping("/add_vocab")
    public Return<Boolean> addVocab(@RequestBody VocabAddDTO vocabAddDTO) {
        if (AdminLoginInterceptor.current().getId() == null || vocabAddDTO == null
                || !StringUtils.hasLength(vocabAddDTO.getDescription())
                || !StringUtils.hasLength(vocabAddDTO.getVocabName())
                || vocabAddDTO.getGrade() == null) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(wordService.addVocab(vocabAddDTO), Codes.SUCCESS_NORMAL);
    }

    @GetMapping("/vocabs")
    public Return<List<VocabListVO>> getVocabs() {
        if (AdminLoginInterceptor.current().getId() == null) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(wordService.getVocabs(), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/update_vocab")
    public Return<Boolean> addVocab(@RequestBody VocabUpdateDTO vocabUpdateDTO) {
        if (AdminLoginInterceptor.current().getId() == null || vocabUpdateDTO == null || vocabUpdateDTO.getId() == null || vocabUpdateDTO.getId() <= 0)
            return Return.fail(null, Codes.FAIL_NORMAL);

        if (!StringUtils.hasLength(vocabUpdateDTO.getDescription()) && !StringUtils.hasLength(vocabUpdateDTO.getVocabName()) && vocabUpdateDTO.getGrade() == null) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(wordService.updateVocab(vocabUpdateDTO), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/add_word")
    public Return<WordAddResVO> addWord(@RequestBody WordAddDTO wordAddDTO) {
        if (AdminLoginInterceptor.current().getId() == null
                || wordAddDTO == null
                || !StringUtils.hasLength(wordAddDTO.getWord())
                || !StringUtils.hasLength(wordAddDTO.getMeaning())
                || !StringUtils.hasLength(wordAddDTO.getPhonetic())
                || !StringUtils.hasLength(wordAddDTO.getSentence())) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(wordService.addWord(wordAddDTO), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/add_mount")
    public Return<Boolean> addMount(@RequestBody MountAddDTO mountAddDTO) {
        if (AdminLoginInterceptor.current().getId() == null
                || mountAddDTO == null
                || mountAddDTO.getUnitTagId() == null || mountAddDTO.getUnitTagId() <= 0
                || mountAddDTO.getVocabId() == null || mountAddDTO.getVocabId() <= 0
                || mountAddDTO.getWordId() == null || mountAddDTO.getWordId() <= 0) return Return.fail(null, Codes.FAIL_NORMAL);
        return Return.success(wordService.addMount(mountAddDTO), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/word_list")
    public Return<List<WordListVO>> getWordsByVocabIdAndUnitTagId(@RequestBody WordListDTO wordListDTO) {
        if (AdminLoginInterceptor.current().getId() == null || wordListDTO == null || wordListDTO.getVocabId() == null) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(wordService.getWordsByVocabIdAndUnitTagId(wordListDTO), Codes.SUCCESS_NORMAL);
    }

    @PostMapping("/update_word")
    public Return<Boolean> updateWord(@RequestBody WordUpdateDTO wordUpdateDTO) {
        if (AdminLoginInterceptor.current().getId() == null
                || wordUpdateDTO == null
                || wordUpdateDTO.getId() == null || wordUpdateDTO.getId() <= 0) return Return.fail(null, Codes.FAIL_NORMAL);

        if (!StringUtils.hasLength(wordUpdateDTO.getWord())
                && !StringUtils.hasLength(wordUpdateDTO.getPhonetic())
                && !StringUtils.hasLength(wordUpdateDTO.getMeaning())
                && !StringUtils.hasLength(wordUpdateDTO.getSentence())) return Return.fail(null, Codes.FAIL_NORMAL);

        return Return.success(wordService.updateWord(wordUpdateDTO), Codes.SUCCESS_NORMAL);
    }

}
