package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.RuleSnapshot;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.SnapshotData;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyExportView;
import com.jc.oa.hros.payroll.entity.BasePayrollPerfSnapshotEntity;
import com.jc.oa.hros.payroll.entity.BasePerfRuleEntity;
import com.jc.oa.hros.payroll.mapper.BasePayrollPerfSnapshotMapper;
import com.jc.oa.hros.payroll.mapper.BasePerfRuleMapper;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.ActiveSettleRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.OperatingPerfTaskRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.PricingDetailRow;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfExportSupport;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfFactsSupport;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfSnapshotSupport;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地项目绩效事实装载、依据变更比对与只读对账导出服务 (V465 ticket 08).
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BasePayrollPerfSnapshotQueryService {

    public static final String STATUS_NONE = "NONE";
    public static final String STATUS_CALCULATED = "CALCULATED";
    public static final String STATUS_SEALED = "SEALED";
    private static final String TEXT_NONE = "未算薪";
    private static final String TEXT_CALCULATED = "已算薪（未封账）";
    private static final String TEXT_SEALED = "已封账冻结";

    private final BasePerfRuleMapper ruleMapper;
    private final BasePayrollPerfSnapshotMapper snapshotMapper;
    private final PayrollBasePerfRefMapper perfRefMapper;
    private final BasePerfRuleValidator ruleValidator;

    /** 按当前区按需装载基地项目绩效计算事实 (非基地薪酬区直接返回 null) */
    public BasePayrollPerfFactsSupport loadFactsForCurrentZone(int year, int month) {
        return PayrollZoneHolder.isBase() ? loadFacts(PayrollZoneHolder.requireBaseId(), year, month) : null;
    }

    /** 装载当月基地项目绩效计算与依据比对事实 */
    public BasePayrollPerfFactsSupport loadFacts(long baseId, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        String ymStr = ym.toString();
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();

        List<BasePerfRuleEntity> ruleEntities = ruleMapper.selectList(Wrappers.<BasePerfRuleEntity>lambdaQuery()
                .eq(BasePerfRuleEntity::getBaseId, baseId)
                .orderByAsc(BasePerfRuleEntity::getPricingDetailId));
        Map<Long, RuleSnapshot> ruleByDetail = new LinkedHashMap<>();
        for (BasePerfRuleEntity r : ruleEntities) {
            ruleByDetail.put(r.getPricingDetailId(), BasePayrollPerfSnapshotSupport.toRuleSnapshot(r));
        }

        List<OperatingPerfTaskRow> tasks = perfRefMapper.operatingPerfTasks(baseId);
        Map<Long, OperatingPerfTaskRow> taskById = tasks.stream()
                .collect(Collectors.toMap(OperatingPerfTaskRow::id, t -> t, (a, b) -> a, LinkedHashMap::new));
        Map<Long, ActiveSettleRow> activeSettleByTask = perfRefMapper.activeTaskSettles(baseId, ymStr).stream()
                .collect(Collectors.toMap(ActiveSettleRow::taskId, s -> s, (a, b) -> a, LinkedHashMap::new));

        Set<Long> detailIds = new LinkedHashSet<>(ruleByDetail.keySet());
        tasks.stream().map(OperatingPerfTaskRow::pricingDetailId).filter(Objects::nonNull).forEach(detailIds::add);
        Map<Long, PricingDetailRow> detailMap = detailIds.isEmpty() ? Map.of()
                : perfRefMapper.pricingDetailsByIds(detailIds).stream()
                        .collect(Collectors.toMap(PricingDetailRow::pricingDetailId, d -> d, (a, b) -> a));

        return new BasePayrollPerfFactsSupport(ruleByDetail, detailMap, tasks, taskById, activeSettleByTask,
                perfRefMapper.activeTaskSettleDailies(baseId, ymStr),
                perfRefMapper.taskDailiesForBaseMonth(baseId, monthStart, monthEnd));
    }

    /** 查询绩效算薪依据/封账快照与依据变更状态 */
    public BasePayrollPerfSnapshotView getSnapshotView(long baseId, Long groupId, Integer year, Integer month) {
        if (groupId == null || year == null || month == null) {
            return emptySnapshot();
        }
        BasePayrollPerfSnapshotEntity entity = findSnapshot(baseId, groupId, year, month);
        if (entity == null) {
            return emptySnapshot();
        }
        SnapshotData data = OaJsonb.read(entity.getSnapshotJson(), SnapshotData.class);
        boolean sealed = STATUS_SEALED.equals(entity.getStatus());
        List<String> changeReasons = sealed ? List.of()
                : BasePayrollPerfSnapshotSupport.computeStaleReasons(data, loadFacts(baseId, year, month));
        return new BasePayrollPerfSnapshotView(
                true, entity.getStatus(), statusText(entity.getStatus()), entity.getSealVersion(),
                BasePayrollPerfSnapshotSupport.formatDt(entity.getCalculatedAt()),
                BasePayrollPerfSnapshotSupport.formatDt(entity.getSealedAt()),
                OaTexts.text(entity.getSealedByName()), !changeReasons.isEmpty(), changeReasons,
                data.tasks(), data.rules(), data.employees());
    }

    /** 导出绩效核对表 (严格读取已存快照, 绝不重读实时规则或量结) */
    public PayrollMonthlyExportView exportReconcile(long baseId, Long groupId, Integer year, Integer month) {
        BasePayrollPerfSnapshotEntity raw = (groupId == null || year == null || month == null)
                ? null : findSnapshot(baseId, groupId, year, month);
        BasePayrollPerfSnapshotEntity entity = ruleValidator.requireSnapshot(raw, groupId, year, month);
        SnapshotData data = OaJsonb.read(entity.getSnapshotJson(), SnapshotData.class);
        byte[] bytes = BasePayrollPerfExportSupport.buildReconcileXlsx(
                data, statusText(entity.getStatus()),
                entity.getSealVersion() == null ? 0 : entity.getSealVersion());
        return new PayrollMonthlyExportView(Base64.getEncoder().encodeToString(bytes), data.employees().size());
    }

    private BasePayrollPerfSnapshotEntity findSnapshot(long baseId, long groupId, int year, int month) {
        return snapshotMapper.selectOne(Wrappers.<BasePayrollPerfSnapshotEntity>lambdaQuery()
                .eq(BasePayrollPerfSnapshotEntity::getBaseId, baseId)
                .eq(BasePayrollPerfSnapshotEntity::getGroupId, groupId)
                .eq(BasePayrollPerfSnapshotEntity::getStatYear, year)
                .eq(BasePayrollPerfSnapshotEntity::getStatMonth, month)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    private static BasePayrollPerfSnapshotView emptySnapshot() {
        return new BasePayrollPerfSnapshotView(false, STATUS_NONE, TEXT_NONE, 0,
                OaConstants.EMPTY, OaConstants.EMPTY, OaConstants.EMPTY,
                false, List.of(), List.of(), List.of(), List.of());
    }

    private static String statusText(String status) {
        if (STATUS_SEALED.equals(status)) {
            return TEXT_SEALED;
        }
        if (STATUS_CALCULATED.equals(status)) {
            return TEXT_CALCULATED;
        }
        return TEXT_NONE;
    }
}
