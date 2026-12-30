package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 应收状态留痕 (V16 fin_ar_log, append-only; 前端 logs[])。
 * detail 即前端 logs[].what (act 文案与契约 §2 逐字); operator_name 即 who;
 * 读侧时间正序 (契约 §1: ORDER BY id ASC, 与 reim A8 同款)。
 */
@Getter
@Setter
@TableName("fin_ar_log")
public class FinArLogEntity extends AppendOnlyEntity {

    /** 应收单 id (fin_receivable.id) */
    private Long receivableId;

    /** 动作: CREATE/ENTRY_DONE/RECEIVE/CUST_BILL/INVOICE (+DUNNING 催收, VARCHAR 无 CHECK) */
    private String action;

    /** 留痕文案 → 前端 logs[].what */
    private String detail;

    /** 操作人显示名快照 → 前端 logs[].who */
    private String operatorName;
}
