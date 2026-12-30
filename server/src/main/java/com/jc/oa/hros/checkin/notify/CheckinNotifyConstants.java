package com.jc.oa.hros.checkin.notify;

/**
 * 可疑打卡通知: 模板 key / 变量名 / 变量界面标签与示例 (与 V303 迁移逐字对应)。
 *
 * <p>可疑卡落库同事务通知人事 (CheckinNotifier), 文案进 sys_msg_template 可改;
 * 接收人 = sys_config checkin.suspicious_notify_users 配置名单, 空则回落 hr 基线角色。</p>
 */
public final class CheckinNotifyConstants {

    private CheckinNotifyConstants() {
    }

    /** 可疑卡落库 → 配置的接收人 (空则人事 hr 角色) */
    public static final String TPL_SUSPICIOUS = "checkin_suspicious";

    /** 变量名 (英文; 前端显示 LABEL_*) */
    public static final String VAR_EMPLOYEE_NAME = "employeeName";
    public static final String VAR_PUNCH_TYPE = "punchType";
    public static final String VAR_TIME = "time";
    public static final String VAR_REASONS = "reasons";
    public static final String VAR_POINT_NAME = "pointName";

    /** 变量界面标签 */
    public static final String LABEL_EMPLOYEE_NAME = "员工";
    public static final String LABEL_PUNCH_TYPE = "打卡类型";
    public static final String LABEL_TIME = "打卡时间";
    public static final String LABEL_REASONS = "可疑原因";
    public static final String LABEL_POINT_NAME = "打卡点";

    /** 变量示例 (前端编辑/预览用) */
    public static final String SAMPLE_EMPLOYEE_NAME = "张三";
    public static final String SAMPLE_PUNCH_TYPE = "上班";
    public static final String SAMPLE_TIME = "2026-12-07 09:00:00";
    public static final String SAMPLE_REASONS = "检测到模拟定位标记";
    public static final String SAMPLE_POINT_NAME = "公司总部";

    /** 可疑原因顿号连接 (仅 severity=2 的码进正文) */
    public static final String REASON_SEPARATOR = "、";

    /** 未匹配到打卡点时的词面兜底 (可疑卡可能无最近点) */
    public static final String POINT_FALLBACK = "未匹配打卡点";

    /** 接收人配置脏值降级日志 (回落 hr 角色, 不挡打卡) */
    public static final String LOG_BAD_CONFIG = "可疑打卡通知接收人配置非法 JSON, 回落人事角色: raw={}";
}