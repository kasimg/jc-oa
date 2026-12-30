package com.jc.oa.project.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.common.base.OaTime;
import static com.jc.oa.common.base.OaConstants.EMPTY;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectAdvanceRequest;
import com.jc.oa.project.dto.ProjectMemberRequest;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.dto.ProjectTerminateRequest;
import com.jc.oa.project.dto.ProjectUrgeRequest;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.service.ProjectFlatPricingValidator.FlatPlan;
import com.jc.oa.project.service.support.ProjectPricingLineSupport;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import com.jc.oa.project.service.support.ProjectWriteSupport;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.factory.ProjectFactory;
import com.jc.oa.project.enums.ProjectLogActionEnum;
/**
 * 项目写服务 (主档/状态机/成员/催办): create/update 走 V297 三层计价写链
 * ({@link ProjectLineWriteService}); 客户环节单选 → 执行环节自动带出; ar 上移客户环节级。
 */
@Service
@RequiredArgsConstructor
public class ProjectWriteService {
    private final PrjProjectMapper projectMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjSupplierRefMapper supplierRefMapper;
    private final PrjDictRefMapper dictRefMapper;
    private final ProjectPricingConfigValidator pricingConfigValidator;
    private final ProjectLogWriter logs;
    private final ProjectQueryService queryService;
    private final ProjectTouchScopeValidator touchScope;
    private final PointGate gate;
    private final ProjectPersonnelGuard personnel;
    private final ProjectNameGuard nameGuard;
    private final ProjectContactValidator contactValidator;
    private final ProjectFactory factory;
    private final ProjectLineWriteService lineWriteService;
    private final ProjectFlatPricingValidator flatValidator;
    private final ProjectFlatPricingWriteService flatWriteService;
    private final ProjectPeriodValidator periodValidator;
    private final ProjectAccountingWriteService accounting;
    private final ProjectPricingHistoryHook pricingHistoryHook;
    private final ProjectPricingChangeValidator pricingChangeValidator;
    private final ProjectCustomerLockValidator customerLockValidator;
    private final ProjectCustomerLockWriteService customerLockWrite;
    private final ProjectCustomerChangeWriter customerChange;
    @Transactional
    public ProjectRowView create(ProjectSaveRequest req) {
        periodValidator.assertPeriod(req.started(), req.deadline());
        FlatPlan flat = flatValidator.resolve(req, null);
        Resolved resolved = flat != null ? new Resolved(flat.firstStageId(), flat.stages) : resolveStages(req);
        if (flat == null) {
            ProjectPricingLineSupport.assertLinesComplete(req.pricing());
            ProjectPricingLineSupport.assertLinesInDict(dictRefMapper, req.pricing());
            ProjectPricingLineSupport.assertLineStages(resolved.stages(), req.lines());
            ProjectPricingLineSupport.assertLinesInStages(resolved.stages(), req.pricing());
        }
        contactValidator.assertInCustomer(ProjectMapping.normalizeExternal(req.customerContacts()), parseCustomer(req.customer()));
        PrjProjectEntity entity = factory.project(ProjectWriteSupport.nextCode(projectMapper), req, resolved.stages(),
                resolved.stageId(), personnel.plan(req.createDefaulted(), null));
        applyFlatMain(entity, flat, req);
        nameGuard.assertSavable(entity.getName(), entity.getCustomerId(), null, null);
        DupKeyGuard.guard(() -> projectMapper.insert(entity), ProjectErrorCode.DUP_UKS);
        replacePricing(entity.getId(), resolved.stages(), req, flat);
        customerLockWrite.recordManualDoneIfPositive(entity.getId(), "create_pricing");
        pricingHistoryHook.recordProjectChanges(entity.getId(), ProjectPricingHistoryHook.Snapshot.empty(),
                pricingHistoryHook.captureProject(entity.getId()), req.reason());
        boolean withPricing = flat != null ? !flat.rows.isEmpty()
                : req.lines() != null || req.pricing() != null && !req.pricing().isEmpty();
        logs.change(entity.getId(), ProjectLogActionEnum.CREATE, null, null, null,
                withPricing ? ProjectConstants.LOG_CREATE_AND_PRICE : ProjectConstants.LOG_CREATE);
        return queryService.rowOf(entity.getId());
    }
    /** flat 建项目主档: 多客户环节数组 + 首行 AR; 非 flat 保持老 ar 行/project.ar 兼底 */
    private static void applyFlatMain(PrjProjectEntity entity, FlatPlan flat, ProjectSaveRequest req) {
        if (flat != null) {
            entity.setCustomerStageIds(ProjectMapping.toJson(flat.customerStageIds));
            entity.setArPrice(ProjectMapping.num(flat.ar));
        } else if (entity.getArPrice() == null) {
            entity.setArPrice(ProjectMapping.num(ProjectWriteSupport.arFrom(req)));
        }
    }
    @Transactional
    public ProjectRowView update(ProjectSaveRequest req) {
        PrjProjectEntity current = touchScope.requireForUpdate(req.id());
        Long targetCustomer = customerLockValidator.target(current, req.customer());
        boolean customerChanged = customerLockValidator.changed(current, targetCustomer);
        if (customerChanged) req = customerLockValidator.prepare(current, req, targetCustomer);
        periodValidator.assertPeriod(req.started(), req.deadline());
        ProjectPersonnel.Plan plan = personnel.plan(req, current, customerChanged);
        ProjectPricingHistoryHook.Snapshot beforeHistory = pricingHistoryHook.captureProject(current.getId());
        String name = OaTexts.trim(req.name());
        nameGuard.assertSavable(name, targetCustomer, current.getId(), current.getName());
        FlatPlan flat = flatValidator.resolve(req, current.getId());
        List<PrjPricingEntity> oldRows = customerPricing(current.getId());
        List<String> mergedStages = flat != null ? flat.stages : mergedStages(req, current);
        if (flat == null) assertUpdatePricing(req, mergedStages, oldRows);
        if (req.customerContacts() != null) {
            contactValidator.assertInCustomer(ProjectMapping.normalizeExternal(req.customerContacts()),
                    targetCustomer);
        }
        customerLockWrite.recordManualDoneIfPositive(current.getId(), "pricing_before");
        updateMain(current.getId(), req, plan, ProjectWriteSupport.arFrom(req), flat);
        if (flat != null) {
            flatWriteService.apply(current.getId(), flat, Boolean.TRUE.equals(req.confirmUnitPriceReset()));
        } else if (req.lines() != null || req.pricing() != null) {
            replacePricing(current.getId(), mergedStages, req, null);
        }
        customerLockWrite.recordManualDoneIfPositive(current.getId(), "pricing_after");
        ProjectPricingHistoryHook.Snapshot afterHistory = pricingHistoryHook.captureProject(current.getId());
        pricingChangeValidator.requireProjectReason(beforeHistory.customerLines(), afterHistory.customerLines(),
                beforeHistory.execDetails(), afterHistory.execDetails(), req.reason());
        pricingHistoryHook.recordProjectChanges(current.getId(), beforeHistory, afterHistory, req.reason());
        if (customerChanged) customerChange.unlinkOldLinks(current);
        List<PrjPricingEntity> newRows = customerPricing(current.getId());
        ProjectCustomerChangeWriter.LogEntry entry = customerChange.logEntry(current, targetCustomer,
                customerChanged, ProjectPersonnel.changes(current, plan),
                ProjectWriteSupport.pricingDetail(oldRows, newRows));
        logs.change(current.getId(), ProjectLogActionEnum.MAINTAIN, null,
                entry.from(), entry.to(), entry.detail());
        return queryService.rowOf(current.getId());
    }
    @Transactional
    public ProjectRowView advance(ProjectAdvanceRequest req) {
        PrjProjectEntity current = touchScope.require(req.id());
        if (!ProjectMapping.advanceable(current.getStatus())) {
            throw ProjectErrorCode.NOT_ADVANCEABLE.of();
        }
        int from = current.getStatus();
        int to = from + 1;
        gateEdge(to);
        logs.status(current.getId(), from, to, null);
        logs.change(current.getId(), ProjectLogActionEnum.ADVANCE, null, null, null,
                String.format(ProjectConstants.FMT_STATE_CHANGE, ProjectMapping.stateText(from), ProjectMapping.stateText(to), OaTexts.trim(req.detail())));
        patchStatus(current.getId(), to);
        accounting.recompute(current.getId(), ProjectAccountingConstants.TRIGGER_PROJECT_ADVANCE);
        return queryService.rowOf(current.getId());
    }
    @Transactional
    public ProjectRowView terminate(ProjectTerminateRequest req) {
        PrjProjectEntity current = touchScope.require(req.id());
        String reason = req.reason() == null ? EMPTY : OaTexts.trim(req.reason());
        if (reason.isEmpty()) {
            throw ProjectErrorCode.TERMINATE_REASON_REQUIRED.of();
        }
        Integer from = current.getStatus();
        if (from != null && from == 6) {
            throw ProjectErrorCode.NOT_ADVANCEABLE.of();
        }
        logs.status(current.getId(), from, 6, reason);
        logs.change(current.getId(), ProjectLogActionEnum.TERMINATE, null, null, null,
                String.format(ProjectConstants.FMT_TERMINATE_TO, ProjectMapping.stateText(from), reason));
        patchStatus(current.getId(), 6);
        accounting.recompute(current.getId(), ProjectAccountingConstants.TRIGGER_PROJECT_TERMINATE);
        return queryService.rowOf(current.getId());
    }
    @Transactional
    public ProjectRowView memberAdd(ProjectMemberRequest req) {
        PrjProjectEntity current = touchScope.require(req.id());
        List<Object> members = new ArrayList<>(ProjectMapping.parseList(current.getMembers()));
        members.add(OaTexts.trim(req.name()));
        projectMapper.updateById(factory.memberPatch(current.getId(), ProjectMapping.toJson(members)));
        logs.change(current.getId(), ProjectLogActionEnum.MEMBER_ADD, null, null, null, OaTexts.trim(req.name()));
        return queryService.rowOf(current.getId());
    }
    @Transactional
    public ProjectRowView urge(ProjectUrgeRequest req) {
        PrjProjectEntity current = touchScope.require(req.id());
        Long supId = ProjectPricingSupport.parseSup(req.sup());
        String name = ProjectPricingSupport.supName(supplierRefMapper, supId);
        logs.change(current.getId(), ProjectLogActionEnum.URGE, OaTexts.trim(req.sup()), null, null,
                String.format(ProjectConstants.FMT_URGE_TO, name));
        return queryService.rowOf(current.getId());
    }
    /** update 非平铺计价闸: 完整性/字典/环节校验 (新三层行与旧库行分开判, 老路径零改) */
    private void assertUpdatePricing(ProjectSaveRequest req, List<String> mergedStages,
            List<PrjPricingEntity> oldRows) {
        ProjectPricingLineSupport.assertLinesComplete(req.pricing());
        ProjectPricingLineSupport.assertLinesInDict(dictRefMapper, req.pricing());
        ProjectPricingLineSupport.assertLineStages(mergedStages, req.lines());
        if (req.lines() == null) {
            if (req.pricing() != null) {
                ProjectPricingLineSupport.assertLinesInStages(mergedStages, req.pricing());
            } else {
                ProjectPricingLineSupport.assertRowsInStages(mergedStages, oldRows);
            }
        }
    }

    /** 客户环节解析结果: stageId=null 表示 legacy (未选客户环节), stages 来自 req.stages() */
    private record Resolved(Long stageId, List<String> stages) {
    }

    /** 客户环节单选 → 执行环节集合由客户环节字典展开; 缺省回落 req.stages() (legacy 兼容) */
    private Resolved resolveStages(ProjectSaveRequest req) {
        if (!OaTexts.hasText(req.customerStage())) {
            return new Resolved(null, req.stages() == null ? List.of() : req.stages());
        }
        PrjCustomerStageEntity stage = pricingConfigValidator.stageOrNull(req.customerStage());
        return new Resolved(stage.getId(), PricingConfigMapping.stringList(stage.getStages()));
    }

    /** update 口径环节集合: 客户环节 → 字典 stages; 否则请求 stages; 否则库里现值 */
    private List<String> mergedStages(ProjectSaveRequest req, PrjProjectEntity current) {
        if (OaTexts.hasText(req.customerStage())) {
            return resolveStages(req).stages();
        }
        return ProjectPricingSupport.mergedStages(req.stages(), current.getAcceptanceStages());
    }

    private void replacePricing(long projectId, List<String> stages, ProjectSaveRequest req,
            FlatPlan flat) {
        if (flat != null) {
            flatWriteService.apply(projectId, flat);
        } else if (req.lines() != null) {
            lineWriteService.apply(projectId, stages, req.lines());
        } else if (req.pricing() != null) {
            lineWriteService.applyLegacy(projectId, stages, req.pricing());
        }
    }

    private void gateEdge(int to) {
        String point = switch (to) {
            case 1 -> ProjectConstants.STATUS_EXEC;
            case 2 -> ProjectConstants.STATUS_ACCEPT;
            case 3 -> ProjectConstants.STATUS_RECON;
            case 4 -> ProjectConstants.STATUS_INVOICE;
            case 5 -> ProjectConstants.STATUS_PAID;
            default -> null;
        };
        if (point == null || !gate.holds(point)) {
            throw ProjectErrorCode.EDGE_FORBIDDEN.of(ProjectMapping.stateText(to));
        }
    }

    private void updateMain(long id, ProjectSaveRequest req, ProjectPersonnel.Plan plan, Object ar,
            FlatPlan flat) {
        LambdaUpdateWrapper<PrjProjectEntity> main = new LambdaUpdateWrapper<PrjProjectEntity>()
                .eq(PrjProjectEntity::getId, id)
                .set(PrjProjectEntity::getName, OaTexts.trim(req.name()))
                .set(PrjProjectEntity::getPm, plan.pm())
                .set(PrjProjectEntity::getBizOwner, plan.bizOwner())
                .set(PrjProjectEntity::getStartOn, ProjectMapping.parseDate(req.started()))
                .set(PrjProjectEntity::getEndOn, ProjectMapping.parseDate(req.deadline()))
                .set(PrjProjectEntity::getAccuracy, ProjectMapping.num(req.accuracy()))
                .set(PrjProjectEntity::getInsiderCount, req.insiders() == null ? 0 : req.insiders())
                .set(PrjProjectEntity::getUpdatedAt, OaTime.now());
        if (!OaTexts.trim(req.customer()).isEmpty()) {
            main.set(PrjProjectEntity::getCustomerId, parseCustomer(req.customer()));
        }
        if (flat != null) {
            main.set(PrjProjectEntity::getArPrice, ProjectMapping.num(flat.ar));
        } else if (ar != null) {
            main.set(PrjProjectEntity::getArPrice, ProjectMapping.num(ar));
        }
        DupKeyGuard.guard(() -> {
            projectMapper.update(null, main);
            projectMapper.updateById(factory.jsonPatch(id, req, plan,
                    flat == null ? null : flat.customerStageIds,
                    flat == null ? null : flat.stages));
        }, ProjectErrorCode.DUP_UKS);
    }

    private void patchStatus(long id, int status) { projectMapper.updateById(factory.statusPatch(id, status)); }

    private List<PrjPricingEntity> customerPricing(long projectId) {
        return pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId)
                .orderByAsc(PrjPricingEntity::getId));
    }

    private static Long parseCustomer(String customer) { return ProjectMapping.parseSup(customer); }
}
