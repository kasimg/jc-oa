package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 登录日志 (V1 sys_login_log, append-only 审计流水 — 永不 UPDATE/DELETE)。
 */
@Getter
@Setter
@TableName("sys_login_log")
public class SysLoginLogEntity extends AppendOnlyEntity {

    private String username;

    private String operIp;

    private String browser;

    private String os;

    /** 0 成功 1 失败 */
    private Integer status;

    private String msg;
}
