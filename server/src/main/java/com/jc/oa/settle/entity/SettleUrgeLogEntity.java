package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 催办留痕 (V31 settle_urge_log, append-only; 前端 urgeLogs[])。
 * channels JSONB → 前端 channels 数组: 2026-11-07 起新行恒 ["站内消息"] (企业微信/邮件拍板不做, 选项摘除;
 * 历史行可能带当年选过的外部渠道, append-only 不回改); note = 操作人填的催促说明 → 前端 note。
 * 正文不在这里拼 —— 消息模板单源在前端。
 */
@Getter
@Setter
@TableName(value = "settle_urge_log", autoResultMap = true)
public class SettleUrgeLogEntity extends AppendOnlyEntity {

    /** 催办编号 (uk 唯一, 服务端生成 UG-NNN; 前端无此键) */
    private String code;

    /** 被催结算月 YYYY-MM → 前端 month */
    private String month;

    /** 被催人 (PM 显示名) → 前端 pm */
    private String target;

    /** 渠道数组 (新行恒站内消息) → 前端 channels */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String channels;

    /** 催促说明 → 前端 note */
    private String note;

    /** 操作人显示名 → 前端 by */
    private String operatorName;
}
