package com.jc.oa.hros.checkin.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 坐标换算纯函数 (无第三方 SDK): haversine 直线距离 + WGS84→GCJ02 偏移。
 * 打卡点台账由高德/腾讯拾取器填入 = GCJ02; 手机系统定位多为 WGS84, 判定前统一到 GCJ02 再算距离,
 * 否则同一地点会凭空出现几百米偏差。境外坐标不做偏移 (GCJ02 只在中国境内生效)。
 *
 * <p>ArchUnit 禁 double/float <b>字段</b>, 故常量系数就地写在方法体 (局部量不受限)。</p>
 */
public final class CheckinGeoUtils {

    private CheckinGeoUtils() {
    }

    /** 坐标点 (经纬度, 十进制度; BigDecimal 免浮点字段与精度漂移) */
    public record GeoPoint(BigDecimal lat, BigDecimal lng) {
    }

    /** 两点间地表直线距离 (米, haversine) */
    public static double distanceMeters(BigDecimal lat1, BigDecimal lng1, BigDecimal lat2, BigDecimal lng2) {
        double radLat1 = Math.toRadians(lat1.doubleValue());
        double radLat2 = Math.toRadians(lat2.doubleValue());
        double deltaLat = radLat2 - radLat1;
        double deltaLng = Math.toRadians(lng2.doubleValue() - lng1.doubleValue());
        double h = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(radLat1) * Math.cos(radLat2)
                * Math.sin(deltaLng / 2) * Math.sin(deltaLng / 2);
        return 2 * 6371000.0 * Math.asin(Math.sqrt(h));
    }

    /** 距离取整到米 (超精度无意义; 展示与落库同口径) */
    public static int roundedMeters(double meters) {
        return (int) Math.round(meters);
    }

    /** WGS84 → GCJ02 (境外/非中国境内原样返回) */
    public static GeoPoint wgs84ToGcj02(BigDecimal lat, BigDecimal lng) {
        if (outsideChina(lat.doubleValue(), lng.doubleValue())) {
            return new GeoPoint(lat, lng);
        }
        double radLat = lat.doubleValue() / 180.0 * Math.PI;
        double magic = Math.sin(radLat);
        magic = 1 - 0.00669342162296594323 * magic * magic;
        double sqrtMagic = Math.sqrt(magic);
        double dLat = transformLat(lng.doubleValue() - 105.0, lat.doubleValue() - 35.0)
                * 180.0 / ((6378245.0 * (1 - 0.00669342162296594323)) / (magic * sqrtMagic) * Math.PI);
        double dLng = transformLng(lng.doubleValue() - 105.0, lat.doubleValue() - 35.0)
                * 180.0 / (6378245.0 / sqrtMagic * Math.cos(radLat) * Math.PI);
        return new GeoPoint(decimal(lat.doubleValue() + dLat), decimal(lng.doubleValue() + dLng));
    }

    /** 十进制度 → 落库标度 (NUMERIC(10,6)) */
    public static BigDecimal decimal(double degrees) {
        return BigDecimal.valueOf(degrees).setScale(6, RoundingMode.HALF_UP);
    }

    /** 度分秒三元组 → 十进制度 (EXIF GPS 解析用) */
    public static double dmsToDegrees(double degrees, double minutes, double seconds) {
        double sign = degrees < 0 ? -1 : 1;
        return sign * (Math.abs(degrees) + minutes / 60.0 + seconds / 3600.0);
    }

    private static boolean outsideChina(double lat, double lng) {
        return lat < 3.86 || lat > 53.55 || lng < 73.66 || lng > 135.05;
    }

    private static double transformLat(double x, double y) {
        double ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y
                + 0.2 * Math.sqrt(Math.abs(x));
        ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
        ret += (20.0 * Math.sin(y * Math.PI) + 40.0 * Math.sin(y / 3.0 * Math.PI)) * 2.0 / 3.0;
        ret += (160.0 * Math.sin(y / 12.0 * Math.PI) + 320.0 * Math.sin(y * Math.PI / 30.0)) * 2.0 / 3.0;
        return ret;
    }

    private static double transformLng(double x, double y) {
        double ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
        ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
        ret += (20.0 * Math.sin(x * Math.PI) + 40.0 * Math.sin(x / 3.0 * Math.PI)) * 2.0 / 3.0;
        ret += (150.0 * Math.sin(x / 12.0 * Math.PI) + 300.0 * Math.sin(x / 30.0 * Math.PI)) * 2.0 / 3.0;
        return ret;
    }
}
