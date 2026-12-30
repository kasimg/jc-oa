package com.jc.oa.settle.service;

import com.jc.oa.common.web.BizException;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleApplyView;
import com.jc.oa.settle.dto.SettleCreateBatchRequest;
import com.jc.oa.settle.dto.SettleCreateRequest;
import com.jc.oa.settle.dto.SettleDraftSubmitRequest;
import com.jc.oa.settle.dto.SettleIdRequest;
import com.jc.oa.settle.dto.SettleIdsRequest;
import com.jc.oa.settle.dto.SettlePassRequest;
import com.jc.oa.settle.dto.SettleRejectRequest;
import com.jc.oa.settle.dto.SettleResubmitRequest;
import com.jc.oa.settle.dto.SettleUpdatedView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.project.service.ProjectCrossWriteService;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

/**
 * 结算申请状态机动作面 (契约 §2 /create /draft-submit /pass /reject /resubmit /withdraw)。
 * 整批入口统一「锁批 → 校验 → 委托」三段: 锁批与一致性在 {@link SettleApplyValidator},
 * 整批动作体在 {@link SettleBatchWriteService}; 本类只保留发起/草稿提交/六入口转发。
 * act 文案与 mock 逐字; 操作人 = 会话昵称 (A4), 门户 who 为业务字段 (SettleWhoGuard 校验
 * main 联系人, 悬空从宽); data = 重读后的该行聚合。状态闸见 SettleErrorCode; 商务审批格
 * 还过行级资格 (/L2, STL-0007), 见 {@link SettleBizApproveGate}。
 */
@Service
@RequiredArgsConstructor
public class SettleApplyService {

    private final SettleApplyMapper applyMapper;
    private final SettleApplyStepMapper stepMapper;
    private final ProjectCrossWriteService projectWindow;
    private final SettleRefMapper refMapper;
    private final SettleBizApproveGate bizGate;
    private final SettlePricingGate pricingGate;
    private final SettleSupplierGate supplierGate;
    private final SettleLineStore lineStore;
    private final SettleQueryService queryService;
    private final SettleApplyValidator applyValidator;
    private final SettlePayerWriteService payerWriteService;
    private final SettleFactory factory;
    private final SettleApplyNotifier notifier;
    private final SettleBatchWriteService batchWrite;
    private final SettleDraftSubmitBatchWriteService draftBatchWrite;
    private final SettleApplyDeleteWriteService deleteWrite;
    private final SettleEntryValidator entryGate;
    private final SettleTrailWriter trailWriter;
    private final SettlePricingHistoryHook pricingHistoryHook;

    /** /create: 新申请 ver=1; 草稿 steps 空 / 提交 steps=[PM 提交]; 项目留痕照前端 raw.logs.unshift */
    @Transactional
    public SettleApplyView create(SettleCreateRequest req) {
        return createInternal(req, null);
    }

    /** /create-batch: 多供应商一次发起 (V236) —— 同事务全或无 (任一条校验失败整批回滚),
     *  批内共一个 BT- 批次号 */
    @Transactional
    public List<SettleApplyView> createBatch(SettleCreateBatchRequest req) {
        applyValidator.checkBatchItems(req.items());
        List<String> periods = req.items().stream().map(item -> trim(item.month()))
                .filter(period -> !period.isEmpty()).distinct().sorted().toList();
        for (String period : periods) {
            applyMapper.lockApplyCode("settle_apply:" + period);
        }
        String batch = SettleMapping.nextBatchCode(applyMapper);
        DupKeyGuard.guard(() -> applyMapper.insertBatchCode(batch), SettleErrorCode.DUP_UKS);
        List<SettleApplyView> out = new ArrayList<>();
        for (SettleCreateRequest item : req.items()) {
            out.add(createInternal(item, batch));
        }
        return out;
    }

    /** create 内部件 (单张/批量共用): batchCode 空 = 单张发起 (读侧回退自身单号) */
    private SettleApplyView createInternal(SettleCreateRequest req, String batchCode) {
        ArchiveTarget target = validateCreate(req);
        BigDecimal[] totals = lineStore.totals(req.lines());
        boolean draft = Boolean.TRUE.equals(req.asDraft());
        if (!draft) {
            entryGate.checkPortalAccount(target.supplierId(), target.supplierName());
            entryGate.checkAmountTotal(totals[0]);
        }
        Long payerId = payerWriteService.payerIdFor(req.payer());
        SettleApplyEntity row = factory.apply(target, req, totals, !draft, payerId);
        row.setBatchCode(batchCode);
        applyMapper.lockApplyCode("settle_apply:" + target.period());
        row.setCode(SettleMapping.nextApplyCode(applyMapper, target.period()));
        if (!draft) {
            // 发号咨询锁之后再锁项目行 (与批量发起锁序一致), 首次正式提交成功才落锁定事实
            projectWindow.recordSupplierSettleSubmitted(target.projectId());
        }
        DupKeyGuard.guard(() -> applyMapper.insert(row), SettleErrorCode.DUP_UKS);
        lineStore.insertAll(row.getId(), req.lines());
        if (!draft) {
            stepMapper.insert(factory.step(row.getId(), row.getVersion(), SettleConstants.PM_SUBMIT, 1,
                    SettleSession.currentName(), OaTexts.text(row.getRemark())));
            notifier.submitted(row);
        }
        trailWriter.applyStatus(row, row.getVersion() == null ? 1 : row.getVersion(), null,
                row.getStatus(), draft ? "CREATE" : "SUBMIT", OaTexts.text(row.getRemark()),
                OaTime.today());
        pricingHistoryHook.recordApplyStatus(row, row.getStatus(), draft ? "CREATE" : "SUBMIT",
                OaTexts.text(row.getRemark()));
        projectLog(target, totals, draft);
        return queryService.applyRowOf(row.getId());
    }

    /** /draft-submit: 整批草稿 → 待商务审批 */
    @Transactional
    public SettleApplyView draftSubmit(SettleDraftSubmitRequest req) {
        return batchWrite.draftSubmit(applyValidator.lockBatch(req.id()), req);
    }

    /** /draft-submit-batch: ids 各自解析成批取并集, 同事务全或无, 回实际更新行数 */
    @Transactional
    public SettleUpdatedView draftSubmitBatch(SettleIdsRequest req) {
        List<SettleApplyEntity> rows;
        try {
            rows = applyValidator.lockBatches(req.ids());
        } catch (BizException e) {
            String ids = req.ids() == null ? "" : String.join("、", req.ids());
            throw e.getErrorCode().withPrefix("所选批次（" + ids + "）：", e.getMessage());
        }
        return new SettleUpdatedView(draftBatchWrite.draftSubmitBatch(rows));
    }

    /** /pass: 整批通过 (待供应商确认态只记本行确认留痕) */
    @Transactional
    public SettleApplyView pass(SettlePassRequest req) {
        return batchWrite.pass(applyValidator.lockBatch(req.id()), req);
    }

    /** /reject: 整批驳回退回发起人 */
    @Transactional
    public SettleApplyView reject(SettleRejectRequest req) {
        return batchWrite.reject(applyValidator.lockBatch(req.id()), req);
    }

    /** /resubmit: 整批已回退/草稿 → 待商务审批 */
    @Transactional
    public SettleApplyView resubmit(SettleResubmitRequest req) {
        return batchWrite.resubmit(applyValidator.lockBatch(req.id()), req);
    }

    /** /withdraw: 整批待商务审批且发起人本人 → 回草稿 */
    @Transactional
    public SettleApplyView withdraw(SettleIdRequest req) {
        return batchWrite.withdraw(applyValidator.lockBatch(req.id()), req);
    }

    /** /withdraw-batch: ids 各自解析成批取并集, 同事务全或无 */
    @Transactional
    public SettleUpdatedView withdrawBatch(SettleIdsRequest req) {
        return new SettleUpdatedView(batchWrite.withdrawBatch(applyValidator.lockBatches(req.ids())));
    }

    /** /draft-delete: ids 各自解析成批取并集, 草稿物理删 (apply+line+step+关联/载体一并清理) */
    @Transactional
    public SettleUpdatedView draftDelete(SettleIdsRequest req) {
        return new SettleUpdatedView(deleteWrite.draftDelete(applyValidator.lockBatches(req.ids())));
    }

    /** /delete: ids 各自解析成批取并集, 非草稿仅审批中/已回退可物理删 */
    @Transactional
    public SettleUpdatedView deleteSubmitted(SettleIdsRequest req) {
        return new SettleUpdatedView(deleteWrite.deleteSubmitted(applyValidator.lockBatches(req.ids())));
    }

    // ---------- 内部件 ----------

    /** create 校验: 值域/项目/行级范围闸见 {@link SettleApplyValidator}; 计价/供应商状态/组合闸
     *  (STL-0020/0021/0025) + 发起闸 STL-0026, 其余草稿同过 */
    private ArchiveTarget validateCreate(SettleCreateRequest req) {
        SettleProjectRefMapper.PrjRef project = applyValidator.checkCreate(req);
        // 计价数据完整性闸 (无 admin 豁免, 草稿/提交一体), 见 {@link SettlePricingGate}
        pricingGate.requireConfigured(project.pid());
        bizGate.requireOwnerForCreate(project.pid()); // 发起闸 STL-0026 (哑单源头拒, 草稿一体)
        // 供应商档案存在性+状态闸 (STL-0021, 草稿一体), 见 {@link SettleSupplierGate}
        SettleRefMapper.SupRef sup = supplierGate.requireEnabled(SettleMapping.supIdValue(req.sup()));
        // 明细组合闸 (STL-0025, 草稿一体; 一闸两用含供应商绑定校验), 见 {@link SettlePricingGate}
        pricingGate.requireLineCombos(project.pid(), sup.sid(), req.lines());
        return new ArchiveTarget(project.pid(), text(project.pname()), sup.sid(),
                text(sup.sname()), trim(req.month()), trim(req.payMonth()));
    }

    /** 项目变更留痕照前端 (act=存结算草稿/发起结算申请, detail=`{供应商} {周期} 金额 {money}`) —— 项目域窗口 */
    private void projectLog(ArchiveTarget target, BigDecimal[] totals, boolean draft) {
        String detail = String.format(SettleConstants.FMT_PROJECT_DETAIL, target.supplierName(), target.period(),
                SettleMapping.money(totals[0]));
        projectWindow.logSettleApply(target.projectId(), draft, detail);
    }

    /** 落库目标 (项目/供应商 id+名快照 + 周期; 包级: SettleFactory 造行同读) */
    public record ArchiveTarget(Long projectId, String projectName, Long supplierId, String supplierName,
            String period, String payMonth) {
    }
}
