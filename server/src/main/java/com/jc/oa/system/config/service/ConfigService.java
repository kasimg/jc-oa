package com.jc.oa.system.config.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.config.FrontendProps;
import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.entity.SysConfigEntity;
import com.jc.oa.system.config.mapper.SysConfigMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;

/**
 * 系统参数服务 (sys_config; 读键 config, 写端点 /system/payTimingSave)。
 *
 * <p>V1 建表后 Java 侧一直零引用 —— 本类是它的第一批消费方。当前只有一枚参数落地:
 * 「结算期望完成日」(阈值下线后付款时机卡唯一可配项), 口径与前端 settleParams.dueDay 同源。
 * 2026-11 配置化刀起, snapshot 兼带业务参数白名单下发 (param.* 前缀, 源 = application.yml
 * 经 FrontendProps 镜像; 前端据此获得与后端同值的限制参数, 改配置重启即全局生效)。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigService {

    /** 结算期望完成日的参数键 (月中批/月末批付款日由此派生) */
    public static final String KEY_PAY_TIMING_DUE_DAY = SystemConstants.PAY_TIMING_DUE_DAY_KEY;

    /** 参数缺失时的回落值 —— 既有 dev 库没灌 seed 也能跑, 不假设运维顺序 */
    public static final int DEFAULT_PAY_TIMING_DUE_DAY = 15;

    /** 打卡需拍照开关键 (单源 SystemConstants; 打卡域经 CheckinConfigRefMapper 只读同键) */
    public static final String KEY_CHECKIN_PHOTO_REQUIRED = SystemConstants.CHECKIN_PHOTO_REQUIRED_KEY;

    /** 打卡需活体开关键 (单源 SystemConstants; 打卡域经 CheckinConfigRefMapper 只读同键) */
    public static final String KEY_CHECKIN_LIVENESS_REQUIRED = SystemConstants.CHECKIN_LIVENESS_REQUIRED_KEY;

    /** 打卡定位方式键 (单源 SystemConstants; 打卡域经 CheckinConfigRefMapper 只读同键) */
    public static final String KEY_CHECKIN_LOCATION_PROVIDER = SystemConstants.CHECKIN_LOCATION_PROVIDER_KEY;

    /** 可疑打卡通知接收人键 (单源 SystemConstants; 打卡域经 CheckinConfigRefMapper 只读同键) */
    public static final String KEY_CHECKIN_SUSPICIOUS_NOTIFY_USERS = SystemConstants.CHECKIN_SUSPICIOUS_NOTIFY_USERS_KEY;

    /** 补卡时限天数键 (单源 SystemConstants; 考勤域经 AttendanceSysConfigRefMapper 只读同键) */
    public static final String KEY_PATCH_CARD_DAYS = SystemConstants.PATCH_CARD_DAYS_KEY;

    /** 补卡仅限当月开关键 (单源 SystemConstants; 考勤域经 AttendanceSysConfigRefMapper 只读同键) */
    public static final String KEY_PATCH_CARD_CURRENT_MONTH_ONLY = SystemConstants.PATCH_CARD_CURRENT_MONTH_ONLY_KEY;

    /** 需求默认受理人键 (单源 SystemConstants; 需求域经 DemandSysConfigRefMapper 只读同键) */
    public static final String KEY_DEMAND_DEFAULT_HANDLER = SystemConstants.DEMAND_DEFAULT_HANDLER_KEY;

    private static final int MIN_DAY = 1;
    private static final int MAX_DAY = 31;

    private final SysConfigMapper configMapper;
    private final FrontendProps frontendProps;
    private final CheckinSuspiciousNotifyValidator suspiciousNotifyValidator;
    private final PatchCardConfigValidator patchCardConfigValidator;
    private final CheckinLocationProviderValidator locationProviderValidator;
    private final DemandDefaultHandlerValidator demandDefaultHandlerValidator;

    /** 读键 config: sys_config 全表 key→value (值恒字符串) + param.* 业务参数白名单 (值为数字) */
    public Map<String, Object> snapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (SysConfigEntity row : configMapper.selectList(
                Wrappers.<SysConfigEntity>lambdaQuery().orderByAsc(SysConfigEntity::getId))) {
            out.put(row.getConfigKey(), row.getConfigValue());
        }
        putAppParams(out);
        return out;
    }

    /** 业务参数白名单 (键面前缀 param.*, 新增键先过 FrontendProps javadoc 的安全口径再进) */
    private void putAppParams(Map<String, Object> out) {
        out.put(SystemConstants.PARAM_UPLOAD_PERSONNEL_MAX_FILE_MB,
                frontendProps.upload().personnelMaxFileMb());
        out.put(SystemConstants.PARAM_APPROVAL_ATTACH_MAX_FILES,
                frontendProps.approval().attachMaxFiles());
        out.put(SystemConstants.PARAM_APPROVAL_CHAIN_MAX_SIZE,
                frontendProps.approval().chainMaxSize());
        out.put(SystemConstants.PARAM_REPORT_MAX_RECEIVERS,
                frontendProps.report().maxReceivers());
        out.put(SystemConstants.PARAM_REPORT_MAX_ATTACHMENTS,
                frontendProps.report().maxAttachments());
        out.put(SystemConstants.PARAM_TASK_MAX_ASSIGNEES,
                frontendProps.task().maxAssignees());
    }

    /** 期望完成日 (1~31); 参数行不存在或值不可解析时回落默认值 */
    public int payTimingDueDay() {
        return readInt(KEY_PAY_TIMING_DUE_DAY, DEFAULT_PAY_TIMING_DUE_DAY);
    }

    /** 维护付款时机: 全量覆写单键, 1~31 服务端二次校验 (与前端 settleParamsNext 同判据) */
    @Transactional
    public int savePayTiming(Integer day) {
        if (day == null || day < MIN_DAY || day > MAX_DAY) {
            throw SysConfigErrorCode.PAY_TIMING_DAY_INVALID.of();
        }
        upsert(KEY_PAY_TIMING_DUE_DAY, String.valueOf(day), SystemConstants.PAY_TIMING_NOTE);
        log.info(SystemConstants.LOG_PAY_TIMING, day);
        return day;
    }

    /** 打卡需拍照开关 (2026-11-25 拍照配置化刀): 缺行/非 false 一律 true (保守回落, 行为不变) */
    public boolean checkinPhotoRequired() {
        return !SystemConstants.CONFIG_FALSE.equals(findValue(KEY_CHECKIN_PHOTO_REQUIRED));
    }

    /** 维护打卡需拍照开关: 布尔二次校验, 免重启生效 (App 经 /checkin/self 感知) */
    @Transactional
    public boolean saveCheckinPhoto(Boolean required) {
        SysConfigErrorCode.CHECKIN_PHOTO_INVALID.require(required);
        upsert(KEY_CHECKIN_PHOTO_REQUIRED, String.valueOf(required), SystemConstants.CHECKIN_PHOTO_NOTE);
        log.info(SystemConstants.LOG_CHECKIN_PHOTO, required);
        return required;
    }

    /** 打卡需活体开关 (2026-11-26 活体配置化刀): 缺行/非 false 一律 true (保守回落, 行为不变) */
    public boolean checkinLivenessRequired() {
        return !SystemConstants.CONFIG_FALSE.equals(findValue(KEY_CHECKIN_LIVENESS_REQUIRED));
    }

    /** 维护打卡需活体开关: 布尔二次校验, 免重启生效 (关=跳过活体段; 活体仍依赖人脸通道) */
    @Transactional
    public boolean saveCheckinLiveness(Boolean required) {
        SysConfigErrorCode.CHECKIN_LIVENESS_INVALID.require(required);
        upsert(KEY_CHECKIN_LIVENESS_REQUIRED, String.valueOf(required), SystemConstants.CHECKIN_LIVENESS_NOTE);
        log.info(SystemConstants.LOG_CHECKIN_LIVENESS, required);
        return required;
    }

    /** 打卡定位方式 (缺行/脏值回落 amap: 2026-12-24 定位方式切换刀) */
    public String checkinLocationProvider() {
        String value = findValue(KEY_CHECKIN_LOCATION_PROVIDER);
        return SystemConstants.CHECKIN_LOCATION_PROVIDER_SYSTEM.equals(value)
                ? SystemConstants.CHECKIN_LOCATION_PROVIDER_SYSTEM
                : SystemConstants.CHECKIN_LOCATION_PROVIDER_AMAP;
    }

    /** 维护打卡定位方式: 只收 amap / system, 免重启生效 (App 经 /checkin/self 感知) */
    @Transactional
    public String saveCheckinLocationProvider(String provider) {
        String valid = locationProviderValidator.checkProvider(provider);
        upsert(KEY_CHECKIN_LOCATION_PROVIDER, valid,
                SystemConstants.CHECKIN_LOCATION_PROVIDER_NOTE);
        log.info(SystemConstants.LOG_CHECKIN_LOCATION_PROVIDER, valid);
        return valid;
    }

    /** 维护可疑打卡通知接收人 (2026-12-07 可疑卡通知刀): 空表=清空发送时回落 hr 角色;
     *  校验外置 Validator (≤20 + 逐个启用内部账号), JSON 数组落库免重启生效 */
    @Transactional
    public List<String> saveCheckinSuspiciousNotify(List<String> userIds) {
        List<String> ids = suspiciousNotifyValidator.checkReceivers(userIds);
        upsert(KEY_CHECKIN_SUSPICIOUS_NOTIFY_USERS, OaJsonb.write(ids), SystemConstants.CHECKIN_SUSPICIOUS_NOTIFY_NOTE);
        log.info(SystemConstants.LOG_CHECKIN_SUSPICIOUS_NOTIFY, ids.size());
        return ids;
    }

    /** 维护补卡时限天数 (2026-12-15 补卡时限刀): 全局默认, 组级 patch_card_days 优先; 免重启生效 */
    @Transactional
    public int savePatchCardDays(Integer days) {
        int valid = patchCardConfigValidator.checkDays(days);
        upsert(KEY_PATCH_CARD_DAYS, String.valueOf(valid), SystemConstants.PATCH_CARD_DAYS_NOTE);
        log.info(SystemConstants.LOG_PATCH_CARD_DAYS, valid);
        return valid;
    }

    /** 维护补卡仅限当月开关 (2026-12-15 补卡时限刀): 开=不能补上个月的卡 (APR-1151); 免重启生效 */
    @Transactional
    public boolean savePatchCardCurrentMonth(Boolean required) {
        boolean valid = patchCardConfigValidator.checkCurrentMonth(required);
        upsert(KEY_PATCH_CARD_CURRENT_MONTH_ONLY, String.valueOf(valid),
                SystemConstants.PATCH_CARD_CURRENT_MONTH_ONLY_NOTE);
        log.info(SystemConstants.LOG_PATCH_CARD_CURRENT_MONTH, valid);
        return valid;
    }

    /** 维护需求默认受理人 (external agent demand): 目标须为启用管理员 (SYS-0068); 免重启生效 */
    @Transactional
    public String saveDemandDefaultHandler(String userId) {
        String valid = demandDefaultHandlerValidator.checkUserId(userId);
        upsert(KEY_DEMAND_DEFAULT_HANDLER, valid, SystemConstants.DEMAND_DEFAULT_HANDLER_NOTE,
                SystemConstants.DEMAND_DEFAULT_HANDLER_REMARK);
        log.info(SystemConstants.LOG_DEMAND_DEFAULT_HANDLER, valid);
        return valid;
    }

    private int readInt(String key, int fallback) {
        String raw = findValue(key);
        if (!OaTexts.hasText(raw)) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(OaTexts.trim(raw));
            return parsed < MIN_DAY || parsed > MAX_DAY ? fallback : parsed;
        } catch (NumberFormatException e) {
            throw SysConfigErrorCode.CONFIG_NOT_INT.of(key, raw);
        }
    }

    private String findValue(String key) {
        SysConfigEntity row = firstRow(key);
        return row == null ? null : row.getConfigValue();
    }

    private void upsert(String key, String value, String name) {
        upsert(key, value, name, SystemConstants.PAY_TIMING_REMARK);
    }

    private void upsert(String key, String value, String name, String remark) {
        SysConfigEntity row = firstRow(key);
        if (row == null) {
            SysConfigEntity created = new SysConfigEntity();
            created.setConfigKey(key);
            created.setConfigName(name);
            created.setConfigValue(value);
            created.setIsSystem(Boolean.TRUE);
            created.setRemark(remark);
            configMapper.insert(created);
            return;
        }
        row.setConfigValue(value);
        configMapper.updateById(row);
    }

    private SysConfigEntity firstRow(String key) {
        List<SysConfigEntity> hits = configMapper.selectList(
                Wrappers.<SysConfigEntity>lambdaQuery().eq(SysConfigEntity::getConfigKey, key).orderByAsc(SysConfigEntity::getId));
        return hits.isEmpty() ? null : hits.get(0);
    }
}
