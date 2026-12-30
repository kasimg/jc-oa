package com.jc.oa.hros.personnel.enums;

/**
 * 离职原因枚举码 (探测 leave_reason/list 全量 26 项, 码值原样复刻;
 * 非枚举码建单原站直接 800015 拒, 本仓同闸 PER-1021)。
 * 分组见 {@link LeaveReasonGroupEnum}; 主动离职 13 / 被动离职 7 / 退休 1 / 非正常 2 / 自动 3。
 */
public enum LeaveReasonEnum {

    AUTO_RESIGN(19, "自动离职", LeaveReasonGroupEnum.VOLUNTARY),
    INCOMPETENT(20, "不能胜任工作", LeaveReasonGroupEnum.VOLUNTARY),
    CARE_FAMILY(21, "回家照顾家人", LeaveReasonGroupEnum.VOLUNTARY),
    START_BUSINESS(22, "个人创业", LeaveReasonGroupEnum.VOLUNTARY),
    HOMETOWN(23, "回家乡发展", LeaveReasonGroupEnum.VOLUNTARY),
    CULTURE(24, "不认同企业文化", LeaveReasonGroupEnum.VOLUNTARY),
    STUDY(25, "学习深造", LeaveReasonGroupEnum.VOLUNTARY),
    BIRTH(26, "回家生小孩", LeaveReasonGroupEnum.VOLUNTARY),
    PROBATION_DISMISS(27, "试用期劝退", LeaveReasonGroupEnum.VOLUNTARY),
    MEDICAL_FAIL(28, "体检不合格", LeaveReasonGroupEnum.VOLUNTARY),
    DOCUMENT_ISSUE(29, "入职资料有问题", LeaveReasonGroupEnum.VOLUNTARY),
    BACKGROUND_FAIL(30, "背景调查不通过", LeaveReasonGroupEnum.VOLUNTARY),
    LEAVE_WITHOUT_PAY(38, "自离（不计薪资）", LeaveReasonGroupEnum.VOLUNTARY),
    SERIOUS_VIOLATION(31, "严重违规违纪", LeaveReasonGroupEnum.PASSIVE),
    MAJOR_LOSS(32, "造成重大损害", LeaveReasonGroupEnum.PASSIVE),
    INTERNSHIP_END(33, "实习期结束", LeaveReasonGroupEnum.PASSIVE),
    PART_TIME_END(34, "兼职期结束", LeaveReasonGroupEnum.PASSIVE),
    FAKE_MATERIAL(35, "提供虚假材料", LeaveReasonGroupEnum.PASSIVE),
    WORK_INCOMPETENT(36, "工作能力不胜任", LeaveReasonGroupEnum.PASSIVE),
    INTERNAL_TRANSFER(37, "内部调动", LeaveReasonGroupEnum.PASSIVE),
    RETIRE(15, "法定退休", LeaveReasonGroupEnum.RETIRE),
    DEATH(39, "死亡", LeaveReasonGroupEnum.ABNORMAL),
    PRISON(40, "坐牢", LeaveReasonGroupEnum.ABNORMAL),
    ABSENT(41, "连续旷工", LeaveReasonGroupEnum.AUTO),
    LOST_CONTACT(42, "失联", LeaveReasonGroupEnum.AUTO),
    LEAVE_EXPIRED(43, "停薪留职期满不归", LeaveReasonGroupEnum.AUTO);

    private final int code;
    private final String text;
    private final LeaveReasonGroupEnum group;

    LeaveReasonEnum(int code, String text, LeaveReasonGroupEnum group) {
        this.code = code;
        this.text = text;
        this.group = group;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public LeaveReasonGroupEnum group() {
        return group;
    }

    public static boolean valid(Integer code) {
        if (code == null) {
            return false;
        }
        for (LeaveReasonEnum value : values()) {
            if (value.code == code) {
                return true;
            }
        }
        return false;
    }

    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (LeaveReasonEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
