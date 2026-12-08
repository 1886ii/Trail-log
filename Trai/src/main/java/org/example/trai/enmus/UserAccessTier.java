package org.example.trai.enmus;


import lombok.Getter;

/** 用户端权限四类别：逐档累积（3 ⊃ 2 ⊃ 1 ⊃ 0），数值即 user.user_access */
@Getter
public enum UserAccessTier {
    RECORD_ONLY(0, "仅看记录"),
    RECORD_READ(1, "记录 + 阅读"),
    ALL_BUT_SUBJECT(2, "除九科外全部"),
    ALL(3, "全部权限");

    private final int level;
    private final String label;

    UserAccessTier(int level, String label) {
        this.level = level;
        this.label = label;
    }

    public static UserAccessTier of(Integer access) {
        if (access == null) return RECORD_ONLY;
        for (UserAccessTier t : values()) {
            if (t.level == access) return t;
        }
        return RECORD_ONLY;
    }
}
