package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 菜单/权限功能点 (V1 sys_menu; BR-MENU-1: 菜单树=权限功能点树)。
 * menu_type: 0目录 1菜单 2按钮 (按钮/页面级预置, 不开放增删改)。
 */
@Getter
@Setter
@TableName("sys_menu")
public class SysMenuEntity extends BaseEntity {

    private Long parentId;

    private String name;

    private Integer menuType;

    private String path;

    private String component;

    /** 权限点: 模块:对象:动作 (§1.4) */
    private String perms;

    private String icon;

    private Integer orderNum;

    /** 0 显示 1 隐藏 */
    private Integer visible;

    /** 0 启用 1 停用 (BR-MENU-4: 停用替代删除) */
    private Integer status;
}
