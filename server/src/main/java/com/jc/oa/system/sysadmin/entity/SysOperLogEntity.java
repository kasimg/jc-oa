package com.jc.oa.system.sysadmin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 操作日志行 (V1/V3 sys_oper_log, append-only 审计流水)。
 * D-auth 只在账号写动作上**追加**留痕 (title='系统账号', business_type=2/3/4),
 * 抓包要的字段级 from/to 由 sys_field_data 载体承载, 本表作不可篡改的兜底审计面 (契约 §5-C2)。
 * created_at 由基类 AppendOnlyEntity 提供 (fill INSERT), 基类实体刀 2026-11-07 删自持遮蔽字段。
 */
@Getter
@Setter
@TableName("sys_oper_log")
public class SysOperLogEntity extends AppendOnlyEntity {

    /** 模块标题 (本域恒 '系统账号') */
    private String title;

    /** 0 其它 1 新增 2 修改 3 删除 4 授权 */
    private Integer businessType;

    private String requestMethod;

    /** 定位键: /api/sysadmin/users/<id> */
    private String requestUrl;

    /** 操作人 sys_user.id */
    private Long operId;

    private String operName;

    /** 入参摘要 (脱敏后): {"field":..,"from":..,"to":..} */
    private String operParam;

    /** 0 成功 1 失败 */
    private Integer status;
}
