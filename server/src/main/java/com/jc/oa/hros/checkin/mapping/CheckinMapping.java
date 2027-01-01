package com.jc.oa.hros.checkin.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.dto.CheckinCardPointView;
import com.jc.oa.hros.checkin.dto.CheckinReasonView;
import com.jc.oa.hros.checkin.dto.CheckinSelfShiftOptionView;
import com.jc.oa.hros.checkin.dto.CheckinShiftView;
import com.jc.oa.hros.checkin.dto.CheckinStageView;
import com.jc.oa.hros.checkin.dto.CheckinTodayView;
import com.jc.oa.hros.checkin.dto.CheckinVerdictView;
import com.jc.oa.hros.checkin.entity.CheckinRecordEntity;
import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import com.jc.oa.hros.checkin.enums.CheckinResultEnum;
import com.jc.oa.hros.checkin.enums.CheckinTypeEnum;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 打卡视图组装 (窗口 record/枚举 → 前端契约 record): 只做词面与字符串化, 不含判定与取数。
 * 经纬度出字符串 (BigDecimal 全局序列化口径, 同 AttendanceCardPointView); 照片路径一律不下发。
 * 考勤数据面收口 (期2 包A): 入参只收考勤窄窗口 {@link AttendanceCheckinQuery} 的自有 record,
 * 班次「是否休息/段窗口」由窗口算好放进锚, 本类零考勤实体/util/enum 依赖。
 */
public final class CheckinMapping {

    private CheckinMapping() {
    }

    /** 打卡点行 (App 就近选择用; 距离以服务端判定为准, 客户端算的只做展示) */
    public static CheckinCardPointView cardPointView(AttendanceCheckinQuery.CardPointRow point) {
        return new CheckinCardPointView(point.id(), point.name(), point.addressName(),
                point.cardRangeM(), plain(point.longitude()), plain(point.latitude()));
    }

    /**
     * 今日班次锚视图 (窗口锚 null = 未挂组/组已删, App 折自由打卡; restDay=true = 今日休灰条,
     * 灰条卡段词面 null 与实体分支空串词面的差异由窗口保真, 本方法纯透传)。
     * 段窗口/宽限/可打卡时段全量下发 —— App 圆钮状态机数据驱动, 服务端不下发推导结论。
     */
    public static CheckinShiftView shiftView(AttendanceCheckinQuery.ShiftAnchor anchor) {
        if (anchor == null) {
            return null;
        }
        List<CheckinStageView> stages = anchor.stages().stream()
                .map(w -> new CheckinStageView(w.no(), w.start(), w.end()))
                .toList();
        return new CheckinShiftView(anchor.name(), anchor.shiftType(), anchor.restDay(), stages,
                anchor.graceMinutes(), anchor.cardStart(), anchor.cardEnd());
    }

    /** 自助选班候选 (窗口 record 透传; id 升序) */
    public static List<CheckinSelfShiftOptionView> selfShiftOptions(
            List<AttendanceCheckinQuery.SelfShiftOption> options) {
        return options.stream().map(o -> new CheckinSelfShiftOptionView(o.id(), o.name(), o.span()))
                .toList();
    }

    /** 今日打卡行 (点名称从点台账 Map 反查, 点位已删 = 空串) */
    public static CheckinTodayView todayView(CheckinRecordEntity record, Map<Long, String> pointNames) {
        return new CheckinTodayView(record.getId(), record.getCheckinType(),
                CheckinTypeEnum.textOf(record.getCheckinType()),
                record.getCheckinTime() == null ? OaTexts.text(null)
                        : OaTime.DATE_TIME.format(record.getCheckinTime()),
                record.getResult(), CheckinResultEnum.textOf(record.getResult()),
                record.getDistanceM(), pointNames.getOrDefault(record.getCardPointId(), OaTexts.text(null)),
                record.getFaceSimilarity(), record.getFacePass(), record.getLivenessPass());
    }

    /** 判定回执 (preview 与 punch 共用; preview 的 recordId/人脸段/活体段为 null) */
    public static CheckinVerdictView verdictView(Long recordId, Integer result, Integer punchType,
            List<CheckinReasonEnum> reasons, Integer distanceM, String pointName, String serverTime,
            BigDecimal faceSimilarity, Boolean facePass, Boolean livenessPass) {
        return new CheckinVerdictView(recordId, result, CheckinResultEnum.textOf(result), punchType,
                CheckinTypeEnum.textOf(punchType), reasonViews(reasons), distanceM, pointName,
                serverTime, faceSimilarity, facePass, livenessPass);
    }

    /** 原因列表 (码 + 当前词面; 前端逐条展示, 不拼接) */
    public static List<CheckinReasonView> reasonViews(List<CheckinReasonEnum> reasons) {
        return reasons.stream().map(r -> new CheckinReasonView(r.code(), r.text())).toList();
    }

    private static String plain(BigDecimal value) {
        return value == null ? OaTexts.text(null) : value.toPlainString();
    }
}
