package com.jc.oa.system.config.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

/**
 * 可疑打卡通知接收人校验闸 (红线 I 节 24: 规则块外置, ConfigService 只留单行委托):
 * 空表 = 清空 (发送时回落 hr 角色); ≤20; 保序去重; 逐个须为启用内部账号
 * (停用/已删/供应商/非数字同拒 SYS-0063)。回规范化的 id 字符串表 (JSON 数组落库口径)。
 */
@Component
@RequiredArgsConstructor
public class CheckinSuspiciousNotifyValidator {

    private final SysUserMapper userMapper;

    /** 接收人闸: 回保序去重后的 id 字符串表 (空表 = 清空) */
    public List<String> checkReceivers(List<String> userIds) {
        if (CollectionUtils.isEmpty(userIds)) {
            return List.of();
        }
        if (userIds.size() > SystemConstants.CHECKIN_SUSPICIOUS_NOTIFY_MAX) {
            throw SysConfigErrorCode.CHECKIN_SUSPICIOUS_NOTIFY_TOO_MANY.of();
        }
        List<String> ids = new ArrayList<>();
        for (String raw : userIds) {
            String id = String.valueOf(parseId(raw));
            if (!ids.contains(id)) {
                ids.add(id);
            }
        }
        requireActiveInternal(ids);
        return ids;
    }

    /** 非数字 = SYS-0063 (带原值) */
    private static long parseId(String raw) {
        try {
            return Long.parseLong(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw SysConfigErrorCode.CHECKIN_SUSPICIOUS_NOTIFY_INVALID.of(raw);
        }
    }

    /** 批量存在性: 启用内部账号 (status 0 / user_type 0, 已删行 @TableLogic 自动排除); 缺者 = SYS-0063 */
    private void requireActiveInternal(List<String> ids) {
        List<Long> parsed = ids.stream().map(Long::valueOf).toList();
        Set<Long> active = userMapper.selectList(Wrappers.<SysUserEntity>lambdaQuery()
                .select(SysUserEntity::getId)
                .in(SysUserEntity::getId, parsed)
                .eq(SysUserEntity::getStatus, 0)
                .eq(SysUserEntity::getUserType, 0)).stream()
                .map(SysUserEntity::getId).collect(Collectors.toSet());
        for (String id : ids) {
            if (!active.contains(Long.valueOf(id))) {
                throw SysConfigErrorCode.CHECKIN_SUSPICIOUS_NOTIFY_INVALID.of(id);
            }
        }
    }
}