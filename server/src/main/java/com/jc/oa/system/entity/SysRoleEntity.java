package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色 (V1 sys_role; V4 增 parent_id/is_preset)。
 * BR-SYS-3/4: 名称唯一/预置不可删; BR-SYS-8: parent_id 单级继承, 预置恒空。
 * 名称唯一另有 partial 唯一索引 uk_sys_role_name (V262, WHERE NOT deleted) 兜并发窗口。
 */
@Getter
@Setter
@TableName("sys_role")
public class SysRoleEntity extends BaseEntity {

    private String name;

    private String roleKey;

    private Integer orderNum;

    /** 1全公司 2自定义(sys_role_dept) 3本部门 4本部门及以下 5本人 (配置化暂缓, 仅存储) */
    private Integer dataScope;

    private Long parentId;

    private Boolean isPreset;

    /** 0 启用 1 停用 */
    private Integer status;

    private String remark;
}
