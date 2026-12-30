package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 薪酬操作记录动作值域枚举 (V150 hros_sal_op_log.action)。只插不改不删;
 * 后续刀新增动作按码位顺延追加 (调薪/发放/工资条族各刀自挂)。
 */
public enum PayrollOpActionEnum {

    CREATE(1, "新增"),
    UPDATE(2, "修改"),
    ENABLE(3, "启用"),
    DISABLE(4, "停用"),
    DELETE(5, "删除"),
    GENERATE(6, "生成"),
    CALCULATE(7, "计算"),
    CONFIRM(8, "确认锁定"),
    CANCEL_CONFIRM(9, "取消确认"),
    EDIT_VALUE(10, "改值"),
    BIND(11, "挂入"),
    UNBIND(12, "摘出"),
    BIND_BY_DEPTS(13, "按部门圈定"),
    ADJUST(14, "调薪"),
    /** 15/16 = 停薪/恢复发薪; 停薪名单功能整体删除刀 (V257) 起不再产生新行, 码位保留 (存量日志照读) */
    STOP_SALARY(15, "停薪"),
    RESUME(16, "恢复发薪"),
    PAY(17, "发放");

    private final int code;
    private final String text;

    PayrollOpActionEnum(int code, String text) {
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
    public static PayrollOpActionEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollOpActionEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        PayrollOpActionEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
