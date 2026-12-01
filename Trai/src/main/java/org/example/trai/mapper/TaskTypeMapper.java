package org.example.trai.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.example.trai.entity.PO.TaskTypePO;

import java.util.List;

@Mapper
public interface TaskTypeMapper {
    @Select("select id, task_name, state from task_type where state = 0 order by id")
    List<TaskTypePO> queryAll();

    @Select("select id, task_name, state from task_type where task_name = #{taskName} limit 1")
    TaskTypePO queryByName(String taskName);

    @Insert("insert into task_type(task_name) values (#{taskName})")
    @Options(useGeneratedKeys = true, keyProperty = "id")   // insert 后回填 po.id
    int insert(TaskTypePO po);
}
