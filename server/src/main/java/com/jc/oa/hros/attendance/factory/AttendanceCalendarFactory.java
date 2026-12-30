package com.jc.oa.hros.attendance.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceHolidaySaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceShiftSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDaySaveRequest;
import com.jc.oa.hros.attendance.entity.AttendanceCardPointEntity;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupSpecialDayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceHolidayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceHolidayTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceSpecialDayTypeEnum;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;

/**
 * 考勤日历侧写路径实体造行单源 (V144 刀1): 班次/节假日/组级特殊日期/打卡地点/WiFi。
 * 与 {@link AttendanceFactory} 同律 (红线 E20), 拆出防单类超 300 行;
 * 时刻 HH:mm ISO 解析闸 (ATT-1003) 在本类 requireTime/optionalTime 收口。
 */
@Component
public class AttendanceCalendarFactory {

    /**
     * 班次实体 (新增/编辑共用; V220 企微式模型): 类型闸 ATT-1047; 工作班上班区间必填
     * (止>起, ATT-1003/1004) + 午休必配 (成对且落上班区间内, ATT-1005, DB CHECK 兜底);
     * 可打卡时段缺省 04:00/03:59 (止≤起 = 次日语义); 迟到宽限 0~120 (ATT-1063);
     * 班次工时服务端按区间折算 (StageUtils 单源, ATT-1048), 不收前端值。
     * 休息班 (shiftType=2) 时刻段不消费, 服务端落 00:00~23:59 占位 (DB work_start NOT NULL 兜底)。
     */
    public AttendanceShiftEntity shift(AttendanceShiftSaveRequest req) {
        AttendanceShiftTypeEnum type = AttendanceErrorCode.SHIFT_TYPE_INVALID
                .require(AttendanceShiftTypeEnum.ofCode(req.shiftType()));
        boolean restDay = type == AttendanceShiftTypeEnum.REST;
        LocalTime workStart = restDay ? LocalTime.of(0, 0) : requireTime(req.workStart());
        LocalTime workEnd = restDay ? LocalTime.of(23, 59) : requireTime(req.workEnd());
        AttendanceShiftEntity s = new AttendanceShiftEntity();
        s.setName(OaTexts.text(OaTexts.trim(req.name())));
        s.setShiftType(type.code());
        s.setWorkStart(workStart);
        s.setWorkEnd(workEnd);
        if (!restDay) {
            assertRangeOrder(workEnd, workStart);
            LocalTime[] rest = pairTime(req.restStart(), req.restEnd());
            if (rest == null) {
                throw AttendanceErrorCode.REST_INVALID.of();
            }
            assertRest(rest[0], rest[1], workStart, workEnd);
            s.setRestStart(rest[0]);
            s.setRestEnd(rest[1]);
        }
        s.setCardStart(cardTime(req.cardStart(), AttendanceConstants.CARD_WINDOW_DEFAULT_START));
        s.setCardEnd(cardTime(req.cardEnd(), AttendanceConstants.CARD_WINDOW_DEFAULT_END));
        s.setGraceMinutes(grace(req.graceMinutes()));
        s.setWorkHours(AttendanceStageUtils.workHours(s));
        if (s.getWorkHours().compareTo(BigDecimal.valueOf(24)) > 0) {
            throw AttendanceErrorCode.SHIFT_HOURS_INVALID.of(s.getWorkHours());
        }
        s.setColor(OaTexts.blankToNull(OaTexts.trim(OaTexts.text(req.color()))));
        s.setIsDefault(Boolean.TRUE.equals(req.isDefault()));
        return s;
    }

    /** 节假日实体 (日期闸 ATT-1030 / 类型闸 ATT-1062; 名称空折 null) */
    public AttendanceHolidayEntity holiday(AttendanceHolidaySaveRequest req) {
        AttendanceHolidayTypeEnum type = AttendanceErrorCode.DAY_TYPE_INVALID
                .require(AttendanceHolidayTypeEnum.ofCode(req.dayType()));
        AttendanceHolidayEntity h = new AttendanceHolidayEntity();
        h.setHolidayDate(requireDate(req.holidayDate()));
        h.setDayType(type.code());
        h.setName(OaTexts.blankToNull(OaTexts.trim(OaTexts.text(req.name()))));
        return h;
    }

    /** 组级特殊日期实体 (id 数字闸 ATT-1007 / 日期闸 / 类型闸; 组存在性由 WriteService 现查) */
    public AttendanceGroupSpecialDayEntity specialDay(AttendanceSpecialDaySaveRequest req) {
        AttendanceSpecialDayTypeEnum type = AttendanceErrorCode.DAY_TYPE_INVALID
                .require(AttendanceSpecialDayTypeEnum.ofCode(req.dayType()));
        Long groupId = OrgIdUtils.parseOrNull(req.groupId());
        if (groupId == null) {
            throw AttendanceErrorCode.SCOPE_ID_INVALID.of(OaTexts.text(req.groupId()));
        }
        AttendanceGroupSpecialDayEntity d = new AttendanceGroupSpecialDayEntity();
        d.setGroupId(groupId);
        d.setSpecialDate(requireDate(req.specialDate()));
        d.setDayType(type.code());
        return d;
    }

    /** 打卡地点实体 (经纬度小数闸 + 范围 1~上限米, ATT-1061 收口) */
    public AttendanceCardPointEntity cardPoint(AttendanceCardPointSaveRequest req) {
        int range = req.cardRangeM() == null ? 0 : req.cardRangeM();
        if (range < 1 || range > AttendanceConstants.CARD_RANGE_MAX_M) {
            throw AttendanceErrorCode.CARD_POINT_VALUE_INVALID.of(
                    String.format(AttendanceConstants.CARD_RANGE_TEXT, range));
        }
        AttendanceCardPointEntity p = new AttendanceCardPointEntity();
        p.setName(OaTexts.text(OaTexts.trim(req.name())));
        p.setAddressName(OaTexts.text(OaTexts.trim(req.addressName())));
        p.setCardRangeM(range);
        p.setLongitude(requireDecimal(req.longitude()));
        p.setLatitude(requireDecimal(req.latitude()));
        p.setWorkPlaceId(req.workPlaceId());
        return p;
    }

    /** 打卡 WiFi 实体 (ssid/mac 成对唯一由 WriteService 查重) */
    public AttendanceCardWifiEntity cardWifi(AttendanceCardWifiSaveRequest req) {
        AttendanceCardWifiEntity w = new AttendanceCardWifiEntity();
        w.setSsid(OaTexts.text(OaTexts.trim(req.ssid())));
        w.setMac(OaTexts.text(OaTexts.trim(req.mac())));
        w.setCardPointId(req.cardPointId());
        return w;
    }

    /** 必填日期闸 (解析失败带原值出 ATT-1030; 与 AttendanceFactory.requireDate 同律分立防环) */
    private LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw AttendanceErrorCode.DATE_INVALID.of(OaTexts.text(raw));
        }
        return date;
    }

    /** 迟到宽限闸 (空 = 0; 0~120, ATT-1063) */
    private Integer grace(Integer raw) {
        if (raw == null) {
            return 0;
        }
        if (raw < 0 || raw > AttendanceConstants.GRACE_MAX_MINUTES) {
            throw AttendanceErrorCode.GRACE_INVALID.of(raw, AttendanceConstants.GRACE_MAX_MINUTES);
        }
        return raw;
    }

    /** 成对时刻解析 (都空 = null 未传; 单侧缺 = ATT-1003; 返回 [起, 止]) */
    private LocalTime[] pairTime(String start, String end) {
        boolean hasStart = OaTexts.hasText(start);
        boolean hasEnd = OaTexts.hasText(end);
        if (!hasStart && !hasEnd) {
            return null;
        }
        if (!hasStart || !hasEnd) {
            throw AttendanceErrorCode.TIME_INVALID.of(OaTexts.text(hasStart ? end : start));
        }
        return new LocalTime[] {parseTime(start), parseTime(end)};
    }

    /** 上班区间起止闸 (止晚于起, ATT-1004) */
    private void assertRangeOrder(LocalTime end, LocalTime start) {
        if (!end.isAfter(start)) {
            throw AttendanceErrorCode.TIME_RANGE_INVALID.of(end, start);
        }
    }

    /** 午休闸 (成对性已由 pairTime 闸): 整体落在上班区间内 (ATT-1005, DB CHECK 双钉) */
    private void assertRest(LocalTime restStart, LocalTime restEnd, LocalTime workStart,
            LocalTime workEnd) {
        if (!restEnd.isAfter(restStart)
                || restStart.isBefore(workStart) || restEnd.isAfter(workEnd)) {
            throw AttendanceErrorCode.REST_INVALID.of();
        }
    }

    /** 可打卡时刻解析 (空 = 落列默认; DB NOT NULL DEFAULT 兜底同值) */
    private LocalTime cardTime(String raw, String fallback) {
        LocalTime parsed = optionalTime(raw);
        return parsed == null ? LocalTime.parse(fallback) : parsed;
    }

    /** HH:mm 必填闸 (LocalTime ISO 解析, 禁散建 formatter —— 红线 21a) */
    private LocalTime requireTime(String raw) {
        if (!OaTexts.hasText(raw)) {
            throw AttendanceErrorCode.TIME_INVALID.of(OaTexts.text(raw));
        }
        return parseTime(raw);
    }

    /** HH:mm 可空闸 (空 = 未传) */
    private LocalTime optionalTime(String raw) {
        return OaTexts.hasText(raw) ? parseTime(raw) : null;
    }

    private LocalTime parseTime(String raw) {
        try {
            return LocalTime.parse(OaTexts.trim(raw));
        } catch (DateTimeParseException e) {
            throw AttendanceErrorCode.TIME_INVALID.of(OaTexts.trim(raw));
        }
    }

    /** 经纬度小数闸 (解析失败 ATT-1061 带原值) */
    private BigDecimal requireDecimal(String raw) {
        try {
            return new BigDecimal(OaTexts.trim(OaTexts.text(raw)));
        } catch (NumberFormatException e) {
            throw AttendanceErrorCode.CARD_POINT_VALUE_INVALID.of(OaTexts.text(raw));
        }
    }
}
