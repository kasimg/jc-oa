package com.jc.oa.demand.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.demand.DemandConstants;
import lombok.Getter;
import lombok.Setter;

/**
 * 需求流水 (V273 demand_log, append-only: 只增不改, 代码禁 UPDATE/DELETE)。
 *
 * <p>每次成功状态迁移恰落一行; 编辑/留言也留痕。action 码即 {@code DemandLogActionEnum} 值
 * (12 值, 与 V273 CHECK 清单逐字一致), 文案由枚举译出。admin 代操作 admin_override = true。</p>
 */
@Getter
@Setter
@TableName(DemandConstants.TABLE_LOG)
public class DemandLogEntity extends AppendOnlyEntity {

    /** demand_main.id */
    private Long demandId;

    /** 动作码 (submit/edit/accept/reject/cancel/finish/return/verify/force_finish/reassign/proxy_create/comment) */
    private String action;

    /** 迁移前状态 (提交/代录/留言为空) */
    private Integer fromStatus;

    /** 迁移后状态 (编辑/留言为空) */
    private Integer toStatus;

    /** 操作人 sys_user.id */
    private Long operatorUserId;

    /** 操作人显示名快照 */
    private String operatorName;

    /** admin 代操作标记 (改派/强制完成/代录) */
    private Boolean adminOverride;

    /** 理由/说明 (可空, ≤1000) */
    private String note;
}