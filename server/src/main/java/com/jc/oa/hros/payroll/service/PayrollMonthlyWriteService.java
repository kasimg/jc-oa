package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyBatchView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyCancelRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodRequest;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupMonthEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMonthMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import com.jc.oa.hros.payroll.notify.PayrollNotifyTemplateSource;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.social.service.SocialWriteService;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度计薪单状态机写服务 (V292 整组封账刀; 决策基线1/2 + D19/D20/D21):
 * backfill  按考勤组封账名单快照补建本组当月缺单 (已有当月单者跳过, 换组人留原出单组);
 *           REQUIRES_NEW: 后续批态/事实闸失败时补建单据保留「待计算」已落台账, 外层重算回滚不带走。
 * confirm   1/2 混批拒 SAL-1042 (须先算齐), 已含锁定批拒 SAL-1043; 全「已计算」且考勤组当月仍封账、
 *           最近整批计算不早于考勤封账 (D20 批记录) → 3 锁定; 锁月后任何改值/重算拒 SAL-1043。
 * cancel    仅管理端点 payroll.monthly.edit; 要求整批全锁定否则 SAL-1051, 回 1 待计算
 *           —— 〔自研定案〕取消确认强制重算再确认, 不保留旧结果直确 (防「解锁即旧值」翻案漏洞);
 *           D21: 当月工资条已发送给本组员工时须理由 + 勾选已通知, 通过后给相关员工发站内信。
 * 「生成」端点随 V292 下线 (D19), 计算路径自带快照补建; 计算本体在
 * {@link PayrollMonthlyCalculateWriteService} (红线 16b 分治)。
 * confirm/cancel 是整组整月操作, 作用员工须全在操作人数据范围内
 * ({@link PayrollBatchScopeValidator}, SAL-1097)。
 */
@Service
@RequiredArgsConstructor
public class PayrollMonthlyWriteService {

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyQueryService monthlyQueryService;
    private final SocialWriteService socialWriteService;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollGenerateSeedService generateSeedService;
    private final PayrollPrjFixedSeedService prjFixedSeed;
    private final PayrollMonthlyValidator monthlyValidator;
    private final PayrollGroupMonthGateValidator groupMonthGate;
    private final PayrollBatchScopeValidator batchScope;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollGroupMonthMapper groupMonthMapper;
    private final PayrollSlipRowMapper slipRowMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final NotifyWriteService notifyWriteService;
    private final PayrollZoneValidator zoneValidator;
    private final BasePayrollPerfSnapshotWriteService basePerfSnapshotService;
    private final PayrollBaseBatchValidator baseBatchValidator;

    /**
     * 重算补建 (D19/D29): 封账名单快照内、本组当月无单、任一组当月无单的组员,
     * 按当前模板建单 + 社保台账落账; 返回补建人数 (空集 0)。
     * REQUIRES_NEW: 后续事实闸失败时补建单据保留「待计算」已落台账, 外层重算回滚不带走;
     * 数据范围闸照整批覆盖 (SAL-1097)。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int backfill(PayrollGroupEntity group, int year, int month) {
        List<Long> snapshot = attendanceRefMapper.snapshotEmployees(group.getAttGroupId(), year, month);
        List<Long> missing = missingMemberIds(snapshot, year, month);
        if (missing.isEmpty()) {
            return 0;
        }
        batchScope.checkCoversAll(missing, Function.identity());
        // 宽松模板展开 (不套生成侧空列/重复类型/统计源闸): 重算按现行模板重建列, 旧模板不阻整批
        List<PayrollItemEntity> items = queryService.templateEnabledItems(group);
        Map<Long, PayrollEmployeeRefMapper.EmployeeRow> employeeRows = employeeRowsById();
        PayrollPrjFixedSeedService.PrjFixedFacts prjFixedFacts = prjFixedSeed.loadFactsFor(items, year, month);
        for (Long employeeId : missing) {
            insertMonthly(employeeId, employeeRows.get(employeeId), group, items, year, month, prjFixedFacts);
        }
        return missing.size();
    }

    /** 单人建单 + 社保台账落账 (补建路径; 员工行缺失折初始列, 不落台账) */
    private void insertMonthly(long employeeId, PayrollEmployeeRefMapper.EmployeeRow employee,
            PayrollGroupEntity group, List<PayrollItemEntity> items, int year, int month,
            PayrollPrjFixedSeedService.PrjFixedFacts prjFixedFacts) {
        if (employee == null) {
            List<PayrollCalcSupport.Column> initial = PayrollCalcSupport.initialColumns(items);
            monthlyMapper.insert(factory.monthly(employeeId, year, month,
                    group.getId(), group.getTemplateId(), PayrollCalcSupport.writeColumns(initial)));
            return;
        }
        PayrollGenerateSeedService.EmployeeSeed seed = generateSeedService.seedFor(
                employee, group, items, year, month, prjFixedFacts);
        monthlyMapper.insert(factory.monthly(employeeId, year, month,
                group.getId(), group.getTemplateId(), PayrollCalcSupport.writeColumns(seed.columns())));
        // 社保台账落账 (1a 刀 V248 起按比例×基数项目聚合): 基地薪酬 (zone=2) 彻底旁路 hros_soc_record
        if (!PayrollZoneHolder.isBase()) {
            for (PayrollSocialRecordContributor.Contribution c : seed.siContributions()) {
                socialWriteService.upsertContribution(employeeId, year, month,
                        c.fundKind(), c.baseAmount(), c.companyAmount(), c.personalAmount());
            }
        }
    }

    /** 补建候选: 快照成员去掉当月经期已有单的人 (按月+员工跨组查, 一人一月一单 — 换组人跳过不报错) */
    private List<Long> missingMemberIds(List<Long> members, int year, int month) {
        if (members.isEmpty()) {
            return List.of();
        }
        Set<Long> existing = new HashSet<>(monthlyMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                                .eq(PayrollMonthlyEntity::getStatYear, year)
                                .eq(PayrollMonthlyEntity::getStatMonth, month)
                                .in(PayrollMonthlyEntity::getEmployeeId, members), PayrollMonthlyEntity::getZone))
                .stream().map(PayrollMonthlyEntity::getEmployeeId).toList());
        return members.stream().filter(id -> !existing.contains(id)).toList();
    }

    /** 确认锁月 (整批「已计算」→「已确认锁定」; 混态整批拒, 不半锁; D20 封账复核后置) */
    @Transactional
    public PayrollMonthlyBatchView confirm(PayrollMonthlyPeriodRequest req) {
        PayrollGroupEntity group = requireGroup(req.groupId());
        String groupName = groupNameOf(group);
        List<PayrollMonthlyEntity> rows = monthlyValidator.requireBatch(group,
                req.year(), req.month());
        batchScope.checkCoversAll(rows, PayrollMonthlyEntity::getEmployeeId);
        monthlyValidator.checkConfirmBatch(rows);
        monthlyValidator.checkDailyReportSettled(group.getAttGroupId(), rows);
        groupMonthGate.checkConfirmSealFresh(group, req.year(), req.month());
        transit(rows, PayrollMonthlyStatusEnum.LOCKED);
        if (PayrollZoneHolder.isBase()) {
            int sealVersion = bumpSealVersion(group.getId(), req.year(), req.month());
            basePerfSnapshotService.sealSnapshot(PayrollZoneHolder.requireBaseId(),
                    group.getId(), req.year(), req.month(), sealVersion, rows);
        }
        opLog.record(PayrollOpModuleEnum.MONTHLY, PayrollOpActionEnum.CONFIRM, groupName,
                String.format(PayrollConstants.OP_DETAIL_PERIOD, req.year(), req.month()));
        return batchView(group, groupName, req.year(), req.month(), rows.size(), PayrollMonthlyStatusEnum.LOCKED);
    }

    /** 取消确认 (仅管理端; 整批全锁定 → 回「待计算」强制重算; D21 工资条已发送须理由+勾选并通知) */
    @Transactional
    public PayrollMonthlyBatchView cancelConfirm(PayrollMonthlyCancelRequest req) {
        PayrollGroupEntity group = requireGroup(req.groupId());
        String groupName = groupNameOf(group);
        List<PayrollMonthlyEntity> rows = monthlyValidator.requireBatch(group,
                req.year(), req.month());
        batchScope.checkCoversAll(rows, PayrollMonthlyEntity::getEmployeeId);
        monthlyValidator.checkAllLocked(rows);
        if (PayrollZoneHolder.isBase()) {
            baseBatchValidator.checkUnsealAllowed(rows, req.year(), req.month());
        }
        List<Long> sentEmployees = slipRowMapper.sentEmployeeIds(group.getId(), req.year(), req.month(),
                PayrollSlipBatchStatusEnum.SENT.code(),
                PayrollZoneSqlSupport.filterZone(), PayrollZoneSqlSupport.filterBaseId());
        groupMonthGate.checkUnsealNotice(sentEmployees, req, groupName);
        transit(rows, PayrollMonthlyStatusEnum.PENDING);
        if (PayrollZoneHolder.isBase()) {
            basePerfSnapshotService.unsealSnapshot(PayrollZoneHolder.requireBaseId(),
                    group.getId(), req.year(), req.month());
        }
        if (!sentEmployees.isEmpty()) {
            notifyUnseal(sentEmployees, req.year(), req.month());
        }
        opLog.record(PayrollOpModuleEnum.MONTHLY, PayrollOpActionEnum.CANCEL_CONFIRM, groupName,
                String.format(PayrollConstants.OP_DETAIL_PERIOD, req.year(), req.month()));
        return batchView(group, groupName, req.year(), req.month(), rows.size(), PayrollMonthlyStatusEnum.PENDING);
    }

    /**
     * 计薪批记录刷新 (D20): 只在整批计算成功落库且批非空时调 (补建/手填不刷新);
     * 无记录建行, 有记录覆盖 last_calc_at = 当前时刻 (须在计算事务内, 与重做同提交边界)。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refreshGroupMonth(Long groupId, int year, int month, int affected) {
        if (affected <= 0) {
            return;
        }
        PayrollGroupMonthEntity row = groupMonthMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollGroupMonthEntity>lambdaQuery()
                .eq(PayrollGroupMonthEntity::getGroupId, groupId)
                .eq(PayrollGroupMonthEntity::getStatYear, year)
                .eq(PayrollGroupMonthEntity::getStatMonth, month)
                .last(OaConstants.SQL_LIMIT_ONE), PayrollGroupMonthEntity::getZone));
        if (row == null) {
            groupMonthMapper.insert(factory.groupMonth(groupId, year, month, OaTime.now()));
            return;
        }
        row.setLastCalcAt(OaTime.now());
        PayrollZoneSqlSupport.updateById(groupMonthMapper, row, PayrollGroupMonthEntity::getId, PayrollGroupMonthEntity::getZone);
    }

    private int bumpSealVersion(Long groupId, int year, int month) {
        PayrollGroupMonthEntity row = groupMonthMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollGroupMonthEntity>lambdaQuery()
                        .eq(PayrollGroupMonthEntity::getGroupId, groupId)
                        .eq(PayrollGroupMonthEntity::getStatYear, year)
                        .eq(PayrollGroupMonthEntity::getStatMonth, month)
                        .last(OaConstants.SQL_LIMIT_ONE), PayrollGroupMonthEntity::getZone));
        if (row == null) {
            row = factory.groupMonth(groupId, year, month, OaTime.now());
            row.setSealVersion(1);
            row.setSealedAt(OaTime.now());
            row.setSealedBy(ActorUtils.idOrNull());
            row.setSealedByName(ActorUtils.nicknameOrSystem());
            groupMonthMapper.insert(row);
            return 1;
        }
        int nextVer = (row.getSealVersion() == null ? 0 : row.getSealVersion()) + 1;
        row.setSealVersion(nextVer);
        row.setSealedAt(OaTime.now());
        row.setSealedBy(ActorUtils.idOrNull());
        row.setSealedByName(ActorUtils.nicknameOrSystem());
        PayrollZoneSqlSupport.updateById(groupMonthMapper, row,
                PayrollGroupMonthEntity::getId, PayrollGroupMonthEntity::getZone);
        return nextVer;
    }

    // ==== 闸链私有件 ====

    /** D21: 解封站内信 (App 推送由 MsgRealtimeSource 扫已提交 sys_message 异步触发) */
    private void notifyUnseal(List<Long> employeeIds, int year, int month) {
        Set<Long> target = new HashSet<>(employeeIds);
        List<Long> receivers = employeeRefMapper.employeeUserRows().stream()
                .filter(r -> target.contains(r.employeeId()))
                .map(PayrollEmployeeRefMapper.EmployeeUserRow::sysUserId)
                .toList();
        notifyWriteService.send(PayrollNotifyTemplateSource.UNSEAL,
                new PayrollNotifyTemplateSource.SlipVars(String.valueOf(year), String.valueOf(month)),
                Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, receivers));
    }

    private PayrollGroupEntity requireGroup(String rawGroupId) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(factory.requireId(rawGroupId)));
        zoneValidator.assertAttendanceGroupInCurrentZone(group.getAttGroupId());
        return group;
    }

    /** 操作记录/回显组名 = 绑定考勤组名 (配置未绑/考勤组已删折空串) */
    private String groupNameOf(PayrollGroupEntity group) {
        return OaTexts.text(queryService.attGroupNameOf(group.getId()));
    }

    /** 未删员工投影行 (员工 id → 行; 补建逐人取档案用) */
    private Map<Long, PayrollEmployeeRefMapper.EmployeeRow> employeeRowsById() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                PayrollEmployeeRefMapper.EmployeeRow::employeeId, e -> e, (a, b) -> a));
    }

    /** 整批置态 (updateById 逐行, 审计列 MetaObjectHandler 自动带操作人) */
    private void transit(List<PayrollMonthlyEntity> rows, PayrollMonthlyStatusEnum target) {
        for (PayrollMonthlyEntity row : rows) {
            row.setStatus(target.code());
            PayrollZoneSqlSupport.updateById(monthlyMapper, row, PayrollMonthlyEntity::getId, PayrollMonthlyEntity::getZone);
        }
    }

    private static PayrollMonthlyBatchView batchView(PayrollGroupEntity group, String groupName,
            int year, int month, int affected, PayrollMonthlyStatusEnum status) {
        return new PayrollMonthlyBatchView(group.getId(), groupName, year, month,
                affected, status.code(), status.text(), List.of());
    }
}