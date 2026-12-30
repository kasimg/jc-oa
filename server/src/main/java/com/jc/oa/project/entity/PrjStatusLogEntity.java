package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目状态留痕 (V10, append-only): 状态机权威载体, 推进/终止与 change_log 双写 (契约 §5-B)。
 */
@Getter
@Setter
@TableName("prj_status_log")
public class PrjStatusLogEntity extends AppendOnlyEntity {

    private Long projectId;

    /** 原状态 (首次推进前的态; 建档无行) */
    private Integer oldStatus;

    private Integer newStatus;

    /** 终止原因全文 (BR-PRO-14 终止必填; 推进行为 null) */
    private String reason;
}
