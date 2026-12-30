package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMapper;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤组薪资配置退役窄写窗口 (V291 合组刀; 归属域 payroll 的写窗口, 由 attendance 经
 * AttendancePayrollDetachQuery 端口调用): 考勤组删除前已过「无成员 + 无工资单」闸,
 * 故软删配置行不丢历史计薪单。
 */
@Service
@RequiredArgsConstructor
public class PayrollSalaryConfigReleaseWriteService {

    private final PayrollGroupMapper groupMapper;

    /** 按考勤组软删其两区薪资配置行 (无配置 = 幂等无操作; 调用方在跨区上下文) */
    @Transactional
    public void releaseByAttendanceGroupId(Long attendanceGroupId) {
        if (attendanceGroupId == null) {
            return;
        }
        for (PayrollGroupEntity group : groupMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollGroupEntity>lambdaQuery()
                .eq(PayrollGroupEntity::getAttGroupId, attendanceGroupId), PayrollGroupEntity::getZone))) {
            PayrollZoneSqlSupport.deleteById(groupMapper, PayrollGroupEntity::getId,
                    PayrollGroupEntity::getZone, group.getId());
        }
    }
}