-- =====================================================================
-- V81__push_channel.sql — 移动端推送渠道 (app 审批提醒)
--   * sys_push_device: 登录人 × 推送 CID (uni-app x 侧 uni.getPushClientId 拿到后 bind)
--   * push 渠道 = NotifyChannelWriter 新 bean ("push"), 下发走 oa.push.relay-url 指向的
--     uniCloud unipush-relay 云函数 (协议 {secret, pushes:[{cid,title,content,payload}]});
--     未配 relay 地址/密钥时渠道静默禁用, 不影响站内信与其余功能
--   * 路由只推内部审批链 (提交→商务 / gm / fin + 完成/驳回→发起人);
--     supplier_confirm 不推 —— 供应商环节一律 PC/门户, 不出 app
-- =====================================================================

CREATE TABLE sys_push_device (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT       NOT NULL,      -- sys_user.id
    cid        VARCHAR(128) NOT NULL,      -- UniPush clientId (getPushClientId)
    platform   VARCHAR(30)  NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);
-- 同人同设备幂等重绑; 换号后旧绑定保留 (推送按消息受众过滤, 不看设备历史)
CREATE UNIQUE INDEX uk_sys_push_device ON sys_push_device (user_id, cid) WHERE deleted = FALSE;
CREATE INDEX idx_sys_push_device_user ON sys_push_device (user_id) WHERE deleted = FALSE;
COMMENT ON TABLE sys_push_device IS '移动端推送设备: 登录人×CID; 渠道实现见 msg PushChannelWriter';

-- push 渠道路由 (jump_url = app 内深链, 与站内信行的 web 路由互不影响)
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('settle_apply_submitted', 'BIZ_OWNER', NULL, 'push', '/pages/todo/todo', TRUE, '提交/重提 → 项目商务负责人 (app 审批提醒)'),
    ('settle_apply_gm',        'POINT', 'settle.approve',    'push', '/pages/todo/todo', TRUE, '供应商确认后 → 总经办审批权限人 (app 审批提醒)'),
    ('settle_apply_fin',       'POINT', 'settle.finApprove', 'push', '/pages/todo/todo', TRUE, '总经办通过后 → 财务审批权限人 (app 审批提醒)'),
    ('settle_apply_done',      'INITIATOR', NULL, 'push', '/pages/todo/todo', TRUE, '结算完成 → 发起人 (app 回执)'),
    ('settle_rejected',        'INITIATOR', NULL, 'push', '/pages/todo/todo', TRUE, '任一节点驳回 → 发起人 (app 回执)');
