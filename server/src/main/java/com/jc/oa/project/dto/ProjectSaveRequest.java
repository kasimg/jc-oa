package com.jc.oa.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * POST /api/project/create 与 /update 请求体 (update = id* + 同 create 基础字段 + pricing[])。
 * 契约 §2; 操作人不在 body 内 (A4: 一律从 session 取)。
 *
 * <p>三组多人 (0924-01 / 0925-01, V33 段①) 是 <b>可选</b> 键：带了以数组为准并把首位回写
 * 单值 {@code pm} / {@code biz_owner}，没带则该组保持库里现值 (口径见 {@link
 * com.jc.oa.project.service.ProjectPersonnel})。客户端发来的 {@code bizOwner} 一格不进 DTO，
 * 天然被忽略 —— 兼容格只由服务端按 {@code bizOwners[0]} 派生。</p>
 *
 * <p>数值字段 (accuracy/est/ap/ar/done) 用 Object 承载: 前端混型 number | '' | null
 * (accuracy:''), 服务端 ProjectMapping.num 统一归一, "" / null = 清空或价未定。</p>
 *
 * <p>{@code members} 仅 create 落列 (E2③-A, 与 member-add 同形状: 姓名 trim 去空白项);
 * update 不动该列 —— 成员在页签维护 (member-add / member-remove), 维护链回传原样忽略。</p>
 */
public record ProjectSaveRequest(
        String id,
        @NotBlank(message = "项目名称为必填") String name,
        String customer,
        String pm,
        List<String> pms,
        List<String> bizOwners,
        List<String> assistants,
        @NotBlank(message = "开始时间为必填") String started,
        String deadline,
        Object accuracy,
        Integer insiders,
        List<String> members,
        List<String> tags,
        List<String> stages,
        List<String> customerContacts,
        String customerStage,
        Object ar,
        @Valid List<PricingLine> lines,
        @Valid List<Line> pricing,
        List<String> customerStages,
        @Valid List<PricingRow> pricingRows,
        Boolean confirmUnitPriceReset,
        String reason) {

    /** 平铺旧版计价行 (块内一条客户计价行): customerStage = 所选客户环节 id; queue/remark 选填 */
    public record PricingRow(String id, String customerStage, String type, String unit,
            @Size(max = 100, message = MSG_QUEUE_TOO_LONG) String queue,
            Object ar, Object est, Integer people,
            @Size(max = 500, message = MSG_REMARK_TOO_LONG) String remark,
            @Valid List<StagePrice> stagePrices,
            @Valid List<PricingStageInput> stages,
            Boolean disabled) {
    }

    /** 平铺行按执行环节拆格 (旧形状: 每环节一条明细, 类型/单位沿用客户行) */
    public record StagePrice(String stage, Object ap, Object doneManual, String comboId) {
    }

    /** 执行环节配置 (新形状): 该客户环节下的一个执行环节 + 多条执行计价明细 */
    public record PricingStageInput(String stage, @Valid List<PricingDetailInput> details) {
    }

    /** 执行计价明细输入: 独立类型/单位/队列/备注/项目执行参考价/完成量; comboId/id 命中已有明细 */
    public record PricingDetailInput(String id, String comboId, String type, String unit,
            @Size(max = 100, message = MSG_QUEUE_TOO_LONG) String queue,
            @Size(max = 500, message = MSG_REMARK_TOO_LONG) String remark,
            Object ap, Object doneManual, Object baseDone, Boolean disabled) {
    }

    /** 客户侧/内部计价行 (supplier_id NULL; done 编辑时前端带回保留; remark 选填 ≤500 字) */
    public record Line(String type, String unit, String stage,
            Object est, Object ap, Object ar, Integer people, Object done,
            @Size(max = 500, message = MSG_REMARK_TOO_LONG) String remark) {
    }

    /**
     * 一级明细 (执行环节行, V297 三层结构): 环节 + 组合模板 + 下挂二级组合行。
     * id 缺省按 stage 匹配已有行 (客户环节自动带出的行无需带 id); 有组合行后模板锁定。
     */
    public record PricingLine(String id, String stage, String templateId, Integer sortNo,
            @Valid List<PricingCombo> combos) {
    }

    /**
     * 二级组合行: 因子取值 vals {factorCode: value} + 预估量 est + 执行价 ap (留空 = 价未定)
     * + 手填完成量 doneManual + 平铺共用字段 (ar/people/queue)。baseDone 仅存量/迁移语境由内部回填,
     * 前端编辑只改 doneManual。id 缺省按因子元组匹配已有行。
     */
    public record PricingCombo(String id, Map<String, String> vals, Object est, Object ap,
            Object baseDone, Object doneManual, Integer sortNo,
            @Size(max = 500, message = MSG_REMARK_TOO_LONG) String remark,
            Object ar, Integer people,
            @Size(max = 100, message = MSG_QUEUE_TOO_LONG) String queue) {
    }

    private static final String MSG_QUEUE_TOO_LONG = "队列过长";
    private static final String MSG_REMARK_TOO_LONG = "备注过长";

    /**
     * create 侧漏键归一 (必填与展示统一 B1, 2026-10-19): pms / bizOwners 键缺省在 create 上视同
     * 「一位都没选」, 不许借用 update 的「缺省 = 保持库里现值」语义绕过必填闸 —— create 没有现值可保持。
     * pms 缺但单值 {@code pm} 带了人时仍走塌缩兼容 (0921 老调用方形态, Guard 既有口径);
     * bizOwners 无兼容格, 缺省即空。<b>只有 create 链路调用本方法</b>, update 的 partial 语义一个字节不动。
     */
    public ProjectSaveRequest createDefaulted() {
        return new ProjectSaveRequest(id, name, customer, pm,
                pms == null && pm == null ? List.of() : pms,
                bizOwners == null ? List.of() : bizOwners,
                assistants, started, deadline, accuracy, insiders, members, tags, stages,
                customerContacts == null ? List.of() : customerContacts, customerStage, ar, lines, pricing,
                customerStages, pricingRows, confirmUnitPriceReset, reason);
    }

    /** 换客户归一: 对接人缺键已转为空表 (旧客户对接人不可残留), 商务负责人缺键已由交集代入 */
    public ProjectSaveRequest withSwitchedCustomer(List<String> newBizOwners, List<String> newContacts) {
        return new ProjectSaveRequest(id, name, customer, pm, pms, newBizOwners, assistants, started,
                deadline, accuracy, insiders, members, tags, stages, newContacts, customerStage, ar, lines,
                pricing, customerStages, pricingRows, confirmUnitPriceReset, reason);
    }
}
