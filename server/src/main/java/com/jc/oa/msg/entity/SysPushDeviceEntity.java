package com.jc.oa.msg.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 移动端推送设备 (V81 sys_push_device): 登录人 × UniPush clientId。
 * uk (user_id, cid) 幂等重绑; 平台串仅排障语义。
 */
@Getter
@Setter
@TableName("sys_push_device")
public class SysPushDeviceEntity extends BaseEntity {

    /** 绑定人 (sys_user.id) */
    private Long userId;

    /** UniPush clientId (uni-app x getPushClientId) */
    private String cid;

    /** 平台串 (android / ios / 鸿蒙; 排障用) */
    private String platform;
}
