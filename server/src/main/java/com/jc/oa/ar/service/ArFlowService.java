package com.jc.oa.ar.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.ar.ArConstants;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArDunningRequest;
import com.jc.oa.ar.dto.ArFinishEntryRequest;
import com.jc.oa.ar.dto.ArManualEntryRequest;
import com.jc.oa.ar.dto.ArSettleFileRequest;
import com.jc.oa.ar.dto.ArReceivableView;
import com.jc.oa.ar.dto.ArUploadSettleRequest;
import com.jc.oa.ar.entity.FinArDunningEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinArDunningMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.service.ProjectCrossWriteService;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import com.jc.oa.system.sysadmin.service.SysFieldCarrierWriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.ar.factory.ArFactory;
import com.jc.oa.ar.enums.ArLogAction;

/**
 * 应收状态机动作面 (契约 §2 /manual-entry /dunning /finish-entry /upload-settle)。
 * act 文案与契约逐字; 操作人 = 会话昵称 (A4); data = 重读后的该行聚合。
 * 确认收款动作 (/confirm-pay 与批量) 归 {@link ArReceiptWriteService}。
 * 状态闸: 手动录入建「已录入」、录入完成仅整理中 (AR-0003)。
 */
@Service
@RequiredArgsConstructor
public class ArFlowService {

    private final FinReceivableMapper receivableMapper;
    private final FinArDunningMapper dunningMapper;
    private final ArRefMapper refMapper;
    private final SysFieldCarrierWriteService carrierWrite;
    private final ArLogWriter logs;
    private final ArQueryService queryService;
    private final ArFactory factory;
    private final ArInvoiceTrailWriter trailWriter;
    private final ProjectCrossWriteService projectWindow;
    private final ArEntryValidator entryValidator;

    /** /manual-entry: 新应收 state=已录入、dunning=0; code=AR-yymm-NN 月内递增; log「AR 手动录入」 */
    @Transactional
    public ArReceivableView manualEntry(ArManualEntryRequest req) {
        recordManualFact(req == null ? null : req.proj());
        ArchiveTarget target = validateTarget(req.customer(), req.proj());
        BigDecimal amount = req.amount();
        if (amount == null || amount.signum() <= 0) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        FinReceivableEntity row = factory.receivableManual(target, amount,
                ArMapping.dateValue(req.due()), blankToNull(req.invoice()), blankToNull(req.remark()));
        receivableMapper.insert(row);
        logs.add(row.getId(), ArLogAction.CREATE);
        trailWriter.recordReceivableCreated(row, target.projectCode(), target.projectName(),
                row.getDueOn() == null ? OaTime.today() : row.getDueOn());
        return queryService.rowOf(row.getId());
    }

    /** /dunning: dunning+=1 (明细表计数); dunLogs.push; log「记录催收 · {way}」 */
    @Transactional
    public ArReceivableView dunning(ArDunningRequest req) {
        FinReceivableEntity current = queryService.requireRow(req.id());
        int method = ArMapping.methodValue(req.way());
        if (method == 0 || trim(req.note()).isEmpty()) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        FinArDunningEntity d = factory.dunning(current.getId(), method, trim(req.note()));
        dunningMapper.insert(d);
        logs.add(current.getId(), ArLogAction.DUNNING, trim(req.way()));
        return queryService.rowOf(current.getId());
    }

    /** /finish-entry: 仅整理中可执行 (否则 AR-0003); invoice/due 写入、state=已录入 */
    @Transactional
    public ArReceivableView finishEntry(ArFinishEntryRequest req) {
        FinReceivableEntity current = queryService.requireRow(req.id());
        if (!Integer.valueOf(ArConstants.REC_STATUS_ORGANIZING).equals(current.getStatus())) {
            throw ArErrorCode.NOT_IN_ENTRY.of();
        }
        if (trim(req.invoice()).isEmpty() || trim(req.due()).isEmpty()) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        LocalDate dueOn = ArMapping.dateValue(req.due());
        String invoiceNo = trim(req.invoice());
        List<TrailFieldChangeInput> changes = entryChanges(current, invoiceNo, dueOn);
        receivableMapper.update(null, new LambdaUpdateWrapper<FinReceivableEntity>()
                .eq(FinReceivableEntity::getId, current.getId())
                .set(FinReceivableEntity::getInvoiceNo, invoiceNo)
                .set(FinReceivableEntity::getDueOn, dueOn)
                .set(FinReceivableEntity::getStatus, ArConstants.REC_STATUS_ENTERED)
                .set(FinReceivableEntity::getUpdatedAt, OaTime.now()));
        logs.add(current.getId(), ArLogAction.ENTRY_DONE);
        recordEntryTrail(current, dueOn, changes);
        return queryService.rowOf(current.getId());
    }

    private static List<TrailFieldChangeInput> entryChanges(FinReceivableEntity current,
            String invoiceNo, LocalDate dueOn) {
        List<TrailFieldChangeInput> changes = new ArrayList<>();
        if (!Objects.equals(text(current.getInvoiceNo()), invoiceNo)) {
            changes.add(TrailFieldChangeInput.of("invoiceNo", "票号",
                    text(current.getInvoiceNo()), invoiceNo));
        }
        if (!Objects.equals(current.getDueOn(), dueOn)) {
            changes.add(TrailFieldChangeInput.of("dueOn", "约定回款日",
                    current.getDueOn() == null ? "" : current.getDueOn().toString(),
                    dueOn == null ? "" : dueOn.toString()));
        }
        return changes;
    }

    private void recordEntryTrail(FinReceivableEntity current, LocalDate dueOn,
            List<TrailFieldChangeInput> changes) {
        ArRefMapper.PrjRef project = current.getProjectId() == null ? null
                : refMapper.byId(current.getProjectId());
        String pcode = project == null ? "" : text(project.pcode());
        LocalDate occurredOn = dueOn == null ? OaTime.today() : dueOn;
        trailWriter.recordReceivableStatus(current, pcode, text(current.getProjectName()), occurredOn,
                "UPDATE", ArMapping.stateText(current.getStatus()),
                ArMapping.stateText(ArConstants.REC_STATUS_ENTERED), "");
        trailWriter.recordReceivableChanges(current, pcode, text(current.getProjectName()),
                occurredOn, "UPDATE", "", changes);
    }

    /** /upload-settle: settleFiles 追加 (sys_field_data upsert); log「上传客户结算单 N 个」 */
    @Transactional
    public ArReceivableView uploadSettle(ArUploadSettleRequest req) {
        FinReceivableEntity current = queryService.requireRow(req.id());
        List<ArSettleFileRequest> files = req.files() == null ? List.of() : req.files();
        if (files.isEmpty()) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        List<Object> existing = ArMapping.parseFiles(refMapper.dataOf(current.getId()));
        String at = ArMapping.dateTime(OaTime.now());
        for (ArSettleFileRequest f : files) {
            // id 生成照前端 mock: AF + 时间戳 + 追加序号
            existing.add(ArMapping.file(ArConstants.FILE_CODE_PREFIX + System.currentTimeMillis() + existing.size(),
                    f.name(), f.size(), at, f.path()));
        }
        String json = ArMapping.toJson(existing);
        // 载体写走 system 窄门面 (W5 契约段的 ar 行已随 ArFieldDataMapper 退役; 操作人/审计列由窗口自动填充)
        carrierWrite.upsert(ArConstants.SETTLE_FILE_OBJ, current.getId(), json);
        logs.add(current.getId(), ArLogAction.CUST_BILL, files.size());
        return queryService.rowOf(current.getId());
    }

    // ---------- 内部件 ----------

    /** 手动应收事实: 锁项目行并幂等记永久锁定 (校验前落事实, 同事务失败回滚) */
    private void recordManualFact(String projCode) {
        ArRefMapper.PrjRef project = trim(projCode).isEmpty() ? null : refMapper.byCode(trim(projCode));
        if (project != null && project.pid() != null) {
            projectWindow.recordFinanceFact(project.pid(),
                    ProjectCustomerLockTypeEnum.RECEIVABLE, "ar_manual_entry");
        }
    }

    /** 客户+项目反查校验 (缺/不存在 → AR-0005), 落库带名快照 */
    private ArchiveTarget validateTarget(String customer, String proj) {
        Long custId = ArMapping.custIdValue(customer);
        ArRefMapper.CustRef cust = custId == null ? null : refMapper.customerById(custId);
        if (cust == null || cust.cid() == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        ArRefMapper.PrjRef project = trim(proj).isEmpty() ? null : refMapper.byCode(trim(proj));
        if (project == null || project.pid() == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        entryValidator.requireCustomerProjectMatch(cust.cid(), project.customerId());
        return new ArchiveTarget(cust.cid(), text(cust.cname()),
                project.pid(), text(project.pname()), text(project.pcode()));
    }



    /** 落库目标 (客户/项目 id+名+编号快照); 包级: ArFactory 造行同读 */
    public record ArchiveTarget(Long customerId, String customerName,
            Long projectId, String projectName, String projectCode) {
    }
}
