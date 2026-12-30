package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 流水核销关系 (V19 bank_flow_match, v12 反查双链): flow_id 上一个 live 关系
 * (uk_bank_flow_match_live WHERE voided=false) —— 读侧据此现算 bankFlows 的
 * state/writeOffTo/proj (契约 fin.md §1), 故「核销落库」= 插这一行, 不新增流水行。
 *
 * <p>E4 写侧只插不改: 解除核销 (voided=true 留痕) 在 /bank 页无入口, 不做端点。
 * doc_id 留 null —— 前端候选单据只有业务编号 (结算单 SB-xxx / 报销 RS-xxx),
 * 跨域数字主键不在本单元收口 (契约 §5-C1 的 proj/alloc 联动同因)。</p>
 */
@Getter
@Setter
@TableName(value = "bank_flow_match", autoResultMap = true)
public class BankFlowMatchEntity extends BaseEntity {

    /** 被核销流水 (bank_flow.id) */
    private Long flowId;

    /** 1 结算 2 报销 → 前端候选 kind */
    private Integer kind;

    /** 单据数字主键 (本单元恒 null, 见类注释) */
    private Long docId;

    /** 单据编号快照 → 前端 writeOffTo */
    private String docCode;

    /** 匹配依据: 单号直配/结算链/报销链/财务补挂/兜底·非项目支出 */
    private String mode;

    /** 项目归属 JSONB [{projectId,projectName,amount}] → 前端 proj 反查项目 code */
    @TableField(value = "alloc", typeHandler = JsonbTypeHandler.class)
    private String alloc;

    /** 匹配依据文案 (前端 basis, 供留痕/后续展示; note 列) */
    private String note;

    /** 操作人显示名 (会话取, 禁前端传) */
    private String operatorName;

    /** 解除核销标记 (本单元无解除入口, 插入恒 null → DB 默认 false; 存在性检查按 false 过滤) */
    private Boolean voided;
}
