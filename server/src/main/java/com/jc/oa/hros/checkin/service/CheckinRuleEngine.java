package com.jc.oa.hros.checkin.service;

import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.ACCURACY_LOW;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.ACCURACY_MISSING;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.CLIENT_TIME_INVALID;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.CROWD;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.DEVICE_CHANGED;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.DEV_OPTIONS;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.ENV_RISK;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.EXIF_MISMATCH;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.FIELD_WORK;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.LOCATION_INVALID;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.MOCK_LOCATION;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.NO_CARD_POINT;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.TELEPORT;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.TIME_SKEW;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.TOO_FREQUENT;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.WIFI_MATCHED;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinProps;
import com.jc.oa.hros.checkin.dto.CheckinJudgeInput;
import com.jc.oa.hros.checkin.dto.CheckinJudgeResult;
import com.jc.oa.hros.checkin.dto.CheckinSignalInput;
import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import com.jc.oa.hros.checkin.service.support.CheckinWifiSupport;
import com.jc.oa.hros.checkin.util.CheckinGeoUtils;
import com.jc.oa.hros.checkin.util.CheckinGeoUtils.GeoPoint;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

/**
 * 打卡判定引擎 (纯函数, 不碰库不落表): 12 条规则逐条命中原因, 结论由原因集合推导。
 *
     * <p>判定权只在服务端: 客户端上报的信号一律当「供词」看, 本类只做交叉校验与留痕归类。
     * 严重度口径 (CheckinReasonEnum): 任一拒绝 → 拒绝; 否则任一可疑 → 可疑; 否则通过 ——
     * 拒绝只给业务死路 (没定位 / 没点位 / 出范围 / 人脸不符 / 活体不过), 技术异常一律可疑放行,
     * 误伤成本高于放过。</p>
 */
@Component
public class CheckinRuleEngine {

    private final CheckinProps props;

    public CheckinRuleEngine(CheckinProps props) {
        this.props = props;
    }

    /** 最近点位与距离 (米; WiFi 命中且无定位时 metres=null) */
    private record Nearest(AttendanceCheckinQuery.CardPointRow point, Integer metres) {
    }

    /**
     * 判定主链: WiFi 匹配 (V297) → 定位 → 最近点位与范围 → 精度 → 设备环境 → 客户端时钟 →
     * 打卡间隔 → 换设备 → 聚集 → 瞬移 → 照片 EXIF。
     *
     * <p>WiFi 命中视同在场: 豁免定位类规则 (LOCATION_INVALID/精度/FIELD_WORK/EXIF 比对),
     * 无 GPS 也能打; 设备环境/时钟/间隔/瞬移/聚集等防伪规则不豁免。未命中回落距离链。</p>
     *
     * @param signal 客户端上报信号 (字段可空, 缺失折对应原因)
     * @param points 启用中的打卡点台账 (空 = 配置死路)
     * @param wifis  已挂点的打卡 WiFi 台账 (空 = 无 WiFi 轨, 走距离链)
     * @param ctx    服务端上下文 (时钟/上次设备/同点人数/上次坐标与时刻)
     * @param exif   照片自带 GPS (无 EXIF = null)
     */
    public CheckinJudgeResult evaluate(CheckinSignalInput signal,
            List<AttendanceCheckinQuery.CardPointRow> points,
            List<AttendanceCheckinQuery.CardWifiRow> wifis,
            CheckinJudgeInput ctx, GeoPoint exif) {
        List<CheckinReasonEnum> reasons = new ArrayList<>();
        GeoPoint here = location(signal, reasons);
        AttendanceCheckinQuery.CardPointRow wifiPoint = CheckinWifiSupport.matchPoint(signal, wifis, points);
        if (wifiPoint != null) {
            reasons.remove(LOCATION_INVALID);
            reasons.add(WIFI_MATCHED);
        }
        Nearest nearest = wifiPoint != null ? nearestOf(wifiPoint, here)
                : nearest(here, points, reasons);
        if (wifiPoint == null) {
            accuracy(here == null ? null : signal.accuracy(), reasons);
        }
        environment(signal, reasons);
        Integer skew = clock(signal, ctx, reasons);
        tooFrequent(ctx, reasons);
        deviceChanged(signal, ctx, reasons);
        teleport(here, ctx, reasons);
        crowd(ctx, reasons);
        if (wifiPoint == null) {
            exifPosition(here, exif, reasons);
        }
        return new CheckinJudgeResult(verdict(reasons), List.copyOf(reasons),
                nearest == null ? null : nearest.point().id(),
                nearest == null ? null : nearest.point().name(),
                nearest == null ? null : nearest.metres(), skew);
    }

    /** WiFi 命中点的距离留证: 有定位算真实距离 (可能出圈, 不再判 FIELD_WORK), 无定位 = null */
    private Nearest nearestOf(AttendanceCheckinQuery.CardPointRow point, GeoPoint here) {
        Integer metres = here == null || point.latitude() == null || point.longitude() == null ? null
                : CheckinGeoUtils.roundedMeters(CheckinGeoUtils.distanceMeters(here.lat(), here.lng(),
                        point.latitude(), point.longitude()));
        return new Nearest(point, metres);
    }

    /** 结论推导 (唯一口径点; 人脸段在写服务追加原因后复用本方法重算) */
    public static int verdict(List<CheckinReasonEnum> reasons) {
        int result = CheckinConstants.RESULT_PASS;
        for (CheckinReasonEnum reason : reasons) {
            if (reason.severity() > result) {
                result = reason.severity();
            }
        }
        return result;
    }

    /** 定位合法性 + 坐标系归一 (wgs84 → gcj02; 缺省按 gcj02, 台账即此坐标系) */
    private GeoPoint location(CheckinSignalInput signal, List<CheckinReasonEnum> reasons) {
        BigDecimal lat = signal.lat();
        BigDecimal lng = signal.lng();
        if (lat == null || lng == null || lat.abs().compareTo(CheckinConstants.LAT_ABS_MAX) > 0
                || lng.abs().compareTo(CheckinConstants.LNG_ABS_MAX) > 0
                || (lat.signum() == 0 && lng.signum() == 0)) {
            reasons.add(LOCATION_INVALID);
            return null;
        }
        return CheckinConstants.COORD_WGS84.equalsIgnoreCase(OaTexts.trim(signal.coordType()))
                ? CheckinGeoUtils.wgs84ToGcj02(lat, lng) : new GeoPoint(lat, lng);
    }

    /** 最近点位与范围判定; 无点位/点位无坐标 = 配置死路 (文案点名让管理员补点) */
    private Nearest nearest(GeoPoint here, List<AttendanceCheckinQuery.CardPointRow> points,
            List<CheckinReasonEnum> reasons) {
        if (CollectionUtils.isEmpty(points)) {
            reasons.add(NO_CARD_POINT);
            return null;
        }
        if (here == null) {
            return null;
        }
        AttendanceCheckinQuery.CardPointRow best = null;
        double bestMetres = Double.MAX_VALUE;
        for (AttendanceCheckinQuery.CardPointRow point : points) {
            if (point.latitude() == null || point.longitude() == null) {
                continue;
            }
            double metres = CheckinGeoUtils.distanceMeters(here.lat(), here.lng(),
                    point.latitude(), point.longitude());
            if (metres < bestMetres) {
                bestMetres = metres;
                best = point;
            }
        }
        if (best == null) {
            reasons.add(NO_CARD_POINT);
            return null;
        }
        int rounded = CheckinGeoUtils.roundedMeters(bestMetres);
        int range = best.cardRangeM() == null ? 0 : best.cardRangeM();
        if (rounded > range) {
            reasons.add(FIELD_WORK);
        }
        return new Nearest(best, rounded);
    }

    private void accuracy(BigDecimal accuracy, List<CheckinReasonEnum> reasons) {
        if (accuracy == null) {
            reasons.add(ACCURACY_MISSING);
        } else if (accuracy.compareTo(props.accuracyMaxM()) > 0) {
            reasons.add(ACCURACY_LOW);
        }
    }

    private void environment(CheckinSignalInput signal, List<CheckinReasonEnum> reasons) {
        if (Boolean.TRUE.equals(signal.mock())) {
            reasons.add(MOCK_LOCATION);
        }
        if (Boolean.TRUE.equals(signal.devOptions())) {
            reasons.add(DEV_OPTIONS);
        }
        if (Boolean.TRUE.equals(signal.rootHint()) || Boolean.TRUE.equals(signal.emulator())) {
            reasons.add(ENV_RISK);
        }
    }

    /** 客户端时间偏差 (正 = 客户端快); 未上报不判, 上报但格式非法折可疑; 返回偏差秒数供留证 */
    private Integer clock(CheckinSignalInput signal, CheckinJudgeInput ctx, List<CheckinReasonEnum> reasons) {
        String raw = OaTexts.trim(signal.clientTime());
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDateTime client;
        try {
            client = OffsetDateTime.parse(raw).atZoneSameInstant(OaTime.ZONE).toLocalDateTime();
        } catch (DateTimeParseException e) { // swallow-ok: 客户端时间非法是业务判定输入, 折 CLIENT_TIME_INVALID 可疑留痕
            reasons.add(CLIENT_TIME_INVALID);
            return null;
        }
        long skew = Duration.between(ctx.now(), client).getSeconds();
        if (Math.abs(skew) > props.timeSkewMaxSec()) {
            reasons.add(TIME_SKEW);
        }
        return (int) skew;
    }

    /** 换设备: 上次记录有设备指纹且本次不同 = 可疑 (首次打卡无从比对, 不判) */
    private void deviceChanged(CheckinSignalInput signal, CheckinJudgeInput ctx,
            List<CheckinReasonEnum> reasons) {
        String device = OaTexts.trim(signal.deviceId());
        if (OaTexts.hasText(ctx.lastDeviceId()) && OaTexts.hasText(device)
                && !ctx.lastDeviceId().equals(device)) {
            reasons.add(DEVICE_CHANGED);
        }
    }

    /**
     * 瞬移: 与本人上次打卡坐标/时刻折算移动速度, 超过上限 = 可疑 (定位伪造常见的「只在打卡时把位置
     * 改到公司」会留下人不可能有的位移)。任一侧缺坐标/时刻、时长非正 = 不判。上次坐标为原坐标系
     * 上报值, 与本次归一 gcj02 近似可比 (坐标系偏差远小于阈值量级)。
     */
    private void teleport(GeoPoint here, CheckinJudgeInput ctx, List<CheckinReasonEnum> reasons) {
        if (here == null || ctx.lastLat() == null || ctx.lastLng() == null || ctx.lastTime() == null) {
            return;
        }
        long seconds = Duration.between(ctx.lastTime(), ctx.now()).getSeconds();
        if (seconds <= 0) {
            return;
        }
        double metres = CheckinGeoUtils.distanceMeters(here.lat(), here.lng(),
                ctx.lastLat(), ctx.lastLng());
        double speedKmh = metres / seconds * 3.6;
        if (speedKmh > props.teleportSpeedKmh()) {
            reasons.add(TELEPORT);
        }
    }

    /**
     * 打卡间隔: 距本人上一条记录不足下限 = 拒绝 (防重复卡; 企微「打卡间隔 5 分钟」同口径,
     * 业务死路非技术异常)。首卡 (无历史) 不判; 上一条含被拒卡 —— append-only 留证同样计隔,
     * 被拒后立即重试仍会被拦, 等 5 分钟是规则本意。
     */
    private void tooFrequent(CheckinJudgeInput ctx, List<CheckinReasonEnum> reasons) {
        if (ctx.lastTime() == null) {
            return;
        }
        long seconds = Duration.between(ctx.lastTime(), ctx.now()).getSeconds();
        if (seconds < props.punchIntervalSec()) {
            reasons.add(TOO_FREQUENT);
        }
    }

    private void crowd(CheckinJudgeInput ctx, List<CheckinReasonEnum> reasons) {
        if (ctx.recentCrowdCount() >= props.crowdMinCount()) {
            reasons.add(CROWD);
        }
    }

    /** 照片 EXIF 与上报坐标交叉校验: 缺任一侧不判 (EXIF 可被剥离, 只作佐证) */
    private void exifPosition(GeoPoint here, GeoPoint exif, List<CheckinReasonEnum> reasons) {
        if (here == null || exif == null) {
            return;
        }
        double metres = CheckinGeoUtils.distanceMeters(exif.lat(), exif.lng(), here.lat(), here.lng());
        if (metres > props.exifMaxDiffM()) {
            reasons.add(EXIF_MISMATCH);
        }
    }
}
