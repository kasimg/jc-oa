package com.jc.oa.common.trail.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 统一业务留痕一行 (V354 biz_trail_record, append-only; ticket 02)。
 * 四类记录 (原始凭证及识别结果/字段变更/状态流转/对账确认快照) 共表存储, 类型与结构化内容在 payload。
 * 永不 UPDATE/DELETE: 实体继承 AppendOnlyEntity, 写侧只 insert; 操作时间 = created_at (Base 填充)。
 */
@Getter
@Setter
@TableName(value = "biz_trail_record", autoResultMap = true)
public class BizTrailRecordEntity extends AppendOnlyEntity {

    /** 记录类型: SOURCE_DOC / FIELD_CHANGE / STATUS_CHANGE / CONFIRM_SNAPSHOT */
    private String kind;

    /** 单据类型 code (TrailDocTypeEnum) */
    private String docType;

    private Long docId;

    /** 单据号快照 */
    private String docCode;

    /** 单据版本 (业务域自维护版本号快照) */
    private Integer docVersion;

    /** 主项目编号 (prj_project.code) */
    private String projectCode;

    private String projectName;

    /** 多项目编号数组 JSONB (跨项目单据并集裁项目范围用) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String projectCodes;

    /** 供应商编号 (S-00xx; 供应商会话 self 白名单匹配) */
    private String supplierCode;

    private String supplierName;

    /** 可见范围: INTERNAL / SUPPLIER */
    private String visibility;

    /** 业务发生日期 (与操作时间 created_at 分开; 历史缺失可空) */
    private java.time.LocalDate occurredOn;

    /** 触发动作码 */
    private String action;

    /** 操作来源: USER / SYSTEM */
    private String source;

    private Long actorId;

    /** 操作人/系统来源显示名快照 */
    private String actorName;

    /** 更正原因 */
    private String reason;

    /** 类型化内容 JSONB: 字段变更/状态前后/原始凭证与识别值/确认快照 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String payload;
}
