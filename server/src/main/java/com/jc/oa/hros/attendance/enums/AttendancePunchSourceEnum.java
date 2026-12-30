package com.jc.oa.hros.attendance.enums;

/**
 * 打卡来源 (V144 值域放宽, V145 再扩 5, V186 再扩 6, V218 再扩 7): 1=管理端补录 (原 V108 恒 1)
 * / 2=门户自助 / 3=地点打卡 (card_point_id) / 4=WiFi打卡 (card_wifi_id) / 5=补卡审批 (审批通过回写补流水)
 * / 6=App人脸打卡 (checkin 域判定通过后同事务镜像落流水) / 7=模拟打卡 (系统管理「打卡模拟」页签专用,
 * 走真实考勤链路, 可被 /simulate/cleanup 一键逻辑删; 择期整刀删除)。
 * 硬件考勤机/企微/钉钉三族仍复刻排除 (attendance.md §6 备案), 3/4 是台账式地点/WiFi 的自研口径。
 */
public enum AttendancePunchSourceEnum {

    ADMIN(1, "管理端补录"),
    SELF(2, "门户自助"),
    POINT(3, "地点打卡"),
    WIFI(4, "WiFi打卡"),
    PATCH_CARD(5, "补卡审批"),
    APP_FACE(6, "App人脸打卡"),
    SIMULATED(7, "模拟打卡");

    private final int code;
    private final String text;

    AttendancePunchSourceEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码值解析 (越界 null, 调用方闸) */
    public static AttendancePunchSourceEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendancePunchSourceEnum t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        return null;
    }

    /** 码值文案 (越界空串, 读侧映射口径) */
    public static String textOf(Integer code) {
        AttendancePunchSourceEnum t = ofCode(code);
        return t == null ? "" : t.text;
    }
}
