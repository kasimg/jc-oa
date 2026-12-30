package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjectIdsView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.customer.CustomerConstants;
import java.util.List;

/**
 * bootstrap tables.contracts 行 / 写端点返回体 —— 抓包 19 键逐个照抄 (system-bootstrap.json, 不含 _v)。
 *
 * <p>口径: 日期与可空文本一律 string (null → ""), 金额受全局约定为 string; 合同状态不产出
 * (V21 定「由日期推算、不落库」, 抓包行内亦无 state 键)。PR4 补刀: JSONB 三列解析成具名
 * DTO (terms/files/projectIds), 顶层 amount 与 terms[].amount 挂 {@code @Masked(HIDE)},
 * 序列化期按 fieldAcl[contracts] 删。FA2 面 1 起 bootstrap 直出本 View (脱敏全走注解链,
 * 老 Map 桥已删; golden-face1 五档逐字节钉平价)。</p>
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 字段级脱敏照此 —— {@code @Masked} + {@code @JsonFilter} + 单键
 * {@code @PolicyKey} 三件套缺一即静默失效。</p>
 *
 * <p>NON_NULL: 嵌套 DTO 的可空组件不发, bootstrap wire 与 JsonNode 直透时代逐字节一致。</p>
 *
 * @param from cus_contract.from_date
 * @param to cus_contract.to_date
 * @param customer cus_contract.customer_id (抓包该值恒空串, 本仓如实落真实 id)
 * @param projectIds prj id 数组 (V31 project_ids)
 * @param at cus_contract.created_at
 * @param by cus_contract.created_by → sys_user.nickname
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {CustomerConstants.KEY_CONTRACTS})
public record ContractView(
        String id,
        String no,
        String name,
        String kind,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String amount,
        String taxRate,
        String from,
        String to,
        String signedOn,
        String owner,
        String customer,
        String note,
        List<ContractTermView> terms,
        List<ContractFileView> files,
        List<String> projectIds,
        String endedOn,
        String endedWhy,
        String at,
        String by) implements RowProjectIdsView {

    /** 行谓词自报 (T-304): contract↔project 多对多, mine 裁行按 projectIds 任一命中 */
    @Override
    public List<String> rowProjectIds() {
        return projectIds;
    }
}
