package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 会计科目 (V35 acct_subject,) —— /acctsubject 页「科目表」数据源, 只读域。
 * 63 条种子随 V35 migration 灌入 (exp_node-in-V18 先例), 无写端点 (做账本期不做,
 * 见 PROMPT「已裁决不做」); 消费方 = GET /api/acct/subjects。
 *
 * <p>leaf 不落列 (明令): 明细/汇总由编码树运行时推导 (照 SRC AcctPolicy.deriveLeaf,
 * 判据 = 没有以「本编码.」开头的下级), 推导在读服务 {@code AcctQueryService} 做。
 * aux 以 '/' 连接存储 (账户/客户/项目/供应商/部门/员工), NULL=无辅助核算。</p>
 */
@Getter
@Setter
@TableName("acct_subject")
public class AcctSubjectEntity extends BaseEntity {

    /** 科目编码 (uk_acct_subject_code 唯一; 明细/汇总由编码树推导) */
    private String code;

    /** 科目名称 */
    private String name;

    /** 类别 (资产/负债/权益/成本/损益) */
    private String cat;

    /** 余额方向 (借/贷; 借=借方增加) */
    private String dir;

    /** 辅助核算维度, '/' 连接; NULL=无 */
    private String aux;

    /** 备注; NULL=无 */
    private String note;
}
