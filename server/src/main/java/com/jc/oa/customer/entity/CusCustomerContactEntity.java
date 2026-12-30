package com.jc.oa.customer.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户对接人明细 (V295 cus_customer_contact, 1:N; 方案 D1/D2/D4)。
 * 仅姓名; 项目侧存 id 字符串引用本表行, 故维护必须按 id 增量 (upsert + 逻辑删),
 * 禁照开票子表整表 delete+insert 换号 (BR 引用语义会断)。
 */
@Getter
@Setter
@TableName("cus_customer_contact")
public class CusCustomerContactEntity extends BaseEntity {

    /** 所属客户 */
    private Long customerId;

    /** 对接人姓名 (同客户在册同名由部分唯一索引兜底) */
    private String name;
}