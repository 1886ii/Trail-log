package org.example.trai.entity.DTO;

/** 学生端·单词默写检测（POST /user/word/check） */
public class WordCheckDTO {
    private Long taskId;     // 可空：默认查当天任务
    private String word;     // 要默写的单词（须在当日任务快照里）
    private String input;    // 学生输入的拼写

    public Long getTaskId() { return taskId; }
    public void setTaskId(Long taskId) { this.taskId = taskId; }

    public String getWord() { return word; }
    public void setWord(String word) { this.word = word; }

    public String getInput() { return input; }
    public void setInput(String input) { this.input = input; }
}
