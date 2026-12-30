package com.jc.oa.hros.checkin;

import java.math.BigDecimal;
import java.util.Set;

/**
 * 打卡域常量 (读键 / 写权限点 / 判定阈值 / 词面模板)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 *
 * <p>数值纪律: ArchUnit 全域禁 double/float <b>字段</b> (§2.6-6), 故浮点只以 {@link BigDecimal}
 * 或方法内局部量出现; 几何/图像换算的字面量就地写在 util 方法体里。</p>
 */
public final class CheckinConstants {

    // ==== 读键 / 写权限点 ====
    /** 打卡自助读键 (GET /api/checkin/self, 行恒「自己」, 身份由会话反查) */
    public static final String KEY_SELF = "checkinSelf";

    /**
     * App 打卡点 (检视 + 提交共用): 与 attendance.punch.self 互不包含 —— 本点只落打卡域记录,
     * 不连带拿到门户考勤打卡/代打卡能力。
     */
    public static final String PUNCH_POINT = "checkin.punch.self";

    // ==== 附件通道 (FileConstants 自持同值副本防跨域边, 改点两处同步) ====
    public static final String BIZ = "checkin";

    // ==== 参数名 ====
    public static final String PARAM_SIGNALS = "signals";
    public static final String PARAM_PHOTO = "photo";
    /** sys_config 反查键参名 (CheckinConfigRefMapper) */
    public static final String PARAM_KEY = "key";
    /** 接收人 id 集参名 (CheckinOrgRefMapper.activeInternalIds) */
    public static final String PARAM_IDS = "ids";
    /** 可疑打卡通知接收人配置键 (V303; 自持 SystemConstants 同值副本防跨域 import,
     *  CheckinConfigKeyParityTest 钉双源逐值一致, 改值两处同步) */
    public static final String SUSPICIOUS_NOTIFY_USERS_KEY = "checkin.suspicious_notify_users";
    /** 打卡需拍照开关键 (自持 SystemConstants 同值副本防跨域 import, CheckinConfigKeyParityTest 钉一致) */
    public static final String CHECKIN_PHOTO_REQUIRED_KEY = "checkin.photo_required";
    /** 打卡需活体开关键 (自持 SystemConstants 同值副本防跨域 import, CheckinConfigKeyParityTest 钉一致) */
    public static final String CHECKIN_LIVENESS_REQUIRED_KEY = "checkin.liveness_required";
    /** 打卡定位方式配置键/值域 (自持 SystemConstants 同值副本防跨域 import, CheckinConfigKeyParityTest 钉一致) */
    public static final String CHECKIN_LOCATION_PROVIDER_KEY = "checkin.location_provider";
    public static final String LOCATION_PROVIDER_AMAP = "amap";
    public static final String LOCATION_PROVIDER_SYSTEM = "system";
    /** 布尔配置关值 (sys_config 值恒字符串; 缺行/非 false 一律 true 保守回落) */
    public static final String CONFIG_FALSE = "false";
    /** 空串常量 (replaceAll 替换目标 / 判空; 字面量收编) */
    public static final String EMPTY = "";

    // ==== 值域 (DB CHECK 同口径) ====
    /** 原因严重度 0 = 仅留痕不影响结论 (如首次采集底片) */
    public static final int RESULT_INFO = 0;
    /** 判定结果: 1通过 / 2可疑 / 3拒绝 */
    public static final int RESULT_PASS = 1;
    public static final int RESULT_SUSPICIOUS = 2;
    public static final int RESULT_REJECT = 3;

    /** 坐标系词面 (客户端上报; 打卡点台账 = gcj02) */
    public static final String COORD_GCJ02 = "gcj02";
    public static final String COORD_WGS84 = "wgs84";

    /** 在职状态值域 (hros_employee.work_status: 1试用/2正式/3待离职; 与他域 AttendanceConstants 同值自持) */
    public static final int EMPLOYEE_ON_DUTY_MIN = 1;
    public static final int EMPLOYEE_ON_DUTY_MAX = 3;

    /** 坐标合法域 (十进制度): 越界或 0,0 = 没拿到定位 */
    public static final BigDecimal LAT_ABS_MAX = new BigDecimal("90");
    public static final BigDecimal LNG_ABS_MAX = new BigDecimal("180");

    // ==== WiFi BSSID 归一 (V297 WiFi 刀; 判定引擎单源) ====
    /** 非十六进制字符剔除正则 (归一为小写 12 位 hex 再比对) */
    public static final String MAC_NON_HEX_REGEX = "[^0-9a-f]";
    /** Android 定位权限缺失时系统返回的占位 BSSID (归一后), 视为未拿到 WiFi */
    public static final String MAC_PLACEHOLDER = "020000000000";
    /** 合法 MAC 归一后长度 (12 位十六进制) */
    public static final int MAC_HEX_LENGTH = 12;

    // ==== 判定阈值已迁 CheckinProps (oa.checkin.*, 2026-11 配置化刀; 防作弊阈值永不下发前端) ====
    /** 信号 JSON 原文长度上限 (防大包; 超出 = 参数非法) */
    public static final int SIGNAL_JSON_MAX = 4000;

    // ==== 图像处理 ====
    /** 比对前图像长边压缩上限 (像素): 云端体积/耗时控制 */
    public static final int FACE_IMAGE_MAX_PX = 640;
    /**
     * 活体检测输入长边上限 (像素), 与比对件分开: 压到 640 的重编码会洗掉屏幕翻拍的摩尔纹
     * (2026-10-30 实测同一翻拍照 640px 活体分 0.98 误过 / 1080px 0.86 正确拒),
     * 1080 = 试用全矩阵 6/6 拦翻拍的验证口径。
     */
    public static final int LIVENESS_IMAGE_MAX_PX = 1080;
    /** 缩略图最长边 (像素) */
    public static final int THUMB_MAX_PX = 320;
    public static final String IMAGE_FORMAT = "jpg";
    public static final String IMAGE_EXT = "jpg";
    public static final String IMAGE_MIME = "image/jpeg";

    // ==== 词面模板 (String.format 单源; 拼接禁令红线 21e) ====
    /** 距离展示: 距「点位」xx 米 */
    public static final String TEXT_DISTANCE = "距「%s」%d 米";
    /** 缩略图相对路径: 原路径去扩展名 + _thumb + .jpg */
    public static final String TEXT_THUMB_PATH = "%s_%s.%s";
    /** 派生件后缀 (插在原图名后): 缩略图 / 人脸底片 */
    public static final String SUFFIX_THUMB = "thumb";
    public static final String SUFFIX_FACE = "face";
    /** 未知占位 */
    public static final String TEXT_UNKNOWN = "未知";

    // ==== 日志 ====
    public static final String LOG_PHOTO_STORED = "打卡照片落盘 {} ({} 字节, .{})";
    public static final String LOG_FACE_DISABLED = "人脸比对未配置 (secretId 空), 打卡不比对";
    public static final String LOG_FACE_MOCK = "人脸通道 MOCK: 相似度恒 {} / 活体恒通过 (接百度 V3 前的链路点亮)";
    public static final String LOG_FACE_FAILED = "人脸比对调用失败, 本次不比对: {}";
    public static final String LOG_THUMB_FAILED = "打卡缩略图生成失败, 仅存原图: {}";
    public static final String LOG_FACE_IMAGE_FAILED = "打卡照片无法解码, 本次不比对: {}";
    public static final String LOG_BASELINE_UNREADABLE = "人脸底片读取失败, 本次不比对: {}";
    public static final String LOG_EXIF_NONE = "打卡照片无 EXIF GPS (客户端剥离或非 JPEG): {}";
    public static final String LOG_BASELINE_CREATED = "员工 {} 首次打卡, 自动采集人脸底片 {}";

    /** 打卡照片扩展名白名单 (只收图片; 原图保 EXIF 供位置佐证) */
    public static final Set<String> PHOTO_EXTS = Set.of("jpg", "jpeg", "png");

    private CheckinConstants() {
    }
}
