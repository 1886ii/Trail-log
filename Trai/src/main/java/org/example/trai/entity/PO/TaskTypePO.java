package org.example.trai.entity.PO;


import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TaskTypePO {
    private Long id;
    private String taskName;
    private LocalDateTime createTime;
    private Integer state;
}
