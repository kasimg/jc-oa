package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportPreviewView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 考勤 → AI 对外排班导入窄门面 (消费域 ai): 只放预检与正式导入两读写口,
 * Web 内部导入仍走 AttendanceScheduleImportWriteService; 两端共用同一套解析/校验/写库.
 */
@Service
@RequiredArgsConstructor
public class AttendanceAiScheduleImportService {

    private final AttendanceScheduleImportWriteService writeService;

    /** 零写入预检 (解析/校验/封账周期闸; 行错误进 errors, 文件级非法抛 ATT 错误码) */
    public AttendanceScheduleImportPreviewView preview(String groupId, String month,
            String fileName, long size, byte[] bytes) {
        return writeService.previewSchedule(groupId, month, fileName, size, bytes);
    }

    /** 正式导入 (整批校验通过才写库; 任一错误整批不写入) */
    public AttendanceScheduleImportView importSchedule(String groupId, String month,
            String fileName, long size, byte[] bytes) {
        return writeService.importSchedule(groupId, month, fileName, size, bytes);
    }
}