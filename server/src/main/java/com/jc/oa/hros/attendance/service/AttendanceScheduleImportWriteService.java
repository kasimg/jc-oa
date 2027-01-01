package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportPreviewView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportView;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.service.AttendanceScheduleImportSupport.CellOp;
import com.jc.oa.hros.attendance.service.AttendanceScheduleImportSupport.Plan;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 排班 Excel 矩阵导入写服务 (Web 会话导入与 AI 对外导入共用):
 * 解析/校验在 AttendanceScheduleImportPlanner (零写入); 本类只做整批校验通过后的落库.
 * 写入来源 source=5; 空白格 softClear 清空; 任一错误整批不写入.
 */
@Service
@RequiredArgsConstructor
public class AttendanceScheduleImportWriteService {

    private final AttendanceScheduleImportSupport planner;
    private final AttendanceScheduleMapper scheduleMapper;

    /** Web 入口 (multipart 文件) */
    @Transactional
    public AttendanceScheduleImportView importSchedule(String groupId, String month,
            MultipartFile file) {
        if (file == null) {
            return importSchedule(groupId, month, null, 0, new byte[0]);
        }
        byte[] bytes = readBytes(file);
        return importSchedule(groupId, month, file.getOriginalFilename(), file.getSize(), bytes);
    }

    /** 字节流入口 (AI 对外接口 / Web multipart 共用) */
    @Transactional
    public AttendanceScheduleImportView importSchedule(String groupId, String month,
            String fileName, long size, byte[] bytes) {
        Plan plan = planner.plan(groupId, month, fileName, size, bytes);
        if (!plan.errors().isEmpty()) {
            return new AttendanceScheduleImportView(false, plan.ops().size(), 0, 0,
                    plan.errors());
        }
        int filled = 0;
        int cleared = 0;
        for (CellOp op : plan.ops()) {
            if (op.shiftId() == null) {
                scheduleMapper.softClear(op.employeeId(), op.date(),
                        AttendanceScheduleConstants.SOURCE_IMPORT);
                cleared++;
            } else {
                applyShifts(op, plan.groupId());
                filled++;
            }
        }
        return new AttendanceScheduleImportView(true, plan.ops().size(), filled, cleared,
                List.of());
    }

    /** 零写入预检 (AI 对外 preview 入口): 同源解析/校验, 返回将填充/清空格数与逐行错误 */
    @Transactional(readOnly = true)
    public AttendanceScheduleImportPreviewView previewSchedule(String groupId, String month,
            String fileName, long size, byte[] bytes) {
        Plan plan = planner.plan(groupId, month, fileName, size, bytes);
        return new AttendanceScheduleImportPreviewView(plan.errors().isEmpty(),
                plan.ops().size(), plan.plannedFilled(), plan.plannedCleared(), plan.errors());
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("读取文件失败");
        }
    }

    private void applyShifts(CellOp op, Long groupId) {
        int revived = scheduleMapper.revive(op.employeeId(), op.date(), op.shiftId(), groupId,
                AttendanceScheduleConstants.SOURCE_IMPORT);
        if (revived == 0) {
            AttendanceScheduleEntity entity = new AttendanceScheduleEntity();
            entity.setEmployeeId(op.employeeId());
            entity.setWorkDate(op.date());
            entity.setShiftId(op.shiftId());
            entity.setGroupId(groupId);
            entity.setSource(AttendanceScheduleConstants.SOURCE_IMPORT);
            scheduleMapper.insert(entity);
        }
    }
}