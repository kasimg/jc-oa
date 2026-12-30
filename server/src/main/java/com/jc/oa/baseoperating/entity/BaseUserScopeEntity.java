package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 账号基地访问范围授权（V451 base_user_scope; DEFAULT/SPECIFIED/ALL）。
 */
@Getter
@Setter
@TableName("base_user_scope")
public class BaseUserScopeEntity extends BaseEntity {

    private Long userId;

    private String scopeMode;
}
