package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/** 角色-菜单权限点关联 (append-only) */
@Getter
@Setter
@TableName("sys_role_menu")
public class SysRoleMenuEntity extends AppendOnlyEntity {

    private Long roleId;

    private Long menuId;
}
