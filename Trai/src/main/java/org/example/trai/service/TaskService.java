package org.example.trai.service;

import jakarta.annotation.Resource;
import org.example.trai.entity.DTO.TaskFinishDTO;
import org.example.trai.entity.DTO.TaskPublishDTO;
import org.example.trai.entity.DTO.WordCheckDTO;
import org.example.trai.entity.PO.TaskPO;
import org.example.trai.entity.VO.ActivityDayVO;
import org.example.trai.entity.VO.TaskPublishVO;
import org.example.trai.entity.VO.TaskVO;
import org.example.trai.mapper.TaskMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class TaskService {

    @Resource private TaskMapper taskMapper;
    @Resource private ObjectMapper objectMapper;   // Jackson 3：tools.jackson.databind.ObjectMapper


    /* ==================== 新增：管理端查指定学生当天任务 ====================
       归属校验：userId 必须是当前管理员关联的学生（countUserByAdmin），否则返回 null。
       复用学生端同款 voOf：opt JSON → items（保序），带 finishedCount。
       今天没发布 → queryByUserAndDay 返回 null → voOf(null) 返回 null。 */
    public TaskVO adminToday(Long adminId, Long userId) {
        if (userId == null || taskMapper.countUserByAdmin(userId, adminId) == 0) return null;
        return voOf(taskMapper.queryByUserAndDay(userId, LocalDate.now().atStartOfDay()));
    }


    /**
     * 学生端·回写任务完成情况：校验任务归属（只能回写自己的），
     * task_time 归一到当天 00:00（与 task 表按天去重约定同口径），幂等 upsert。
     */
    public boolean finish(Long userId, TaskFinishDTO dto) {
        if (dto == null || dto.getTaskId() == null || dto.getTaskId() <= 0) return false;
        int n = dto.getFinishedCount() == null ? 0 : Math.max(0, dto.getFinishedCount());
        TaskPO t = taskMapper.queryById(dto.getTaskId());
        if (t == null || !userId.equals(t.getUserId())) return false;
        taskMapper.upsertFinished(dto.getTaskId(), userId, LocalDate.now().atStartOfDay(), n);
        return true;
    }

    /** 学习活跃度（个人页热力图）：最近 days 天每天完成任务数，缺省 182 天、上限 366。 */
    public List<ActivityDayVO> activeDays(Long userId, Integer days) {
        int n = (days == null || days <= 0 || days > 366) ? 182 : days;
        return taskMapper.queryActiveDays(userId, LocalDate.now().minusDays(n).atStartOfDay());
    }


    /** 发布：mode=all 发给该管理员关联的全部学生（禁用不发），mode=one 只发给指定学生 */
    public TaskPublishVO publish(Long adminId, TaskPublishDTO dto) {
        // 日期解析失败一律回落今天，不让脏参数炸接口
        LocalDate date;
        try {
            date = StringUtils.hasLength(dto.getDate()) ? LocalDate.parse(dto.getDate()) : LocalDate.now();
        } catch (Exception e) {
            date = LocalDate.now();
        }
        LocalDateTime taskTime = date.atStartOfDay();

        String optJson;
        try {
            optJson = objectMapper.writeValueAsString(dto.getOpt() == null ? Map.of() : dto.getOpt());
        } catch (JacksonException e) {
            return null;
        }

        List<Long> targets;
        if ("all".equals(dto.getMode())) {
            targets = taskMapper.queryUserIdsByAdmin(adminId);
        } else {
            // mode=one：必须是自己关联的学生，别人的学生不许发
            if (dto.getUserId() == null || taskMapper.countUserByAdmin(dto.getUserId(), adminId) == 0) return null;
            targets = List.of(dto.getUserId());
        }
        if (targets.isEmpty()) return null;

        // 一人一行整包覆盖；published=人数（不按 upsert rows 计数：冲突时 rows=2 会虚报）
        for (Long uid : targets) {
            TaskPO po = new TaskPO();
            po.setAdminId(adminId);
            po.setUserId(uid);
            po.setOpt(optJson);
            po.setTaskTime(taskTime);
            taskMapper.upsert(po);
        }
        TaskPublishVO vo = new TaskPublishVO();
        vo.setDate(date.toString());
        vo.setPublished(targets.size());
        return vo;
    }

    /** 学生端：今天的任务（没有则返回 null，Controller 转 fail，前端回落本地演示） */
    public TaskVO today(Long userId) {
        return voOf(taskMapper.queryByUserAndDay(userId, LocalDate.now().atStartOfDay()));
    }

    /** 学生端：任务详情（只能看自己的） */
    public TaskVO detail(Long userId, Long id) {
        TaskPO po = taskMapper.queryById(id);
        if (po == null || !userId.equals(po.getUserId())) return null;
        return voOf(po);
    }

    /** opt JSON → items（LinkedHashMap 保序；解析失败给空列表不炸页面） */
    private TaskVO voOf(TaskPO po) {
        if (po == null) return null;
        TaskVO vo = new TaskVO();
        vo.setId(po.getId());
        vo.setTaskTime(po.getTaskTime() == null ? "" : po.getTaskTime().toLocalDate().toString());
        Integer finished = taskMapper.queryFinishedCount(po.getId());
        vo.setFinishedCount(finished == null ? 0 : finished);

        Map<String, Object> opt;
        try {
            opt = objectMapper.readValue(po.getOpt(), new TypeReference<Map<String, Object>>() {});
        } catch (JacksonException e) {
            opt = Map.of();
        }

        // opt.values() 是 Collection<Object>（每个值其实是 JSON 对象）。
        // 不能 new ArrayList<>(opt.values())：推断成 ArrayList<Object>，与 List<Map<String,Object>> 不兼容。
        List<Map<String, Object>> items = new ArrayList<>();
        if (opt != null) {
            for (Object v : opt.values()) {
                if (v instanceof Map<?, ?>) {
                    items.add(objectMapper.convertValue(v, new TypeReference<Map<String, Object>>() {}));
                }
            }
        }
        vo.setItems(items);
        return vo;
    }

    /** 学生端·单词默写检测。返回 null = 任务不存在/非本人/参数非法。 */
    public Map<String, Object> checkWord(Long userId, WordCheckDTO dto) {
        if (dto == null || isBlank(dto.getWord()) || isBlank(dto.getInput())) return null;

        // 定位任务：给了 taskId 按 taskId（仍校验归属），否则查当天任务
        TaskPO t = dto.getTaskId() != null
                ? taskMapper.queryById(dto.getTaskId())
                : taskMapper.queryByUserAndDay(userId, LocalDate.now().atStartOfDay());
        if (t == null || !userId.equals(t.getUserId())) return null;

        // 解析 opt，收集任务里所有单词快照（words 数组可能分布在多个条目里，取并集）
        Map<String, String> wordMap = new HashMap<>();   // 归一化词 → 原词
        try {
            Map<String, Object> opt = objectMapper.readValue(t.getOpt(), new TypeReference<Map<String, Object>>() {});
            for (Object v : opt.values()) {
                if (!(v instanceof Map)) continue;
                Object inner = ((Map<?, ?>) v).get("opt");
                if (!(inner instanceof Map)) continue;
                Object ws = ((Map<?, ?>) inner).get("words");
                if (!(ws instanceof List)) continue;
                for (Object o : (List<?>) ws) {
                    if (!(o instanceof Map)) continue;
                    Object w = ((Map<?, ?>) o).get("w");
                    if (w != null && !String.valueOf(w).isBlank()) {
                        wordMap.put(norm(String.valueOf(w)), String.valueOf(w).trim());
                    }
                }
            }
        } catch (JacksonException e) {
            return null;    // opt 坏 JSON：拒判
        }

        String input = norm(dto.getInput());
        String target = wordMap.get(norm(dto.getWord()));
        Map<String, Object> r = new HashMap<>();
        if (target == null) {           // 词不在当日任务里：一律判错（防伪造）
            r.put("correct", false);
            r.put("answer", "");
            return r;
        }
        r.put("correct", input.equals(norm(target)));
        r.put("answer", target);
        return r;
    }

    /** 归一化：trim + 小写 + 弯引号转直 + 连续空格合一 */
    private String norm(String s) {
        String v = String.valueOf(s == null ? "" : s).trim().toLowerCase();
        return v.replaceAll("[\\u2018\\u2019`]", "'").replaceAll("\\s+", " ");
    }

    private boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }

}
