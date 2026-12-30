package com.jc.oa.fin.mapper;

import com.jc.oa.fin.FinConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 载体字段跨域只读投影 (sys_field_data; 禁写) —— V7 通用扩展值表。
 * bankAccounts 的 rule/monthIn/monthOut 与 bankFlows 的 source 无 schema 列
 * (契约 §5-B): 落载体行 biz_object='bank_account'/'bank_flow', data JSONB;
 * uk(biz_object,biz_id) 一行一对象, 读侧整表装载 (行数 = 账户数+有 source 流水数)。
 * 写侧走 system 载体写窄门面 SysFieldCarrierWriteService (2026-11-06 数据域清欠期②簇D,
 * 原名 FinFieldDataMapper 收编为 RefMapper 形态)。
 */
@Mapper
public interface FinFieldDataRefMapper {

    /** 载体行 (bid + data JSONB 文本, service 解析) */
    record CarrierRef(Long bid, String data) { // CarrierRef: 载体行引用 (对齐 accountCarriers 族方法名; 原 DataRef 消歧义,)
    }

    /** 账户载体全量 (data::text 交 service 解析; {"rule":..,"monthIn":..,"monthOut":..}) */
    @Select("""
            select biz_id as bid, data::text as data from sys_field_data
            where biz_object = 'bank_account' and deleted = false
            """)
    List<CarrierRef> accountCarriers();

    /** 流水载体全量 ({"source":..}; 无 source 的存量流水无载体行, 读侧归 '') */
    @Select("""
            select biz_id as bid, data::text as data from sys_field_data
            where biz_object = 'bank_flow' and deleted = false
            """)
    List<CarrierRef> flowCarriers();

    /** 导入批次载体全量 ({"rows":N}; 本仓导入不解析文件内容, 行数只是前端展示值 → 载体列无源, 契约 §5-B) */
    @Select("""
            select biz_id as bid, data::text as data from sys_field_data
            where biz_object = 'bank_pull_batch' and deleted = false
            """)
    List<CarrierRef> batchCarriers();

    /** 单对象载体 (批次/流水写侧走 SysFieldCarrierWriteService 门面 upsert, 本方法留作按对象精确读) */
    @Select("""
        select data::text as data from sys_field_data
        where biz_object = #{bizObject} and biz_id = #{bizId} and deleted = false limit 1
        """)
    String dataOf(@Param(FinConstants.BIZ_OBJECT) String bizObject, @Param(FinConstants.BIZ_ID) Long bizId);
}
