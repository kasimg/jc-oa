package com.jc.oa.system.config.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 系统参数 (V1 sys_config, key-value)。
 * 本仓当前只消费「结算期望完成日」一枚 (系统配置页-付款时机卡), 读键与写端点见 ConfigService。
 */
@Getter
@Setter
@TableName("sys_config")
public class SysConfigEntity extends BaseEntity {

    private String configName;

    private String configKey;

    private String configValue;

    /** 内置参数禁删 (is_system) */
    private Boolean isSystem;

    private String remark;
}
