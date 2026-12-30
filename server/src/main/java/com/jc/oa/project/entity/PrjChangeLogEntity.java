package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目操作留痕 (V13 prj_change_log + V31 action/target/detail, append-only)。
 * 一张表两个投影 (契约 §5-B): logs 读全量 {at,act,who,detail};
 * pricingLogs 读价格类 action 子集 {at,act,who,target,from,to}; urges 读 action='催办' 的 target。
 * action 逐字段留痕二选一使用, 本域写路径一律走 action (维护项目信息聚合一条, 不逐字段拆行)。
 */
@Getter
@Setter
@TableName("prj_change_log")
public class PrjChangeLogEntity extends AppendOnlyEntity {

    private Long projectId;

    /** 逐字段留痕键 (action 备用位; 本域 seed/写路径不用) */
    private String fieldKey;

    /** pricingLogs 的 from (复用列, V31) */
    private String oldValue;

    /** pricingLogs 的 to */
    private String newValue;

    /** 操作名: 创建项目/维护项目信息/状态推进/终止项目/新增供应商/… (留痕 act 文案与契约 §2 逐字一致) */
    private String action;

    /** 对象 (pricingLogs=供应商名; 催办=供应商编号, urges 读侧现算依据) */
    private String target;

    /** 展示详情 (logs.detail) */
    private String detail;
}
