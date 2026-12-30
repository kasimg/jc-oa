package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/** 用户-角色关联 (BR-SYS-4 一对多, UI 一期单选; append-only) */
@Getter
@Setter
@TableName("sys_user_role")
public class SysUserRoleEntity extends AppendOnlyEntity {

    private Long userId;

    private Long roleId;
}
