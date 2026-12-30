package com.jc.oa.project.factory;

import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.DailyReportEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.ProjectLogWriter;
import com.jc.oa.project.service.ProjectPersonnel;

/**
 * 项目域实体初始化出口): 主档新行/JSONB patch/状态 patch/客户侧计价行的「造行」单点。
 * 发号 (project-yyyyMMdd-N) 依赖主档表查重, 留在 ProjectWriteService;
 * 人事计划由 {@link ProjectPersonnel} 算好传入, 本类只落列。
 */
@Component
public class ProjectFactory {

    /** 项目主档新行: code 服务端发号后传入, 初始态试标中, members 落请求名单 (E2③-A, 与 member-add 同形状) */
    public PrjProjectEntity project(String code, ProjectSaveRequest req, List<String> stages,
            Long customerStageId, ProjectPersonnel.Plan plan) {
        PrjProjectEntity entity = new PrjProjectEntity();
        entity.setCode(code);
        applyBase(entity, req, plan);
        entity.setAcceptanceStages(ProjectMapping.toJson(stages == null ? List.of() : stages));
        entity.setCustomerStageId(customerStageId);
        entity.setCustomerStageIds(ProjectMapping.toJson(customerStageId == null ? List.of()
                : List.of(String.valueOf(customerStageId))));
        entity.setArPrice(ProjectMapping.num(req.ar()));
        entity.setStatus(0);
        entity.setMembers(ProjectMapping.toJson(members(req)));
        return entity;
    }

    /** create 的 members 归一: null = 空表; 各项 trim, 空白项丢弃 (member-add 用 @NotBlank 拦, 列表形状在此滤) */
    private static List<String> members(ProjectSaveRequest req) {
        return req.members() == null ? List.of()
                : req.members().stream().map(OaTexts::trim).filter(OaTexts::hasText).toList();
    }

    /** 成员追加 patch (members JSONB append 由调用方拼好) */
    public PrjProjectEntity memberPatch(long id, String membersJson) {
        PrjProjectEntity patch = new PrjProjectEntity();
        patch.setId(id);
        patch.setMembers(membersJson);
        return patch;
    }

    /**
     * 验收环节 / 标签 / 三组多人 JSONB 更新 patch。stages/tags 漏带 (null) → 不 set 保留库里现值
     * (updateById 的 NOT_NULL 默认策略跳过 null 列, 本仓无自定义 field-strategy; API 直调漏带从
     * 「清空」变「保留」= 暗病修复预期, 前端恒原样带回零变化); 三组多人 plan 的「没带保持现值」口径不变。
     */
    public PrjProjectEntity jsonPatch(long id, ProjectSaveRequest req, ProjectPersonnel.Plan plan,
            List<String> flatStageIds, List<String> flatStages) {
        PrjProjectEntity patch = new PrjProjectEntity();
        patch.setId(id);
        if (flatStageIds != null) {
            patch.setAcceptanceStages(ProjectMapping.toJson(flatStages));
            patch.setCustomerStageIds(ProjectMapping.toJson(flatStageIds));
            patch.setCustomerStageId(ProjectMapping.num(flatStageIds.get(0)) == null
                    ? null : ProjectMapping.num(flatStageIds.get(0)).longValue());
        } else {
            if (req.stages() != null) {
                patch.setAcceptanceStages(ProjectMapping.toJson(req.stages()));
            }
            if (OaTexts.hasText(req.customerStage())) {
                Long csId = ProjectMapping.num(req.customerStage()) == null
                        ? null : ProjectMapping.num(req.customerStage()).longValue();
                patch.setCustomerStageId(csId);
                patch.setCustomerStageIds(ProjectMapping.toJson(csId == null ? List.of()
                        : List.of(String.valueOf(csId))));
            }
            if (req.ar() != null) {
                patch.setArPrice(ProjectMapping.num(req.ar()));
            }
        }
        if (req.tags() != null) {
            patch.setTags(ProjectMapping.toJson(req.tags()));
        }
        // 客户对接人: 缺键 = 保持库里现值, 空数组 = 清空 (客户域 contacts 同口径)
        if (req.customerContacts() != null) {
            patch.setCustomerContacts(
                    ProjectMapping.toJson(ProjectMapping.normalizeExternal(req.customerContacts())));
        }
        patch.setPms(plan.pmsJson());
        patch.setBizOwners(plan.bizOwnersJson());
        patch.setAssistants(plan.assistantsJson());
        return patch;
    }

    /** 状态推进/终止 patch */
    public PrjProjectEntity statusPatch(long id, int status) {
        PrjProjectEntity patch = new PrjProjectEntity();
        patch.setId(id);
        patch.setStatus(status);
        return patch;
    }

    /** 客户侧计价行 (supplier_id 恒 null; done 由请求带回, baseDone 客户侧恒 0, ranges 空表) */
    public DailyReportEntity dailyReport(long projectId, Long supId, LocalDate date,
            String qtyJson, String peopleJson) {
        DailyReportEntity row = new DailyReportEntity();
        row.setProjectId(projectId);
        row.setSupplierId(supId);
        row.setReportDate(date);
        row.setQty(qtyJson);
        row.setPeople(peopleJson);
        row.setByName(ProjectLogWriter.currentName());
        return row;
    }

    /** 供应商侧计价行; old 非 null 时保留其 baseDone/doneQty (flat 重写不丢完成量) 与 est/headcount */
    public PrjPricingEntity supplierLine(long projectId, Long supId, PrjPricingEntity combo,
            Object ap, int sortNo, List<Map<String, Object>> ranges, PrjPricingEntity old) {
        PrjPricingEntity row = new PrjPricingEntity();
        row.setProjectId(projectId);
        row.setSupplierId(supId);
        row.setCombinationRowId(combo.getId());
        row.setCustomerPricingId(combo.getCustomerPricingId());
        row.setDataType(OaTexts.text(combo.getDataType()));
        row.setUnit(combo.getUnit());
        row.setStage(combo.getStage());
        row.setApPrice(ProjectMapping.num(ap));
        row.setArPrice(null);
        row.setEstQty(old != null && old.getEstQty() != null ? old.getEstQty() : BigDecimal.ZERO);
        row.setDoneQty(old != null && old.getDoneQty() != null ? old.getDoneQty() : BigDecimal.ZERO);
        row.setBaseDone(old != null && old.getBaseDone() != null ? old.getBaseDone() : BigDecimal.ZERO);
        row.setDoneManual(old != null && old.getDoneManual() != null ? old.getDoneManual() : BigDecimal.ZERO);
        row.setSupplierHeadcount(old == null || old.getSupplierHeadcount() == null ? 0 : old.getSupplierHeadcount());
        row.setSortNo(sortNo);
        row.setRanges(ProjectMapping.toJson(ranges));
        return row;
    }

    public PrjPricingEntity rangesPatch(long id, String rangesJson) {
        PrjPricingEntity patch = new PrjPricingEntity();
        patch.setId(id);
        patch.setRanges(rangesJson);
        return patch;
    }

    /** 请求 → 主档列 (create 路径; update 的可空列清空走 wrapper, 见 ProjectWriteService.updateMain) */
    private void applyBase(PrjProjectEntity entity, ProjectSaveRequest req, ProjectPersonnel.Plan plan) {
        LocalDate started = ProjectMapping.parseDate(req.started());
        if (started == null) {
            throw ProjectErrorCode.START_DATE_FMT.of();
        }
        entity.setName(OaTexts.trim(req.name()));
        entity.setCustomerId(ProjectMapping.parseSup(req.customer()));
        entity.setStartOn(started);
        entity.setEndOn(ProjectMapping.parseDate(req.deadline()));
        entity.setAccuracy(ProjectMapping.num(req.accuracy()));
        entity.setInsiderCount(req.insiders() == null ? 0 : req.insiders());
        entity.setTags(ProjectMapping.toJson(req.tags() == null ? List.of() : req.tags()));
        entity.setCustomerContacts(
                ProjectMapping.toJson(ProjectMapping.normalizeExternal(req.customerContacts())));
        applyPersonnel(entity, plan);
    }

    /** 三组多人落库 (V33 段① 四列 + 两格单值兼容位) */
    private static void applyPersonnel(PrjProjectEntity entity, ProjectPersonnel.Plan plan) {
        entity.setPms(plan.pmsJson());
        entity.setPm(plan.pm());
        entity.setBizOwners(plan.bizOwnersJson());
        entity.setBizOwner(plan.bizOwner());
        entity.setAssistants(plan.assistantsJson());
    }
}
