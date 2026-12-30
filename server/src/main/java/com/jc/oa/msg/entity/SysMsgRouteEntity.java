package com.jc.oa.msg.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 消息路由 (V75 sys_msg_route): 模板 × 语义受众 × 渠道 × 跳转地址。
 * audience_code/channel 的可用值由 spring bean 注册表决定 (AudienceSource / NotifyChannelWriter)。
 */
@Getter
@Setter
@TableName("sys_msg_route")
public class SysMsgRouteEntity extends BaseEntity {

    private String templateKey;

    private String audienceCode;

    /** POINT 受众的权限点; 其余受众为空 */
    private String audienceParam;

    private String channel;

    private String jumpUrl;

    private Boolean enabled;

    private String remark;
}
