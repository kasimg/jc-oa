package com.jc.oa.hros.checkin.util;

import com.jc.oa.hros.checkin.util.CheckinGeoUtils.GeoPoint;

/**
 * 极简 JPEG EXIF 读取器 (APP1/Exif → TIFF/IFD0 两枚标签, 不引第三方库):
 * ① GPS 坐标 (0x8825 → GPS IFD 的 0x0001~0x0004), 用于与上报坐标做交叉校验;
 * ② 方向 orientation (0x0112), 用于把缩略图/比对图转正 —— 手机竖拍图常靠标签转正,
 *    不转会让人脸比对在「躺着的人脸」上跑, 相似度白白掉档。
 *
 * <p>客户端可剥离/篡改 EXIF, 所以本读取器只做**佐证**: 无 EXIF 不拒绝 (大量安卓机型默认不打
 * GPS 标签), 解析失败一律返回 null, 绝不因一张坏图把打卡打成 500。</p>
 */
public final class CheckinExifParser {

    /** 解析结果: gps 可空 (无 GPS 标签), orientation 域外折 1 (不旋转) */
    public record Exif(GeoPoint gps, int orientation) {
    }

    private static final int SOI = 0xFFD8;
    private static final int APP1 = 0xFFE1;
    private static final int SOS = 0xFFDA;
    private static final int MARKER_MASK = 0xFF00;
    private static final int MARKER_PREFIX = 0xFF00;
    private static final int EXIF_HEADER_LEN = 6;
    private static final int TIFF_MAGIC = 42;
    private static final int IFD_ENTRY_LEN = 12;
    private static final int TAG_ORIENTATION = 0x0112;
    private static final int TAG_GPS_IFD = 0x8825;
    private static final int TAG_GPS_LAT_REF = 0x0001;
    private static final int TAG_GPS_LAT = 0x0002;
    private static final int TAG_GPS_LNG_REF = 0x0003;
    private static final int TAG_GPS_LNG = 0x0004;
    private static final int MIN_LEN = 16;
    private static final int ORIENTATION_NONE = 1;
    private static final int ORIENTATION_MAX = 8;

    private CheckinExifParser() {
    }

    /** 读照片 EXIF; 非 JPEG / 无 EXIF 段 = null (有段但缺 GPS = gps 为 null) */
    public static Exif read(byte[] jpeg) {
        if (jpeg == null || jpeg.length < MIN_LEN || u16(jpeg, 0, true) != SOI) {
            return null;
        }
        try {
            return scanSegments(jpeg);
        } catch (RuntimeException e) { // swallow-ok: EXIF 手写二进制扫描防御兜底, 坏图折 null 不把打卡打成 500
            return null;
        }
    }

    private static Exif scanSegments(byte[] buf) {
        int pos = 2;
        while (pos + 4 <= buf.length) {
            int marker = u16(buf, pos, true);
            if ((marker & MARKER_MASK) != MARKER_PREFIX || marker == SOS) {
                return null;
            }
            int len = u16(buf, pos + 2, true);
            if (len < 2 || pos + 2 + len > buf.length) {
                return null;
            }
            if (marker == APP1 && hasExifHeader(buf, pos + 4)) {
                return parseTiff(buf, pos + 4 + EXIF_HEADER_LEN);
            }
            pos += 2 + len;
        }
        return null;
    }

    private static boolean hasExifHeader(byte[] buf, int at) {
        return at + EXIF_HEADER_LEN <= buf.length && buf[at] == 'E' && buf[at + 1] == 'x'
                && buf[at + 2] == 'i' && buf[at + 3] == 'f' && buf[at + 4] == 0 && buf[at + 5] == 0;
    }

    private static Exif parseTiff(byte[] buf, int tiff) {
        if (tiff + 8 > buf.length) {
            return null;
        }
        boolean little = buf[tiff] == 'I' && buf[tiff + 1] == 'I';
        if (!little && !(buf[tiff] == 'M' && buf[tiff + 1] == 'M')) {
            return null;
        }
        if (u16(buf, tiff + 2, little) != TIFF_MAGIC) {
            return null;
        }
        long ifd0Rel = u32(buf, tiff + 4, little);
        int ifd0 = tiff + (int) ifd0Rel;
        int orientation = orientation(buf, ifd0, little);
        long gpsRel = gpsIfdOffset(buf, ifd0, little);
        GeoPoint gps = gpsRel < 0 ? null : readGps(buf, tiff, tiff + (int) gpsRel, little);
        return new Exif(gps, orientation);
    }

    /** IFD0 里的方向标签 (SHORT 内联在条目值位); 缺失/越界 = 1 */
    private static int orientation(byte[] buf, int ifd0, boolean little) {
        if (ifd0 + 2 > buf.length) {
            return ORIENTATION_NONE;
        }
        int count = u16(buf, ifd0, little);
        for (int i = 0; i < count; i++) {
            int entry = ifd0 + 2 + i * IFD_ENTRY_LEN;
            if (entry + IFD_ENTRY_LEN > buf.length) {
                return ORIENTATION_NONE;
            }
            if (u16(buf, entry, little) == TAG_ORIENTATION) {
                int value = u16(buf, entry + 8, little);
                return value >= ORIENTATION_NONE && value <= ORIENTATION_MAX ? value : ORIENTATION_NONE;
            }
        }
        return ORIENTATION_NONE;
    }

    /** IFD0 里找 GPS IFD 偏移 (相对 TIFF 头); 找不到 = -1 */
    private static long gpsIfdOffset(byte[] buf, int ifd0, boolean little) {
        if (ifd0 + 2 > buf.length) {
            return -1;
        }
        int count = u16(buf, ifd0, little);
        for (int i = 0; i < count; i++) {
            int entry = ifd0 + 2 + i * IFD_ENTRY_LEN;
            if (entry + IFD_ENTRY_LEN > buf.length) {
                return -1;
            }
            if (u16(buf, entry, little) == TAG_GPS_IFD) {
                return u32(buf, entry + 8, little);
            }
        }
        return -1;
    }

    private static GeoPoint readGps(byte[] buf, int tiff, int gpsIfd, boolean little) {
        if (gpsIfd + 2 > buf.length) {
            return null;
        }
        int count = u16(buf, gpsIfd, little);
        double[] lat = null;
        double[] lng = null;
        char latRef = 'N';
        char lngRef = 'E';
        for (int i = 0; i < count; i++) {
            int entry = gpsIfd + 2 + i * IFD_ENTRY_LEN;
            if (entry + IFD_ENTRY_LEN > buf.length) {
                return null;
            }
            int tag = u16(buf, entry, little);
            if (tag == TAG_GPS_LAT_REF) {
                latRef = (char) buf[entry + 8];
            } else if (tag == TAG_GPS_LNG_REF) {
                lngRef = (char) buf[entry + 8];
            } else if (tag == TAG_GPS_LAT) {
                lat = rationals(buf, tiff, entry, little);
            } else if (tag == TAG_GPS_LNG) {
                lng = rationals(buf, tiff, entry, little);
            }
        }
        if (lat == null || lng == null || lat.length < 3 || lng.length < 3) {
            return null;
        }
        double latDeg = CheckinGeoUtils.dmsToDegrees(lat[0], lat[1], lat[2]);
        double lngDeg = CheckinGeoUtils.dmsToDegrees(lng[0], lng[1], lng[2]);
        return new GeoPoint(CheckinGeoUtils.decimal(latRef == 'S' ? -Math.abs(latDeg) : latDeg),
                CheckinGeoUtils.decimal(lngRef == 'W' ? -Math.abs(lngDeg) : lngDeg));
    }

    /** RATIONAL[count] 三元组 (纬度/经度各三条: 度/分/秒); 偏移量相对 TIFF 头, 故 base = tiff */
    private static double[] rationals(byte[] buf, int tiff, int entry, boolean little) {
        int count = (int) u32(buf, entry + 4, little);
        long rel = u32(buf, entry + 8, little);
        if (count <= 0 || count > 3) {
            return new double[0];
        }
        double[] out = new double[count];
        int base = tiff + (int) rel;
        for (int i = 0; i < count; i++) {
            int at = base + i * 8;
            if (at + 8 > buf.length) {
                return new double[0];
            }
            long num = u32(buf, at, little);
            long den = u32(buf, at + 4, little);
            out[i] = den == 0 ? 0 : (double) num / den;
        }
        return out;
    }

    private static int u16(byte[] buf, int at, boolean little) {
        if (at < 0 || at + 2 > buf.length) {
            return -1;
        }
        int b0 = buf[at] & 0xFF;
        int b1 = buf[at + 1] & 0xFF;
        return little ? (b1 << 8) | b0 : (b0 << 8) | b1;
    }

    private static long u32(byte[] buf, int at, boolean little) {
        if (at < 0 || at + 4 > buf.length) {
            return 0;
        }
        long b0 = buf[at] & 0xFF;
        long b1 = buf[at + 1] & 0xFF;
        long b2 = buf[at + 2] & 0xFF;
        long b3 = buf[at + 3] & 0xFF;
        return little ? (b3 << 24) | (b2 << 16) | (b1 << 8) | b0
                : (b0 << 24) | (b1 << 16) | (b2 << 8) | b3;
    }
}
