package org.example.trai.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.example.trai.entity.PO.ProblemTypePO;

import java.util.List;

@Mapper
public interface ProblemTypeMapper {
    @Select("select id, type_name from problem_type")
    List<ProblemTypePO> queryAll();

    @Insert("insert into problem_type(type_name) values (#{typeName})")
    int insert(ProblemTypePO problemTypePO);
}
