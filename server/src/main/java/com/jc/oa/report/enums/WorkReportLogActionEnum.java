package com.jc.oa.report.enums;

/**
 * 工作汇报留痕动作 (work_report_log.action): 首交 / 覆盖。
 * 码即文案的单槽值域枚举 (daily_report_log 同族形状, ProjectLogActionEnum 先例) ——
 * 无独立机器码不配 *LogAction implements (红线 21d), detail 一律复合现算, 调用点给。
 * 文案与列注释契约逐字一致 (V203 CHECK 同值)。
 */
public enum WorkReportLogActionEnum {

    /** 首交: 该周期第一次落行 */
    FIRST("首交"),

    /** 覆盖: 同周期重复提交, 旧版内容被新表单替换 */
    COVER("覆盖");

    private final String code;

    WorkReportLogActionEnum(String code) {
        this.code = code;
    }

    /** 动作码 (DB 列值域, 码即文案) */
    public String code() {
        return code;
    }
}
