package org.example.trai.service;


import jakarta.annotation.Resource;
import org.example.trai.entity.DTO.TaskTypeAddDTO;
import org.example.trai.entity.PO.TaskTypePO;
import org.example.trai.entity.VO.TaskTypeVO;
import org.example.trai.mapper.TaskTypeMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class TaskTypeService {
    @Resource
    private TaskTypeMapper taskTypeMapper;

    public List<TaskTypeVO> list() {
        return taskTypeMapper.queryAll().stream().map(po -> {
            TaskTypeVO vo = new TaskTypeVO();
            BeanUtils.copyProperties(po, vo);
            return vo;
        }).toList();
    }

    public TaskTypeVO add(TaskTypeAddDTO dto) {
        // 同名幂等：uk_tt_name 是最后兜底，重复点新增直接返回已有，不插新行
        TaskTypePO exists = taskTypeMapper.queryByName(dto.getTaskName());
        if (exists != null) {
            TaskTypeVO vo = new TaskTypeVO();
            BeanUtils.copyProperties(exists, vo);
            return vo;
        }
        TaskTypePO po = new TaskTypePO();
        po.setTaskName(dto.getTaskName());
        po.setState(0);
        taskTypeMapper.insert(po);          // useGeneratedKeys 回填 id
        TaskTypeVO vo = new TaskTypeVO();
        BeanUtils.copyProperties(po, vo);
        return vo;
    }
}

