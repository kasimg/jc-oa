package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 部门变更留痕行 (V125 hros_org_change_history)。
 * 只插不改 (append-only 语义; 表无 UPDATE/DELETE 写口): content 为中文一句, 操作人姓名
 * 写时落进正文 (原站 history/list 行无独立操作人列, §7.1); created_at 即 add_dt 毫秒来源。
 */
@Getter
@Setter
@TableName("hros_org_change_history")
public class OrgChangeHistoryEntity extends BaseEntity {

    /** 部门 id (停用整树时逐节点各落一行) */
    private Long departmentId;

    /** 中文一句 (含操作人姓名快照) */
    private String content;

    /** 深链 (原站行含 link/link_text, 沙箱预留) */
    private String link;

    private String linkText;

    private String remark;
}
