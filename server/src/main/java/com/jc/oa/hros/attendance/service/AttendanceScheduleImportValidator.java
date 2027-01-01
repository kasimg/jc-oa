package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 排班 Excel 导入文件级规则闸: 文件类型/大小 + 周期月标签 + 排班制组闸。
 * 行级/单元格级错误由导入服务收集为错误清单 (整批不写入), 不走异常。
 */
@Component
@RequiredArgsConstructor
public class AttendanceScheduleImportValidator {

    public void requireFile(String fileName, long size) {
        if (size <= 0) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("文件为空");
        }
        String name = OaTexts.text(fileName).toLowerCase();
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("仅支持 .xlsx/.xls 文件");
        }
        if (size > AttendanceScheduleConstants.IMPORT_MAX_BYTES) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("文件大小须不超过 10MB");
        }
    }

    /** 周期月标签 YYYY-MM (结束月口径); 非法 ATT-1116 */
    public YearMonth requireCycleMonth(String raw) {
        try {
            return YearMonth.parse(OaTexts.trim(OaTexts.text(raw)));
        } catch (DateTimeParseException e) {
            throw AttendanceErrorCode.MONTH_PARAM_INVALID.of(OaTexts.text(raw));
        }
    }

    /** 日期表头列左侧必须留姓名、账号两列 */
    public void requireHeaderPosition(int firstDateCol) {
        if (firstDateCol < 2) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("日期列左侧须有姓名、账号两列");
        }
    }

    /** 未找到日期表头行 */
    public void requireHeaderFound() {
        throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("未找到日期表头行");
    }

    /** 表头日期必须在当前 21~20 周期窗口内 */
    public void requireHeaderDateInWindow(String rawCell, LocalDate date, LocalDate[] window) {
        if (date.isBefore(window[0]) || date.isAfter(window[1])) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of(
                    "日期列「" + OaTexts.text(rawCell).trim() + "」不在当前周期内");
        }
    }

    /** 表头日期列不可重复 */
    public void requireHeaderDateUnique(String rawCell, boolean added) {
        if (!added) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of(
                    "日期列「" + OaTexts.text(rawCell).trim() + "」重复");
        }
    }

    /** 当前选中组必须为排班制组 (ATT-1077) */
    public void requireScheduledGroup(AttendanceGroupEntity group) {
        if (group == null) {
            throw AttendanceErrorCode.GROUP_NOT_FOUND.of();
        }
        if (!Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType())) {
            throw AttendanceErrorCode.SCHEDULE_GROUP_TYPE_INVALID.of(
                    OaTexts.text(group.getName()));
        }
    }
}