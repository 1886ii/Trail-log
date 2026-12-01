package org.example.trai.mapper;

import jakarta.annotation.Resource;
import org.example.trai.entity.PO.ProblemTypePO;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ProblemTypeMapperTest {
    @Resource
    private ProblemTypeMapper problemTypeMapper;

    @Test
    void queryAll() {
        System.out.println(problemTypeMapper.queryAll());
    }

    @Test
    void insert() {
        ProblemTypePO po = new ProblemTypePO();
        po.setTypeName("材料题");
        problemTypeMapper.insert(po);
    }
}