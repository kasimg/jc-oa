package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 薪酬操作记录模块值域枚举 (V150 hros_sal_op_log.module; 原站薪酬设置「操作记录」
 * operationlog 形态, 词面自拟)。只插不改不删; 后续刀新增模块按码位顺延追加。
 */
public enum PayrollOpModuleEnum {

    ITEM(1, "工资项目"),
    TEMPLATE(2, "计薪模板"),
    GROUP(3, "薪资组"),
    MEMBER(4, "薪资组成员"),
    MONTHLY(5, "月度计薪单"),
    /** 6/7 = 企业设置/最低工资; 设置精简刀B V271 起不再产生新行, 码位保留 (存量日志照读) */
    SETTINGS(6, "企业设置"),
    MIN_WAGE(7, "最低工资"),
    ARCHIVE(8, "薪资档案"),
    SETTLEMENT(9, "离职结算"),
    /** 10 = 停薪; 停薪名单功能整体删除刀 (V257) 起不再产生新行, 码位保留 (存量日志照读) */
    STOP(10, "停薪"),
    /** 11~15 = V152 计薪规则六族; 1c 刀 V250 起不再产生新行 (规则收编进薪资项目, 留痕走 ITEM 模块),
     *  码位保留 (存量日志照读) */
    ATT_RULE(11, "考勤计薪规则"),
    ALLOWANCE(12, "津补贴规则"),
    PERF_PLAN(13, "绩效方案"),
    PIECE(14, "计件工资"),
    TIME_PLAN(15, "计时方案"),
    /** 16/18 = 专项附加扣除/年终奖; 1b 刀 V249 起退役, 码位保留 (存量日志照读) */
    SPECIAL_DEDUCT(16, "专项附加扣除"),
    PAY_BATCH(17, "工资发放"),
    BONUS(18, "年终奖"),
    SLIP_BATCH(19, "工资条发放"),
    SALARY_APPROVAL(20, "薪酬审批"),
    /** 21/22 = V227 参保方案/参保登记; 1a 刀 V248 起不再产生新行, 码位保留 (存量日志照读) */
    SI_SCHEME(21, "参保方案"),
    SI_ENROLL(22, "参保登记");

    private final int code;
    private final String text;

    PayrollOpModuleEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 可空语义方法 (红线 10「查无」口径): null = 非码值 */
    public static PayrollOpModuleEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollOpModuleEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        PayrollOpModuleEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
