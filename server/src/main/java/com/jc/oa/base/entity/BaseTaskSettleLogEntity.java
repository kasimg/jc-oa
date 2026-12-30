package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 量结行为留痕 (V233 base_task_settle_log, 共识 12 写操作必有留痕): append-only,
 * 每次点结/重结落一行「人×任务×单位×当月超量值」全量快照 (content JSONB:
 * [{empId, empName, overQty}]), 重结不覆盖 —— 谁在何时把哪月结成什么数的台账。
 * 划界: sys_op_log = HTTP 写面 (OpLogAspect 自动兜底), 本表 = 量结业务面留痕
 * (含结的内容, 参照 hros_sal_op_log 先例); 结算锁定数据面 = base_task_settle_row。
 */
@Getter
@Setter
@TableName("base_task_settle_log")
public class BaseTaskSettleLogEntity extends AppendOnlyEntity {

    /** 任务 id (base_task) */
    private Long taskId;

    /** 结算月份「yyyy-MM」 */
    private String ym;

    /** 结的内容全量快照 JSONB: [{empId, empName, overQty}] */
    private String content;

    /** 点结人姓名快照 */
    private String operatorName;
}
