package com.jc.oa.project.service;

import com.jc.oa.common.base.OaExpiryUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.supplier.service.SupplierGateQuery;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectPartyRemoveRequest;
import com.jc.oa.project.dto.ProjectPartyRequest;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import java.util.Map;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.factory.ProjectFactory;
import com.jc.oa.project.enums.ProjectLogActionEnum;

/**
 * 项目写服务 · 供应商计价面 (契约 §2): party-add / pricing-save。(区间 CRUD 在
 * ProjectRangeService —— checkstyle 300 行上限倒逼拆分。)
 * 留痕 target=供应商名 (pricingLogs 投影); 新增供应商 ap 非 null 建起始区间,
 * flat 改价抹平区间历史且 done/baseDone 按组合保留 (AGENTS.md pricing-ranges 定稿)。
 */
@Service
@RequiredArgsConstructor
public class ProjectPricingService {

    /** 新增供应商时建立的起始区间固定文案 (抓包 project-20260806-1 同款) */
    static final String START_RANGE_NOTE = ProjectConstants.START_RANGE_NOTE;

    private final PrjProjectMapper projectMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjSupplierRefMapper supplierRefMapper;
    private final ProjectLogWriter logs;
    private final ProjectQueryService queryService;
    private final ProjectFactory factory;
    private final SupplierGateQuery supplierGateQuery;
    private final ProjectPricingHistoryHook pricingHistoryHook;
    private final ProjectLineValidator lineValidator;
    private final ProjectPricingChangeValidator changeValidator;
    private final ProjectTouchScopeValidator touchScope;
    private final ProjectPartyRemoveValidator partyRemoveValidator;

    /** 新增供应商 (新 party 组): ap 非 null 建起始区间; logs「新增供应商」+ pricingLogs「新增供应商价格条目」 */
    @Transactional
    public ProjectRowView partyAdd(ProjectPartyRequest req) {
        PrjProjectEntity project = touchScope.require(req.id());
        Long supId = ProjectPricingSupport.parseSup(req.sup());
        List<PrjPricingEntity> selfRows = ProjectPricingSupport.requireSelfRows(pricingMapper, project.getId());
        requireEnabledProfile(supId);
        if (partyCount(project.getId(), supId) > 0) {
            throw ProjectErrorCode.PARTY_IN_PROJECT.of();
        }
        List<ProjectPartyRequest.Item> items = safeItems(req);
        assertNoDuplicateCombo(items);
        ProjectPricingSupport.assertCombosInSelf(selfRows, items);
        String name = ProjectPricingSupport.supName(supplierRefMapper, supId);
        List<PricingHistoryInput.SupplierLine> historyBefore = pricingHistoryHook.captureSupplier(project.getId(), supId);
        for (int i = 0; i < items.size(); i++) {
            ProjectPartyRequest.Item item = items.get(i);
            PrjPricingEntity combo = ProjectPricingSupport.resolveCombo(selfRows, item);
            insertPartyRow(project.getId(), supId, combo, item.ap(), i, startRanges(item), null);
            writeAddLogs(project.getId(), name, item);
        }
        pricingHistoryHook.recordSupplierChanges(project.getId(), supId, historyBefore,
                pricingHistoryHook.captureSupplier(project.getId(), supId),
                OaTexts.firstNonBlank(OaTexts.trim(req.reason()), PricingHistoryConstants.REASON_PARTY_ADD),
                null, "party_add");
        return queryService.rowOf(project.getId());
    }

    /** 计价明细 flat 全量重写: 抹平区间历史 (ranges=[]), done/baseDone 按组合保留; logs「维护计价明细」 */
    @Transactional
    public ProjectRowView pricingSave(ProjectPartyRequest req) {
        PrjProjectEntity project = touchScope.require(req.id());
        Long supId = ProjectPricingSupport.parseSup(req.sup());
        List<PrjPricingEntity> selfRows = ProjectPricingSupport.requireSelfRows(pricingMapper, project.getId());
        if (partyCount(project.getId(), supId) == 0) {
            throw ProjectErrorCode.SUP_NOT_IN_PROJECT.of();
        }
        requireEnabledProfile(supId);
        List<PricingHistoryInput.SupplierLine> historyBefore = pricingHistoryHook.captureSupplier(project.getId(), supId);
        Map<String, PrjPricingEntity> oldByCombo = new LinkedHashMap<>();
        for (PrjPricingEntity old : partyRows(project.getId(), supId)) {
            oldByCombo.put(oldKey(old), old);
        }
        List<ProjectPartyRequest.Item> items = safeItems(req);
        assertNoDuplicateCombo(items);
        ProjectPricingSupport.assertCombosInSelf(selfRows, items);
        lineValidator.assertUnmountedUnlocked(project.getId(), supId, selfRows, oldByCombo, items);
        deletePartyRows(project.getId(), supId);
        for (int i = 0; i < items.size(); i++) {
            ProjectPartyRequest.Item item = items.get(i);
            PrjPricingEntity combo = ProjectPricingSupport.resolveCombo(selfRows, item);
            PrjPricingEntity old = oldByCombo.get(oldKeyOf(combo));
            if (old == null) {
                old = oldByCombo.get(ProjectPricingSupport.rowKey(combo));
            }
            boolean keepRanges = Boolean.TRUE.equals(item.preserveRanges()) && old != null;
            List<Map<String, Object>> ranges = keepRanges ? ProjectMapping.parseRanges(old.getRanges()) : List.of();
            Object ap = keepRanges ? old.getApPrice() : item.ap();
            insertPartyRow(project.getId(), supId, combo, ap, i, ranges, old);
        }
        List<PricingHistoryInput.SupplierLine> historyAfter =
                pricingHistoryHook.captureSupplier(project.getId(), supId);
        changeValidator.requireSupplierReason(historyBefore, historyAfter, req.reason());
        logs.change(project.getId(), ProjectLogActionEnum.PRICING_MAINTAIN, null, null, null,
                String.format(ProjectConstants.FMT_PRICING_ITEMS, ProjectPricingSupport.supName(supplierRefMapper, supId), items.size()));
        pricingHistoryHook.recordSupplierChanges(project.getId(), supId, historyBefore, historyAfter,
                OaTexts.trim(req.reason()), null, "pricing_save");
        return queryService.rowOf(project.getId());
    }

    /**
     * 移除项目供应商挂载 (ADR-0014): 原因必填; 有业务数据不硬拦; 只逻辑删该供应商在本项目的
     * 计价行 (含区间), 业务记录与供应商档案保留; 项目日志 + 计价台账留痕。
     */
    @Transactional
    public ProjectRowView partyRemove(ProjectPartyRemoveRequest req) {
        PrjProjectEntity project = touchScope.require(req.id());
        Long supId = ProjectPricingSupport.parseSup(req.sup());
        String reason = partyRemoveValidator.requireReason(req.reason());
        List<PrjPricingEntity> rows = partyRows(project.getId(), supId);
        partyRemoveValidator.requireMounted(rows);
        String name = ProjectPricingSupport.supName(supplierRefMapper, supId);
        List<PricingHistoryInput.SupplierLine> historyBefore = pricingHistoryHook.captureSupplier(project.getId(), supId);
        deletePartyRows(project.getId(), supId);
        logs.change(project.getId(), ProjectLogActionEnum.SUPPLIER_REMOVE, null, null, null,
                String.format(ProjectConstants.FMT_PARTY_REMOVE, name, rows.size(), reason));
        pricingHistoryHook.recordSupplierChanges(project.getId(), supId, historyBefore, List.of(),
                reason, null, "party_remove");
        return queryService.rowOf(project.getId());
    }

    // ---------------------------------------------------------------- 内部

    /**
     * 供应商档案存在性+状态闸 (kasim 2026-10-18 定案: 仅启用 status=0 可被添加为项目供应商,
     * 待完善 2/停用 1 都拒; 档案查无先于 PRJ-0014 —— 不存在的供应商不可能已在项目)
     * + 材料过期闸 (必填与展示统一 B3 定案 5: PRJ-0034, 判定单源 OaExpiryUtils.materialExpired,
     * 与前端 materialRows 同口径)。
     * status 列 NOT NULL DEFAULT 0 (V9), Integer 口径 null 保守拒, 照 SupplierWriteService.toggle 先例。
     */
    private void requireEnabledProfile(Long supId) {
        PrjSupplierRefMapper.SupProfile profile = supplierRefMapper.supProfileOf(supId);
        if (profile == null) {
            throw ProjectErrorCode.SUP_PROFILE_MISSING.of(ProjectMapping.supNo(supId));
        }
        if (!supplierGateQuery.enabled(profile.status())) {
            throw ProjectErrorCode.SUP_NOT_ENABLED.of(profile.name(),
                    supplierGateQuery.stateText(profile.status()));
        }
        // 合同源暂无后端表 (S 线待裁决), 传 null = 该源不拦, 见 OaExpiryUtils.materialExpired;
        // 证件有效期两列都传, 判定按团队类型取列 (2026-10-30 并轨: 企业=legal_id_expiry)
        if (OaExpiryUtils.materialExpired(profile.teamType(), profile.licenseExpiry(), profile.legalIdExpiry(),
                profile.personIdExpiry(), profile.creditReportExpiry(), null)) {
            throw ProjectErrorCode.SUP_MATERIAL_EXPIRED.of(profile.name());
        }
    }

    private void writeAddLogs(long projectId, String name, ProjectPartyRequest.Item item) {
        String combo = ProjectMapping.combo(item.type(), item.unit(), item.stage());
        logs.change(projectId, ProjectLogActionEnum.SUPPLIER_ADD, null, null, null,
                String.format(ProjectConstants.FMT_PRICING_ENTRY, name, combo, ProjectMapping.apText(ProjectMapping.num(item.ap()))));
        logs.change(projectId, ProjectLogActionEnum.PRICE_ENTRY_ADD, name, null, combo, null);
    }

    /** 供应商侧条目落库; old 非 null 时保留其 baseDone/doneQty (flat 重写不丢完成量) */
    private void insertPartyRow(long projectId, Long supId, PrjPricingEntity combo,
            Object ap, int sortNo, List<Map<String, Object>> ranges, PrjPricingEntity old) {
        pricingMapper.insert(factory.supplierLine(projectId, supId, combo, ap, sortNo, ranges, old));
    }

    /** ap 非 null → 起始区间 [今天, 2099-12-31] (ap null = 价未定, 不建区间) */
    private List<Map<String, Object>> startRanges(ProjectPartyRequest.Item item) {
        BigDecimal ap = ProjectMapping.num(item.ap());
        if (ap == null) {
            return List.of();
        }
        Map<String, Object> range = new LinkedHashMap<>();
        range.put(ProjectConstants.AP, ap);
        range.put(ProjectConstants.AR, null);
        range.put(ProjectConstants.FROM, OaTime.today().toString());
        range.put(ProjectConstants.TO, ProjectConstants.RANGE_END);
        range.put(ProjectConstants.NOTE, START_RANGE_NOTE);
        return List.of(range);
    }

    private void assertNoDuplicateCombo(List<ProjectPartyRequest.Item> items) {
        List<String> seen = new ArrayList<>();
        for (ProjectPartyRequest.Item item : items) {
            String key = ProjectPricingSupport.itemKey(item);
            if (seen.contains(key)) {
                throw ProjectErrorCode.PRICING_KEY_DUP.of(key);
            }
            seen.add(key);
        }
    }

    /** 旧挂载行匹配键: 执行计价明细主键优先, 存量无主键行回落 legacy 组合键 */
    private static String oldKey(PrjPricingEntity row) {
        return row.getCombinationRowId() == null ? ProjectPricingSupport.rowKey(row)
                : String.valueOf(row.getCombinationRowId());
    }

    private static String oldKeyOf(PrjPricingEntity combo) {
        return combo.getId() == null ? ProjectPricingSupport.rowKey(combo) : String.valueOf(combo.getId());
    }

    private void deletePartyRows(long projectId, Long supId) {
        pricingMapper.delete(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .eq(PrjPricingEntity::getSupplierId, supId));
    }

    private List<PrjPricingEntity> partyRows(long projectId, Long supId) {
        return pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .eq(PrjPricingEntity::getSupplierId, supId)
                .orderByAsc(PrjPricingEntity::getId));
    }

    private long partyCount(long projectId, Long supId) {
        return pricingMapper.selectCount(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .eq(PrjPricingEntity::getSupplierId, supId));
    }

    private static List<ProjectPartyRequest.Item> safeItems(ProjectPartyRequest req) {
        return req.items() == null ? List.of() : req.items();
    }
}
