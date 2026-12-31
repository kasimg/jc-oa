package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjectView;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 项目聚合行出参 (契约 §1 逐键, 键序照前端 Project 接口): 顶层标量 + 三组多人尾部;
 * stages/tags/members 与嵌套动态段保 List/Object; 三组多人空档恒出 [] 不出 null。
 * B3 起挂三件套: 顶层新挂客户显示两格 (@Masked 登记即入配置面, wire 键独立 = 独立开关,
 * 与 customers 键的 name/short 格互不牵连) —— 登记默认 customerShort=VISIBLE (简称无披露面) /
 * customerName=HIDE (全称相对敏感, 无配置最保守); pm 基线「只能看简称」由 V59 显式钉,
 * admin/business/bdirector/finance 全称档同 V59。hide 的 ap/ar 全在嵌套 Item/PricingLine/Range
 * 三件套上 (既有格不动)。
 *
 * <p>行谓词接驳 (FA2 面 4): mine 裁行四组名 + self 白名单 parties 归属 + 可见项目集 id
 * 经 {@link RowProjectView} 自报 (谓词判法不变, 面 1 RowIdView 同款思路)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectRowView(String id, String name, String pm, String state, String customer,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY) String customerName,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.CONTACT)
        List<ProjectContactView> customerContacts,
        String started, String deadline, Object accuracy, String createdAt,
        List<Object> stages, List<Object> tags, List<Object> members, int insiders,
        List<ProjectPartyView> parties, List<ProjectPricingLineView> pricing,
        List<ProjectPricingTierView> lines,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ar,
        String customerStageId, String customerStageName,
        List<ProjectLogView> logs, List<ProjectPricingLogView> pricingLogs,
        List<ProjectDailyView> daily, List<ProjectDailyLogView> dailyLogs,
        List<String> urges, List<String> pms, List<String> bizOwners, String bizOwner,
        List<String> assistants, String createdBy,
        List<String> customerStageIds, List<String> customerStageNames,
        List<ProjectPricingRowView> pricingRows,
        /** 删除审批在途 (V327 主数据删除; 前端锁按钮/显「删除审核中」) */
        boolean deletePending,
        /** 所属客户永久锁定 (ADR 0014; 前端展示原因 + 新建项目指引) */
        boolean customerLocked, List<String> customerLockReasons, String customerChangeGuide,
        /** 换客户提示: 是否存在原客户关联合同/询报价 (详情按读取权限过滤) */
        boolean customerChangeHasLinks, List<ProjectCustomerUnlinkView> customerChangeUnlinks) implements RowProjectView {

    /** mine 行裁四组名自报 (pm/pms/members/assistants 与 Map 行同键同值同形) */
    @Override
    public ScopeRules.People rowPeople() {
        return new ScopeRules.People(pm, pms, members, assistants);
    }

    /** ProjectTabScopeRules 完整 4 类业务关系快照 (含 bizOwner/bizOwners) */
    @Override
    public com.jc.oa.common.permission.ProjectTabScopeRules.ProjectPeople rowProjectPeople() {
        return new com.jc.oa.common.permission.ProjectTabScopeRules.ProjectPeople(
                pm, pms, bizOwner, bizOwners, members, assistants);
    }

    /** supplier self 白名单 parties 归属段自报 (与 Map 行 parties 键同值同形) */
    @Override
    public Object rowParties() {
        return parties;
    }

    /** 可见项目集 (读链 ④ 连带判据) 行 id 自报 */
    @Override
    public Object rowId() {
        return id;
    }
}
