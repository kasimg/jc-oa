package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 账号基地访问范围指定基地明细（V451 base_user_scope_item; scope_mode=SPECIFIED 时生效）。
 */
@Getter
@Setter
@TableName("base_user_scope_item")
public class BaseUserScopeItemEntity extends BaseEntity {

    private Long userId;

    private Long baseId;
}
