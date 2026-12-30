package com.jc.oa.hros.approval.mapper;

import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 财务侧只读投影 (控件化刀1 段 B + 实体候选窄端点, 消费域 RefMapper 纪律 红线 D19b:
 * 单表投影 + 写死 deleted 过滤 + 禁写) —— coAccount 控件发起口存在性闸 + 登录即可读的
 * 候选窄端点。显示名一律「主体·银行·尾号」脱敏识别形态: 完整银行账号是 coAccounts 读键
 * (finance 档) 的数据字段, 不进全员可见面 (候选行与单据快照权威名同款)。
 */
@Mapper
public interface ApprovalFinRefMapper {

    /** 候选行 (id+name 两键, 零业务字段) */
    record CandidateRow(String id, String name) {
    }

    /** 公司账户存在闸 (coAccount 控件值 JSON {id,name} 的 id = co_account 主键) */
    @Select("""
        select exists(select 1 from co_account
         where deleted = false and id = #{id})
        """)
    boolean coAccountExists(@Param(ApprovalCtrlConstants.PARAM_ID) long id);

    /** 公司账户候选 (审批域窄端点: 未删全量; id = 主键串, name 脱敏尾号) */
    @Select("""
        select id::text as id,
               payer || '·' || bank || '·尾号'
                   || right(regexp_replace(acct_no, '[ -]', '', 'g'), 4) as name
          from co_account
         where deleted = false
         order by id
        """)
    List<CandidateRow> coAccountCandidates();

    /** 账户显示名 (服务端权威重写快照 name 用, 与候选行同款脱敏形态; 查无 null) */
    @Select("""
        select payer || '·' || bank || '·尾号'
                   || right(regexp_replace(acct_no, '[ -]', '', 'g'), 4)
          from co_account
         where deleted = false and id = #{id}
         limit 1
        """)
    String coAccountNameOf(@Param(ApprovalCtrlConstants.PARAM_ID) long id);
}
