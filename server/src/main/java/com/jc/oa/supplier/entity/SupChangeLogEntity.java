package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商留痕 (V9 sup_change_log, append-only)。
 * 一张表承载契约 §1 logs[] 投影 {at,who,field,from,to}: field_key=field、old/new_value=from/to、
 * created_by → sys_user.nickname 读侧还原。读侧倒序 (A8: ORDER BY id DESC, 详情页顶新)。
 */
@Getter
@Setter
@TableName("sup_change_log")
public class SupChangeLogEntity extends AppendOnlyEntity {

    private Long supplierId;

    /** 留痕字段: 中文 label (状态/创建/重发邀请/联系人/收款账户 · 收款银行/…) */
    private String fieldKey;

    /** from (空档 "—" / 附件组 "无") */
    private String oldValue;

    /** to */
    private String newValue;
}
