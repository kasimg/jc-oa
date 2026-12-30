package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 薪酬操作记录行 (V150 hros_sal_op_log; 只插不改不删, 业务面留痕)。
 * module/action 词面见 PayrollOpModuleEnum / PayrollOpActionEnum;
 * 划界: sys_op_log = HTTP 写面 (OpLogAspect), 本表 = 薪酬模块「操作记录」页数据面。
 */
@Getter
@Setter
@TableName("hros_sal_op_log")
public class PayrollOpLogEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 模块 (PayrollOpModuleEnum) */
    private Integer module;

    /** 动作 (PayrollOpActionEnum) */
    private Integer action;

    /** 对象名快照 (动作时点名称, 改名/删名不回写) */
    private String target;

    /** 补充摘要 (可空语义, 空串落库) */
    private String detail;

    /** 操作人 sys_user id (会话取) */
    private Long operatorId;

    /** 操作人昵称快照 */
    private String operatorName;
}
