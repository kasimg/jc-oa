package com.jc.oa.hros.checkin.enums;

import com.jc.oa.hros.checkin.CheckinConstants;

/**
 * 打卡判定原因 (hros_checkin_record.reasons 数组元素 = {@link #code()})。
 *
 * <p>严重度单源: 0 仅留痕 / 2 可疑 / 3 拒绝。结论由原因集合推导 ——
 * 任一拒绝 → 拒绝, 否则任一可疑 → 可疑, 否则通过 (拒绝只给「业务死路」, 技术异常一律可疑放行,
 * 误伤成本高于放过)。码值落库后不得改名 (历史记录按码回显)。</p>
 */
public enum CheckinReasonEnum {

    /** 无坐标 / 坐标越界 (业务死路) */
    LOCATION_INVALID("定位缺失或坐标非法", CheckinConstants.RESULT_REJECT),

    /** 台账无可用打卡点 (配置死路, 文案点名让管理员补点) */
    NO_CARD_POINT("未配置可用打卡点", CheckinConstants.RESULT_REJECT),

    /** 与最近打卡点距离超过其有效范围 (历史码: 2026-11-25 外勤刀前出圈=拒; 现出圈走 FIELD_WORK, 本码仅历史回显) */
    OUT_OF_RANGE("不在打卡范围内", CheckinConstants.RESULT_REJECT),

    /** 范围外外勤打卡 (2026-11-25 外勤刀: 出圈不再拒, 留痕放行计考勤, 必拍照由 FIELD_PHOTO_REQUIRED 兜底) */
    FIELD_WORK("范围外外勤打卡", CheckinConstants.RESULT_INFO),

    /** 外勤打卡未带照片 (业务死路: 外勤必拍, 配置免拍也绕不过) */
    FIELD_PHOTO_REQUIRED("外勤打卡必须拍照", CheckinConstants.RESULT_REJECT),

    /** 定位精度大于上限 */
    ACCURACY_LOW("定位精度偏低", CheckinConstants.RESULT_SUSPICIOUS),

    /** 客户端未上报精度 */
    ACCURACY_MISSING("未取到定位精度", CheckinConstants.RESULT_SUSPICIOUS),

    /** 系统定位接口返回模拟位置标记 (安卓 mock provider) */
    MOCK_LOCATION("检测到模拟定位标记", CheckinConstants.RESULT_SUSPICIOUS),

    /** 安卓开发者选项开启 (模拟定位的前置条件) */
    DEV_OPTIONS("开发者选项已开启", CheckinConstants.RESULT_SUSPICIOUS),

    /** root / 模拟器 / hook 痕迹 */
    ENV_RISK("设备环境异常（越狱/模拟器/hook）", CheckinConstants.RESULT_SUSPICIOUS),

    /** 客户端时间与服务端偏差超限 */
    TIME_SKEW("客户端时间与服务端偏差过大", CheckinConstants.RESULT_SUSPICIOUS),

    /** 客户端时间格式不可解析 */
    CLIENT_TIME_INVALID("客户端时间格式非法", CheckinConstants.RESULT_SUSPICIOUS),

    /** 设备指纹与本人上一条记录不同 */
    DEVICE_CHANGED("设备指纹与上次打卡不一致", CheckinConstants.RESULT_SUSPICIOUS),

    /** 同一打卡点窗口内多人打卡 (代打聚集信号) */
    CROWD("同点位短时间内多人打卡", CheckinConstants.RESULT_SUSPICIOUS),

    /** 照片 EXIF 坐标与上报坐标偏差超限 */
    EXIF_MISMATCH("照片位置与上报位置不一致", CheckinConstants.RESULT_SUSPICIOUS),

    /** 与本人底片比对未通过 (防代打主闸) */
    FACE_MISMATCH("人脸比对未通过", CheckinConstants.RESULT_REJECT),

    /** 静态活体检测未通过 (防照片/翻拍冒充; 未配置或技术故障不产生本原因) */
    LIVENESS_FAIL("活体检测未通过", CheckinConstants.RESULT_REJECT),

    /** 与本人上次打卡坐标/时刻折算移动速度超限 (位置瞬移信号) */
    TELEPORT("与上次打卡位置瞬移", CheckinConstants.RESULT_SUSPICIOUS),

    /** 距本人上一条记录不足打卡间隔下限 (防重复卡, 企微「打卡间隔 5 分钟」同口径, 业务死路) */
    TOO_FREQUENT("打卡间隔过短，请稍后再试", CheckinConstants.RESULT_REJECT),

    /** 首次打卡自动采集底片 (仅留痕, 不影响结论) */
    FACE_BASELINE_CREATED("首次打卡已采集人脸底片", CheckinConstants.RESULT_INFO),

    /** 所连 WiFi BSSID 命中打卡点台账 (2026-11-26 WiFi 刀: 视同在场, 豁免定位类规则, 仅留痕) */
    WIFI_MATCHED("WiFi 命中打卡点", CheckinConstants.RESULT_INFO);

    private final String text;
    private final int severity;

    CheckinReasonEnum(String text, int severity) {
        this.text = text;
        this.severity = severity;
    }

    /** 原因码 (落库口径 = 枚举名) */
    public String code() {
        return name();
    }

    public String text() {
        return text;
    }

    /** 严重度: 0 留痕 / 2 可疑 / 3 拒绝 */
    public int severity() {
        return severity;
    }

    /** 码 → 枚举 (历史脏码 → null, 读侧原样回显码) */
    public static CheckinReasonEnum ofCode(String code) {
        if (code == null) {
            return null;
        }
        for (CheckinReasonEnum value : values()) {
            if (value.name().equals(code)) {
                return value;
            }
        }
        return null;
    }
}
