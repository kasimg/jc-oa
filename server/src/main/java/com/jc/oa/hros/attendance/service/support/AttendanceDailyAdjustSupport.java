package com.jc.oa.hros.attendance.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.entity.AttendanceDailyAdjustEntity;
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyAdjustMapper;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils.Evaluation;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 日级调整覆盖 (刀 E 第五类事实恒最高输入, 定案 22②; 2026-11-14 自 AttendanceDailyWriteService
 * 抽出防超 300 行): 该人该日最新一条调整值映射状态 + 判罚分钟清零, 纯函数重放同输入同账。
 * 整天假冲抵日 (status=请假) 不覆盖 —— 假账列原样保留。点查走 (emp, date) 索引。
 */
@Component
@RequiredArgsConstructor
public class AttendanceDailyAdjustSupport {

    private final AttendanceDailyAdjustMapper dailyAdjustMapper;

    /** 调整覆盖后的评估结果 (请假/无调整行原样返回) */
    public Evaluation override(Long employeeId, LocalDate date, Evaluation evaluation) {
        if (evaluation.status() == AttendanceDailyStatusEnum.LEAVE) {
            return evaluation;
        }
        AttendanceAdjustValueEnum adjust = latestOf(employeeId, date);
        if (adjust == null) {
            return evaluation;
        }
        return new Evaluation(0, 0, evaluation.missCard(),
                AttendanceDailyStatusEnum.ofCode(adjust.mappedDailyStatus()));
    }

    /** 该人该日最新一条调整值 (append-only 最新一条生效; 无行 / 未登记码 = null) */
    private AttendanceAdjustValueEnum latestOf(Long employeeId, LocalDate date) {
        AttendanceDailyAdjustEntity adjust = dailyAdjustMapper.selectOne(
                Wrappers.<AttendanceDailyAdjustEntity>lambdaQuery()
                        .eq(AttendanceDailyAdjustEntity::getEmployeeId, employeeId)
                        .eq(AttendanceDailyAdjustEntity::getWorkDate, date)
                        .orderByDesc(AttendanceDailyAdjustEntity::getId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return adjust == null ? null : AttendanceAdjustValueEnum.ofCode(adjust.getAdjustValue());
    }
}
