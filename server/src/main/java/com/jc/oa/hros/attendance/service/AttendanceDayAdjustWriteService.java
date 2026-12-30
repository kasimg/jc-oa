package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceAdjustConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleSetRequest;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyAdjustMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日级调整统一 Facade (刀 E, 设计定案 21⑥/22; 写侧命名门禁 *WriteService)。
 * 两方法并接口不并表: 状态层 {@link #adjustDay} (新表 hros_att_daily_adjust, append-only
 * 最新一条生效) + 排班层 {@link #setDayShift} (既有 hros_att_schedule 幂等 upsert 包装,
 * manual 通道走 setSchedule 自带组闸, approval 通道走调换班回写口 exchangeShift source=3)。
 * 矩阵微调 UI 与审批回写 handler 共用同一套闸 ({@link AttendanceDayAdjustValidator} 四闸)
 * 与重算触发 (该人该日重算 → 未封账月聚合刷新)。
 *
 * <p><b>审批钩子分流表</b> (对接契约, 移交审批录入线; 定案 22⑤): 考勤类回写按语义落四点 ——
 * ① 状态类审批 (出差/公出/免计等未来新增单) → 本 Facade {@code adjustDay(..., source=ADJUST_SOURCE_APPROVAL)};
 * ② 排班类 (调换班等新单型) → 本 Facade {@code setDayShift(..., source=SOURCE_APPROVAL)};
 * ③ 打卡事实 (补卡) → 既有 {@code AttendancePatchCardHandler} 改打卡记录, 不经 Facade;
 * ④ 余额类 (请假/销假) → 既有 {@code AttendanceLeaveHandler}/{@code AttendanceCancelLeaveHandler}
 * 落终态 + 扣余额, <b>永不进 adjust</b> (红线)。未来新增单型落 handler 照既有形状:
 * {@code implements ApprovalWritebackHandler} → {@code supports()=新 formType} →
 * {@code onApproved} 内调本 Facade (照 AttendanceShiftExchangeHandler), 注册表由
 * ApprovalWritebackNotifier 构造期自动收集, ApprovalWritebackRegistryGuardTest 钉全码位。</p>
 *
 * <p>现状审批域无状态类新单型: 出差 (formType=11)/公出 (10) = NO_WRITEBACK_TYPES, 公差分钟
 * 由日结重算从已批单只读派生 (V222), 不落 adjust 贴片 —— 撤销单后 append-only 贴片无法回收,
 * 只读派生天然无此漏洞; 本类不造假单型 handler, 首期消费方 = 矩阵 UI (source=manual)。</p>
 */
@Service
@RequiredArgsConstructor
public class AttendanceDayAdjustWriteService {

    private final AttendanceDayAdjustValidator validator;
    private final AttendanceDailyAdjustMapper adjustMapper;
    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceDailyWriteService dailyWriteService;
    private final AttendanceMonthlyWriteService monthlyWriteService;
    private final AttendanceScheduleWriteService scheduleWriteService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceFactory factory;

    /**
     * 状态层: 掰正某员工某日判罚 (四闸 → append-only 落行含原派生值快照 → 该人该日重算
     * → 未封账月聚合刷新)。请假类不进值域 (枚举白名单天然拒, ATT-1096); 整天请假冲抵日
     * 闸后照落留痕但重算不覆盖 (假账不动, 引擎接点判)。封账/已确认月拒 ATT-1082。
     */
    @Transactional
    public void adjustDay(Long employeeId, LocalDate date, AttendanceAdjustValueEnum value,
            String reason, int source) {
        validator.requireReason(reason);
        validator.requireAdjustable(employeeId, date);
        AttendanceDailyEntity current = dailyMapper.selectOne(
                Wrappers.<AttendanceDailyEntity>lambdaQuery()
                        .eq(AttendanceDailyEntity::getEmployeeId, employeeId)
                        .eq(AttendanceDailyEntity::getWorkDate, date)
                        .last(OaConstants.SQL_LIMIT_ONE));
        adjustMapper.insert(factory.dailyAdjust(employeeId, date, value,
                current == null ? null : current.getStatus(), reason, source));
        // 触发链: 该人该日重算 (幂等, adjust 恒最高输入) → 月报聚合刷新 (未封账月; 已锁月留痕跳过)
        dailyWriteService.recalcForWriteBack(employeeId, date, date);
        monthlyWriteService.recalcForWriteBack(employeeId, date, date);
    }

    /**
     * 排班层: 设班/清班某员工某日 (shiftId 空 = 清班; 同闸同重算触发, 排班矩阵行幂等 upsert)。
     * source 折排班行来源: manual → setSchedule 单日 (source=1); approval → exchangeShift
     * (source=3 调换班通道, DB CHECK 限 1/2/3)。排班层无独立理由列 (存储各自归位既有表,
     * 定案 21⑥), 留痕 = 排班行 source 快照。
     */
    @Transactional
    public void setDayShift(Long employeeId, LocalDate date, Long shiftId, String source) {
        validator.requireAdjustable(employeeId, date);
        if (AttendanceAdjustConstants.SOURCE_APPROVAL.equals(OaTexts.trim(source))) {
            // approval 通道 (exchangeShift 不带班次校验) 先过班次存在闸; manual 通道由
            // setSchedule 自带同闸与排班制组闸, 不重复判
            if (shiftId != null) {
                AttendanceErrorCode.SHIFT_NOT_FOUND.require(calendarService.shiftById(shiftId));
            }
            scheduleWriteService.exchangeShift(employeeId, date, shiftId,
                    validator.requireScheduledGroup(employeeId));
        } else {
            scheduleWriteService.setSchedule(new AttendanceScheduleSetRequest(
                    String.valueOf(employeeId), date.toString(), null,
                    shiftId == null ? null : String.valueOf(shiftId)));
        }
        // 触发链: 调班/清班后立即重算该人该日（清班即删除旧旷工等日结行）→ 刷新未封账月报聚合
        dailyWriteService.recalcForWriteBack(employeeId, date, date);
        monthlyWriteService.recalcForWriteBack(employeeId, date, date);
    }
}
