package com.jc.oa.asset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 资产流转记录 (V23 建表 + V35 kind CHECK 补强, 接管) —— append-only 只增不改:
 * 记错记一笔反向动作, 永不 UPDATE/DELETE (CI grep 挡)。持有人与状态由本表按 asset_code 现算,
 * asset_item 不落状态列 (原站 assets.js 同款语义)。
 *
 * <p>kind 值域 1 领用 2 归还 3 调拨 4 送修 5 修复 6 报废 7 丢失 8 盘点 (V23 列注释 + V35
 * ck_asset_log_kind)。created_at 语义 = 业务日期 (前端 at, 用户填的 YYYY-MM-DD, 落当日零点),
 * 不是记录时刻 —— 与 V35 种子灌法一致; 记录先后按 id ASC。from_holder 列 (原持有人) 前端
 * AssetLog 无对应键, 本行不填不读 (写进库没人读的半截不造)。</p>
 *
 * <p>dueOn = 预计归还日期 (V50 列): 仅领用/调拨可带, 带了 = 租借在外; 在借与否由
 * {@link com.jc.oa.asset.mapping.AssetMapping#loanOf} 按日志现算, 不落状态列。
 * srcInst = 落账来源审批单 code (V50 列, AB6 起映射): 手工登记恒空, 申请单钩子落账带 FA-*;
 * 读侧 logViews 暂不出键 (前端 AssetLog 无此键, 来源面看台账 note 尾缀与维修记录 srcInst)。</p>
 */
@Getter
@Setter
@TableName("asset_log")
public class AssetLogEntity extends AppendOnlyEntity {

    /** 资产编号 (asset_item.code, 非数字主键 —— 一物一码直接挂) */
    private String assetCode;

    /** 流转类型 (1~8, AssetMapping 互转中文) */
    private Integer kind;

    /** 领用人/接收人 (领用/调拨必填; 其余动作无关人) */
    private String who;

    /** 备注 */
    private String note;

    /** 预计归还日期 (V50 列; 仅领用/调拨可带, 非空 = 租借在外; 在借由 AssetMapping.loanOf 现算) */
    private LocalDate dueOn;

    /** 落账来源审批单 code (V50 列, AB6): 手工登记恒空; 申请单钩子落账带 flow_instance.code */
    private String srcInst;

    /** 登记人显示名 (会话取, 禁前端传) */
    private String operatorName;
}
