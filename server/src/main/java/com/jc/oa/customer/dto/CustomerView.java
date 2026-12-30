package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowAliasView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * bootstrap tables.customers 行 —— 形状单源 = docs/api-samples/customers-bootstrap.json。
 * 挂 4.2 三件套 (@JsonFilter+@PolicyKey+@Masked): 写端点回读行新链脱敏 (fieldAcl[customers]
 * = mask[name,short]); 嵌套 invoices 七键无金额字段, 顶层标注即完备 (ar 刀同款核对法)。
 * FA2 面 6 起 bootstrap 行即本 record 直出 (不再经 Map 桥), 逐字节由 golden-face6 钉
 * (老链 echo/narrowKey 平价轨随 FA2 末刀退役)。
 *
 * <p>类型口径 (契约 §5-A3): 抓包 {@code id: 1} 是 number, 本仓受 JacksonConfig
 * 全局 Long→String 约定, id 产出为 <b>字符串</b>。前端 hydrate 逐字段映射, 只消费本域页面真实用到的键。
 * 原派生两键 projects (prj_project 计数) / ar (fin_receivable 合计, HIDE money 格) 2026-11-07
 * 数据域清欠期② 拍板 Q13 删除 —— 前端 web/app 零消费, 跨域聚合 SQL 与 fieldAcl customers.ar 登记一并退役。</p>
 *
 * @param id cus_customer.id (string)
 * @param shortName cus_customer.short_name, 简称保真 (2026-11-07 翻案 R5: 装配期空回退全称退役,
 *           掩码档的显示回退由前端按可见名称格自补) —— 字段名不能叫 short (Java 关键字), 用 @JsonProperty 还原键名
 * @param createdAt 本仓新增键 (抓包无), 喂看板「新增客户量」
 * @param bizOwners 商务负责人名单 (库内逗号串 split 成数组, 0924-01 /)
 * @param bizOwner 商务负责人首位单值 (老读者兼容格)
 *
 * <p>B2 样板批起本类 = <b>详情 View</b> (写端点回读形态, 装全部); 列表行包见
 * {@link CustomerRowView}。B2 新挂两格 VISIBLE (页面暴露面裁决): note 备注/invoices
 * 开票资料 (含银行账号) 详情页实际渲染、有披露风险值得配 —— 默认可见零行为漂移,
 * 挂 = 入登记簿可配 (Q-1); contact/phone 页面零渲染不挂, 且列表包已砍。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.CUSTOMERS})
public record CustomerView(
        String id,
        String code,
        @Masked(value = Masked.Mode.MASK, category = FieldAclCategoryConstants.IDENTITY) String name,
        @Masked(value = Masked.Mode.MASK, category = FieldAclCategoryConstants.IDENTITY)
        @JsonProperty("short") String shortName,
        String industry,
        List<String> bizOwners,
        String bizOwner,
        String contact,
        String phone,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.CONTACT)
        List<CustomerContactView> contacts,
        String status,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.NOTE) String note,
        String createdAt,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.BIZ)
        List<CustomerInvoiceView> invoices,
        /** 删除审批在途 (V327 主数据删除; 只读派生, 前端锁按钮/显「删除审核中」) */
        boolean deletePending) implements RowAliasView {

    /** ⑥ 别名提取 (FA2 面 6: 轻查行直出记录形, 提取不再吃 Map) —— 记录组件是真值, 序列化层 MASK 不改组件 */
    @Override
    public Object rowName() {
        return name;
    }

    /** ⑥ 别名提取: 简称读值 (保真原值, 空档即空串 —— 真名侧门已随装配期回退退役) */
    @Override
    public Object rowShort() {
        return shortName;
    }

    /** ⑥ 别名提取: 代号读值 */
    @Override
    public Object rowCode() {
        return code;
    }
}
