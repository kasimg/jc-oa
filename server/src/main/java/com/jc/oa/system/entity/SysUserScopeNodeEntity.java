package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/** 账号组织数据域手动清单 (append-only, V166; data_scope=2 时生效, 改配置 = 物理删重写) */
@Getter
@Setter
@TableName("sys_user_scope_node")
public class SysUserScopeNodeEntity extends AppendOnlyEntity {

    private Long userId;

    /** 勾选的组织节点 (hros_department.id, 可见集含其子树) */
    private Long deptId;
}
