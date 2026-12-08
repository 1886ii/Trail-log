package org.example.trai.entity.VO;

/**
 * 学习活跃度·单日作答次数（个人页热力图，一天一格）
 * day   = yyyy-MM-dd
 * cnt   = 当天作答次数（题目提交 + 作文提交都落 problem_record，一并计入）
 */
public class ActivityDayVO {
    private String day;
    private Long cnt;

    public String getDay() { return day; }
    public void setDay(String day) { this.day = day; }

    public Long getCnt() { return cnt; }
    public void setCnt(Long cnt) { this.cnt = cnt; }
}
