package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.dto.AttendanceBalanceAdjustRequest;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceMapper;
import com.jc.oa.hros.attendance.util.AttendanceShiftMinutesUtils;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.util.CollectionUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 假期余额台账支撑 (配给刀② 自 AdjustWriteService 拆行): append-only 流水落账 / 授予行惰性建档 /
 * 流水派生余额 / 调休按天折分钟 —— 手动调整与审批回写两条链共用的低层件 (无动作语义, 闸在调用方)。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class AttendanceBalanceLedgerSupport {

    private final AttendanceLeaveBalanceLogMapper logMapper;
    private final AttendanceLeaveBalanceMapper balanceMapper;
    private final AttendanceLeaveBalanceQueryService balanceQueryService;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceProps props;

    /** append-only 流水落账 (人话备注为空折 null; attachments 手动调整佐证, 回写/配给恒空) */
    public void appendLog(Long employeeId, Integer leaveType, Integer statYear, int changeType,
            BigDecimal days, BigDecimal balanceAfter, Long sourceFormId, String remark, int minutes,
            List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachments) {
        AttendanceLeaveBalanceLogEntity log = new AttendanceLeaveBalanceLogEntity();
        log.setEmployeeId(employeeId);
        log.setLeaveType(leaveType);
        log.setStatYear(statYear);
        log.setChangeType(changeType);
        log.setDays(days);
        log.setBalanceAfter(balanceAfter);
        log.setSourceFormId(sourceFormId);
        log.setRemark(OaTexts.blankToNull(OaTexts.trim(OaTexts.text(remark))));
        log.setMinutes(minutes);
        log.setAttachments(attachmentsJson(attachments));
        logMapper.insert(log);
    }

    /** 额度行惰性建档 (员工×假种×年度唯一, ATT-1042 partial unique 兜底; 旧种子行 new 列首触承接) */
    public AttendanceLeaveBalanceEntity ensureBalanceRow(Long employeeId, Integer leaveType,
            Integer statYear) {
        AttendanceLeaveBalanceEntity balance = balanceMapper.selectOne(
                Wrappers.<AttendanceLeaveBalanceEntity>lambdaQuery()
                        .eq(AttendanceLeaveBalanceEntity::getEmployeeId, employeeId)
                        .eq(AttendanceLeaveBalanceEntity::getLeaveType, leaveType)
                        .eq(AttendanceLeaveBalanceEntity::getStatYear, statYear)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (balance == null) {
            balance = new AttendanceLeaveBalanceEntity();
            balance.setEmployeeId(employeeId);
            balance.setLeaveType(leaveType);
            balance.setStatYear(statYear);
            balance.setGrantedDays(0);
            balance.setGrantedDaysNew(BigDecimal.ZERO);
            balanceMapper.insert(balance);
            return balance;
        }
        if (balance.getGrantedDaysNew() == null) {
            balance.setGrantedDaysNew(BigDecimal.valueOf(balance.getGrantedDays() == null ? 0 : balance.getGrantedDays()));
            balanceMapper.updateById(balance);
        }
        return balance;
    }

    /**
     * 流水派生余额 (天): 授予 (granted_days_new 优先兜 granted_days) + 最近清零后 Σdays (V146 单源)
     * —— 额度天账读面单源: LedgerSupport 自身与审批端口窗口 (AttendanceApprovalBalanceQuery)
     * 同此真身 (2026-11-08 额度镜像退役刀: 原 mapper SQL 聚合镜像删除, 双实现折一)。
     */
    public BigDecimal balanceAfter(Long employeeId, Integer leaveType, Integer statYear) {
        BigDecimal granted = balanceQueryService.grantedDaysOf(employeeId, leaveType, statYear);
        BigDecimal changed = balanceQueryService.logsAfterClear(employeeId, leaveType, statYear)
                .stream().map(l -> l.getDays() == null ? BigDecimal.ZERO : l.getDays())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return granted.add(changed);
    }

    /**
     * 调休余额分钟 (V201 分钟账: 最近一笔清零 (4/7) 之后的流水 Σminutes) —— 额度读面单源:
     * AdjustWriteService.remainingMinutes 与审批端口窗口 (AttendanceApprovalBalanceQuery)
     * 均委托此处 (2026-11-08 额度镜像退役刀: 原 mapper SQL 聚合镜像删除, 双实现折一)。
     */
    public int compensatoryMinutesOf(Long employeeId, Integer statYear) {
        return AttendanceLeaveBalanceQueryService.sumMinutes(balanceQueryService.logsAfterClear(
                employeeId, AttendanceLeaveTypeEnum.COMPENSATORY.code(), statYear));
    }

    /** 额度行更新 (清零归零等; 调用方已持行) */
    public void updateBalanceRow(AttendanceLeaveBalanceEntity balance) {
        balanceMapper.updateById(balance);
    }

    /** 调休假按天折分钟 (天 × 现组班次全天 min, 无组/无班次兜 480) */
    public int minutesOfDays(Long employeeId, BigDecimal days) {
        var member = queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = member == null ? null : queryService.findGroupOrNull(member.getGroupId());
        AttendanceShiftEntity shift = calendarService.shiftOf(group);
        int dayMinutes = AttendanceShiftMinutesUtils.fullDayMinutes(shift);
        int base = dayMinutes > 0 ? dayMinutes : props.fallbackDayMinutes();
        return days.multiply(BigDecimal.valueOf(base)).intValue();
    }

    /** 附件引用序列化 (空表折 null; OaJsonb 单源) */
    private static String attachmentsJson(List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachments) {
        return CollectionUtils.isEmpty(attachments) ? null : OaJsonb.write(attachments);
    }
}
