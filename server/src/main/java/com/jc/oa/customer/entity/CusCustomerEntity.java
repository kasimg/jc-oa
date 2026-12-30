package com.jc.oa.customer.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户主档 (V8 cus_customer + V11 short_name, BR-CUS-1~7)。
 * 列名 → 前端键的映射规则单源见 docs/api-contracts/customer.md §1。
 */
@Getter
@Setter
@TableName("cus_customer")
public class CusCustomerEntity extends BaseEntity {

    /** 工商全称 (BR-CUS-1 全局唯一) */
    private String name;

    /** 客户代号 (BR-CUS-7 必填自由文本, 全局唯一) */
    private String code;

    /** 行业 (BR-CUS-2, 字典 customer_industry; 本仓暂用前端常量 INDUSTRIES) */
    private String industry;

    /**
     * 商务负责人显示名清单 → 前端 bizOwners[] (0924-01 / V33 段②)。
     * 库内逗号串, 与本表 industry 多选同型: 写侧 join、读侧 split 成数组。
     */
    private String bizOwners;

    /** 商务负责人首位单值 → 前端 bizOwner (老读者兼容格, 保存时由 bizOwners[0] 回写) */
    private String bizOwner;

    /** 对接人 → 前端 contact */
    private String contactName;

    /** 联系电话 → 前端 phone (抓包含脏数据, 不做格式校验) */
    private String contactPhone;

    /** 0 启用 1 停用 (BR-CUS-4: 仅停启用, 无物理删除口) */
    private Integer status;

    /** 备注 → 前端 note */
    private String remark;

    /** 汇总简称 → 前端 short (空值读映射时回退 name, 喂开票汇总匹配) */
    private String shortName;
}
