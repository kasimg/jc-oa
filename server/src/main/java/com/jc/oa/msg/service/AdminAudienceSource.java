package com.jc.oa.msg.service;

import com.jc.oa.msg.mapper.MsgAdminRefMapper;
import com.jc.oa.msg.notify.AudienceSource;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * ADMIN 受众: admin 角色绑定的全部启用账号 (按角色解析, 不钉死单账号; audience_param 忽略)。
 * 管理员全知拍板 (2026-10-29): 当前仅结算链路由挂载 (V180) —— 结算节点少、金额敏感、管理员
 * 实际兼任审批操作者; 审批中心自定义审批单量大且管理员非操作者, 有意不挂。
 */
@Component
@RequiredArgsConstructor
public class AdminAudienceSource implements AudienceSource {

    private final MsgAdminRefMapper adminRefMapper;

    @Override
    public String code() {
        return NotifyConstants.AUDIENCE_ADMIN;
    }

    @Override
    public List<Long> resolve(String param, Map<String, Object> scope) {
        return adminRefMapper.activeAdminIds();
    }
}
