package com.jc.oa.system.config.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 推送渠道 (V31 sys_channel, 系统配置-渠道管理页签)。
 * 抓包 channels 行无 id 且以 name 为身份; state「启用/停用」落 enabled 布尔列。
 */
@Getter
@Setter
@TableName("sys_channel")
public class SysChannelEntity extends BaseEntity {

    private String name;

    /** Webhook | SMTP | 企微应用 | 内置 */
    private String type;

    private String note;

    private Boolean enabled;
}
