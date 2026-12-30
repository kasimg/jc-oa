package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作汇报默认汇报对象 (一人一行; 提交时记住, 第二次默认带出; sysadmin 代改走管理端)。
 */
@Getter
@Setter
@TableName(value = "work_report_receiver_cfg", autoResultMap = true)
public class WorkReportReceiverCfgEntity extends BaseEntity {

    /** 属主 sys_user.id (唯一, 软删占键坑见 V203 部分唯一索引) */
    private Long userId;

    /** 记住的默认汇报对象 [{id,name}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String receivers;
}
