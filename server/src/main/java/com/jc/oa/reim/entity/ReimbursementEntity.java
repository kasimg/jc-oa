package com.jc.oa.reim.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 报销单 (V18 reim_reimbursement + V19 cost_node_id + V31 inv_files JSONB + V245 base_id)。
 * 列 → 前端键映射单源见 docs/api-contracts/reimbursements.md §1; 金额禁 double (ArchUnit §2.6-6)。
 * id = code 直出 (mock 形状 BXM+8 位 [A-Z0-9] 照抓包; DDL 注释 BX-YYMM-NNN 是 v7 设计稿过时, 不采纳)。
 */
@Getter
@Setter
@TableName(value = "reim_reimbursement", autoResultMap = true)
public class ReimbursementEntity extends BaseEntity {

    /** 单号 (uk 唯一, 前端 id 直出; 服务端生成 BXM+8 位查重重试) */
    private String code;

    /** 发起人 user id (sys_user, launch 时取会话) */
    private Long userId;

    /** 发起人显示名快照 → 前端 person */
    private String personName;

    /** 所属部门 → 前端 dept (可空, 读侧 "") */
    private String dept;

    /** 金额 → 前端 amount (BigDecimal 内部承载, Map 组装出 number) */
    private BigDecimal amount;

    /** 报销事由 → 前端 reason */
    private String reason;

    /** 费用类型: 1 项目费用 2 非项目费用 3 研发项目 (3 为本仓扩展, DDL 无 CHECK; 读侧未知值回退 2) */
    private Integer feeType;

    /** 关联项目 id (prj_project, 仅项目费用携带) → 前端 proj = code 反查 */
    private Long projectId;

    /** 项目名快照 (契约 §1 不输出, 前端由 projects 现查名) */
    private String projectName;

    /** 用途定档 (exp_node, 财务审批写入) → 前端 node = code 反查; V19 cost_node_id 是成本台账挂点, 本域不输出 */
    private Long nodeId;

    /** 打款备注 (财务审批写入) → 前端 payNote (可空, 读侧 "") */
    private String payNote;

    /** 状态: 0 待财务审批 1 待总经办审批 2 待付款 3 已付款 4 已驳回 */
    private Integer state;

    /** 发票张数 (V31 起 = inv_files 数量, 冗余承载 BR-REIM-3 发票必填) */
    private Integer invoiceCount;

    /** 打款日期 (markPaid 落当日) → 前端 payAt 直出 yyyy-MM-dd (mock 旧值带时刻字面量属快照保真, DATE 列存不了) */
    private LocalDate paidOn;

    /** 费用发生日期 (V382; 明细首行「发生时间」折值, 历史缺值留空) */
    private LocalDate occurredOn;

    /** 费用归属月 yyyy-MM (V382; 默认发生月份, 财务可调整) → 前端 attributionMonth */
    private String attributionMonth;

    /** 版本号 (重提 +1, 同实例留痕) */
    private Integer ver;

    /** 最近一次驳回意见 (reject 写入; 契约 §1 无此键, 本期只写不读) */
    private String rejectNote;

    /** 成本台账挂点 (V19, 本域无读写入口, 预留 settle/凭证侧) */
    private Long costNodeId;

    /** 发票/附件 [{id,name,size,type}] (V31 JSONB, invoice_count 为其张数) */
    @TableField(value = "inv_files", typeHandler = JsonbTypeHandler.class)
    private String invFiles;

    /** 审批引擎单 id (V238 刀3 迁引擎; 引擎发起回写锚, /launch 原生路径 NULL) */
    private Long approvalFormId;

    /** 发起人挂靠基地冗余列 (V245 刀3 补丁: 基地支出统计维度, 报表读列不解析审批快照) */
    private Long baseId;
}
