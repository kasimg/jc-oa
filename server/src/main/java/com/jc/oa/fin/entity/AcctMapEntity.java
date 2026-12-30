package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 支出细目 → 科目映射 (V35 acct_map,) —— /acctsubject 页「细目映射」数据源, 只读域。
 * 26 条与 exp_node 26 节点双向一致 (AcctSchemaBatch3Test 钉住), 消费方 = GET /api/acct/subjects。
 *
 * <p>warn 高危标注未落列 (核准列仅 node/debit/credit/note): E5-1 的 ⚠ 文案是
 * 前端展示字段, 由前端种子快照按 node 合并回显 (acct.ts 换水时), 后端不输出。</p>
 */
@Getter
@Setter
@TableName("acct_map")
public class AcctMapEntity extends BaseEntity {

    /** 支出细目编码 (uk_acct_map_node 唯一, 与 exp_node.code 同源) */
    private String node;

    /** 借方科目编码 */
    private String debit;

    /** 贷方科目编码; NULL=汇总节点 (实际分录按子细目走) */
    private String credit;

    /** 说明; NULL=无 */
    private String note;
}
