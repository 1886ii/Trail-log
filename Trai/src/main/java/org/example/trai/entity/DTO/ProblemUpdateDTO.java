package org.example.trai.entity.DTO;


import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ProblemUpdateDTO extends ProblemAddDTO {
    private Long id;
}
