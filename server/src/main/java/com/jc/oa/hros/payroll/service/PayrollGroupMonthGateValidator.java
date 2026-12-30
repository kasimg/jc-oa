package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyCancelRequest;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupMonthEntity;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttGroupSealRow;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMonthMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 「考勤组×月」计薪联动闸 (V292 整组封账刀 D18/D20/D21; 红线 I-24 多行规则外置):
 * 计算前置考勤已封账 (批级无条件, 补建之前) / 封账复核 (考勤仍封账 + 整批计算不早于封账) /
 * 解封工资条已发送时的理由与已通知勾选。
 */
@Component
@RequiredArgsConstructor
public class PayrollGroupMonthGateValidator {

    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollGroupMonthMapper groupMonthMapper;
    private final PayrollQueryService queryService;

    /** 计算前置 (D18): 对应考勤组当月已封账; 未封账整批拒 SAL-1133 且不产生任何计薪单 (补建之前) */
    public void checkAttGroupSealed(PayrollGroupEntity group, int year, int month) {
        AttGroupSealRow seal = attendanceRefMapper.attGroupSealOf(group.getAttGroupId(), year, month);
        verifySealAndZone(seal, groupNameOf(group), PayrollErrorCode.MONTHLY_ATT_GROUP_UNSEALED, year, month);
    }

    /** 计薪封账复核 (D20): 考勤组当月仍封账 + 批记录存在且最近整批计算不早于该次封账时间 */
    public void checkConfirmSealFresh(PayrollGroupEntity group, int year, int month) {
        String groupName = groupNameOf(group);
        AttGroupSealRow seal = attendanceRefMapper.attGroupSealOf(group.getAttGroupId(), year, month);
        verifySealAndZone(seal, groupName, PayrollErrorCode.MONTHLY_ATT_GROUP_UNSEALED_AFTER_LOCK, year, month);
        PayrollGroupMonthEntity record = groupMonthMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollGroupMonthEntity>lambdaQuery()
                        .eq(PayrollGroupMonthEntity::getGroupId, group.getId())
                        .eq(PayrollGroupMonthEntity::getStatYear, year)
                        .eq(PayrollGroupMonthEntity::getStatMonth, month)
                        .last(OaConstants.SQL_LIMIT_ONE), PayrollGroupMonthEntity::getZone));
        if (isCalcStale(record, seal.sealedAt())) {
            throw PayrollErrorCode.MONTHLY_CALC_BEFORE_SEAL.of(groupName, year, month);
        }
    }

    private static void verifySealAndZone(AttGroupSealRow seal, String groupName,
            PayrollErrorCode unsealedError, int year, int month) {
        if (seal == null || !seal.sealed()) {
            throw unsealedError.of(groupName, year, month);
        }
        if (PayrollZoneHolder.isBase() && !Long.valueOf(PayrollZoneHolder.requireBaseId()).equals(seal.baseId())) {
            throw PayrollErrorCode.GROUP_ZONE_MISMATCH.of(groupName);
        }
    }

    private static boolean isCalcStale(PayrollGroupMonthEntity record, java.time.LocalDateTime sealedAt) {
        return record == null || record.getLastCalcAt() == null || sealedAt == null
                || record.getLastCalcAt().isBefore(sealedAt);
    }

    /** D21 解封通知闸: 当月工资条已发送给本组员工 → 理由非空 + 勾选已通知, 否则拒 SAL-1136 */
    public void checkUnsealNotice(List<Long> sentEmployees, PayrollMonthlyCancelRequest req,
            String groupName) {
        boolean noticeReady = OaTexts.hasText(OaTexts.trim(req.reason()))
                && Boolean.TRUE.equals(req.notifyAck());
        if (!sentEmployees.isEmpty() && !noticeReady) {
            throw PayrollErrorCode.MONTHLY_UNSEAL_NOTICE_REQUIRED.of(groupName, req.year(), req.month());
        }
    }

    /** 回显/文案组名 = 绑定考勤组名 (配置未绑/考勤组已删折空串) */
    public String groupNameOf(PayrollGroupEntity group) {
        return OaTexts.text(queryService.attGroupNameOf(group.getId()));
    }
}