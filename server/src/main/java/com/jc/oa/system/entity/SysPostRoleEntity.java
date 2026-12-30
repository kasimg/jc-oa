package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 岗位→角色唯一映射 (刀2 联动真值, V191): 一岗一角色, uk_sys_post_role_post 罩未删行。
 * 维护走岗位主档页「对应角色」(写闸 act:org.position.role), 消费方 = 人事岗位变更联动
 * ({@link com.jc.oa.system.sysadmin.service.PostRoleLinkService})。
 */
@Getter
@Setter
@TableName("sys_post_role")
public class SysPostRoleEntity extends BaseEntity {

    /** 岗位 id (hros_position, 跨域引用只存 id) */
    private Long postId;

    /** 角色 id (sys_role) */
    private Long roleId;
}
