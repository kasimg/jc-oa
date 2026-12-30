package com.jc.oa.flow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 流转留痕 (V14 flow_record) — append-only: 提交/通过/驳回/撤回/自动跳过 只插不改。
 * skip 不落列: 固定文案 + operator=系统 现算还原 (契约 §5-B)。
 */
@Getter
@Setter
@TableName("flow_record")
public class FlowRecordEntity extends AppendOnlyEntity {

    private Long instanceId;

    /** 节点名; 发起/撤回为固定文案 */
    private String nodeName;

    /** 0 提交 1 通过 2 驳回 3 撤回 (自动跳过走 1) */
    private Integer action;

    private Long operatorId;

    private String operatorName;

    /** 代理预留 (本期恒空) */
    private String onBehalfOf;

    /** 意见; 自动跳过 = 固定文案「条件不满足，自动跳过」 */
    private String comment;
}
