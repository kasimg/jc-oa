package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/customer/save 请求体 (新增/编辑合一, id 缺省 = 新增) —— 本仓自定义, 抓包零写样本。
 * 字段名与前端 Customer/CustomerDrawer 表单逐一对齐; 操作人不在 body 内 (§2: 一律从 session 取)。
 *
 * <p>必填口径照前端 CustomerDrawer.save: 名称/代号必填 + 状态值域;
 * 唯一性与开票行成组完整性由 service 判 (错误码 CUS-0001/0003)。</p>
 *
 * <p>industry 为多选 chips 数组 (R01 同步), 库内落逗号串、读侧原样回出。</p>
 *
 * <p>bizOwners 为商务负责人显示名数组 (0924-01 /): 空数组或键缺省都按「一位都没选」落库
 * (前端 CustomerDrawer 恒把当前名单带上, 语义是「这次就存这个名单」而非「这次不改」);
 * 兼容老读者的单值 bizOwner **不从请求体取**, 由服务端按 bizOwners[0] 回写。</p>
 *
 * <p>contacts 为客户对接人明细 (V295): <b>键缺省 (null) = 这次不改</b> (app 兼容, D6;
 * 新建视同空名单), 显式数组 = 整单名单 —— 与 bizOwners「缺键即空名单」相反。
 * 带 id 的现存行按 id 改名不换号, 项目侧按 id 引用。</p>
 */
public record CustomerSaveRequest(
        String id,
        @NotBlank(message = "客户名称为必填")
        @Size(max = 200, message = "客户名称最长 200 字") String name,
        @NotBlank(message = "客户代号为必填")
        @Size(max = 50, message = "客户代号最长 50 字") String code,
        @JsonProperty("short") String shortName,
        List<String> industry,
        List<String> bizOwners,
        String contact,
        String phone,
        @NotBlank(message = "状态为必填") String status,
        String note,
        @Valid List<CustomerInvoiceView> invoices,
        @Valid List<Contact> contacts) {

    /** 对接人行入参: id 缺省/空串 = 新增; 有 id 且属于本客户在册行 = 按 id 改名 */
    public record Contact(String id,
            @Size(max = 100, message = "对接人姓名最长 100 字") String name) {
    }
}
