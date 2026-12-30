package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 银行流水导入批次 (V19 bank_pull_batch, BR-FLOW-2「未确认批次不产生流水、落表不可撤销」)。
 *
 * <p>E4 写侧实体: months/dup_count/pending_count 三列表单无输入且带 DB 默认值, 故不声明
 * (MP 只写实体里的非 null 列, 缺列走 DEFAULT)。前端的「行数」在本表没有列 —— 本仓导入从不解析
 * 文件内容 (行数由前端按文件大小估算), 无行级数据可落 {@code bank_pull_batch_row},
 * 该展示值走 sys_field_data 载体 (biz_object='bank_pull_batch', 契约 fin.md §5-B 先例)。</p>
 */
@Getter
@Setter
@TableName("bank_pull_batch")
public class BankPullBatchEntity extends BaseEntity {

    /** 批次号 IB-YYMM-NNN (uk) → 前端 id 直接用它 (页签「批次号」列) */
    private String code;

    /** 取该账户的启用规则 (rule_id NOT NULL, 无规则则导入被拒 FIN-0005) */
    private Long ruleId;

    /** 规则名快照 */
    private String ruleName;

    /** 对公账户简称 → 前端 account */
    private String acctShort;

    /** 公司主体快照 (bank_account.payer) */
    private String payer;

    /** 来源文件名 → 前端 file */
    private String fileName;

    /** 0 待确认 1 已落表 2 已剔除(库注释作「已作废」, 前端值域为准) → 前端 state */
    private Integer state;

    /** 操作人显示名 (会话取, 禁前端传) */
    private String operatorName;

    /** 落表时刻 (仅确认落表时写) */
    private LocalDateTime postedAt;
}
