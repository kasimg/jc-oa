package com.jc.oa.customer.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户主档变更留痕 (V8 cus_customer_log, BR-CUS-5 append-only)。
 * field_key 存英文键 (name/code/short/industry/contact/phone/status/note/create),
 * 中文标签由前端 FIELD_LABELS 负责 (读映射暂不输出 logs: 详情页无日志区, 抓包亦无该键)。
 */
@Getter
@Setter
@TableName("cus_customer_log")
public class CusCustomerLogEntity extends AppendOnlyEntity {

    /** 所属客户 */
    private Long customerId;

    /** 变更字段键 */
    private String fieldKey;

    /** 原值 */
    private String oldValue;

    /** 新值 */
    private String newValue;
}
