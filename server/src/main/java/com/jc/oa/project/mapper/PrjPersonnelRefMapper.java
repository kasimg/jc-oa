package com.jc.oa.project.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 必填强校验的两处判定依据 (只读跨域投影; 甲方 0924-01#11「项目的商务负责人只能从项目对应
 * 客户的商务负责人里选」+ 0925-01 第 2 条「项目助理候选只筛选项目助理角色」)。
 *
 * <p>与本仓跨域口径一致 (见 settle 的 SettleProjectMapper): 由<b>读方</b>自建只读投影，
 * 不引对方模块的实体与写链。cus_customer.biz_owners 是 V33 段② 的逗号串列 (非 JSONB)，
 * 归一口径复用 CustomerMapping.ownerList，免得两处各拆一遍。</p>
 *
 * <p>另收项目变更留痕 who 反查 {@link #nicknames} (2026-11-07 数据域清欠期② 自 PrjChangeLogMapper
 * 原样搬入, SQL 不变)。全文件禁写。</p>
 */
@Mapper
public interface PrjPersonnelRefMapper {

    /** 昵称投影行 (别名单字母: PG 折叠未加引号别名为小写, 坑见 CusCustomerMapper 注释) */
    record NickRef(Long uid, String nick) {
    }

    /** 客户商务负责人 (库内逗号串原文); 客户不存在或已软删 → null = 「这一单没法判子集」 */
    @Select("select biz_owners from cus_customer where id = #{id} and deleted = false limit 1")
    String customerOwners(Long id);

    /**
     * 项目助理候选显示名 = 挂 role_key='pa' (seed auth.sql role 11「项目助理」) 的<b>启用</b>账号。
     * nickname 为空的账号不算候选 (与前端 people.ts 的 assistantOptions 同判：说不出名字的人没法找他)，
     * 停用账号同样剔除 —— 否则「给离职的人挂着助理名」会一直过校验。
     */
    @Select("""
        select u.nickname from sys_user u
         join sys_user_role ur on ur.user_id = u.id
         join sys_role r on r.id = ur.role_id
         where r.role_key = 'pa' and r.status = 0 and r.deleted = false
         and u.status = 0 and u.deleted = false and coalesce(u.nickname, '') <> ''
        """)
    List<String> assistantNames();

    /**
     * sys_user id→nickname 全量映射, 供变更留痕 who 反查 (留痕只落 created_by, 显示名读侧还原)。
     * <b>含已删账号 —— 故意不带 deleted 过滤, 语义钉死</b>: 留痕是历史事实, 操作人删号后历史行仍须
     * 显示当年的名字; 补 deleted 过滤 = 历史留痕 who 静默变空 (勿「顺手修」)。
     */
    @Select("select id as uid, nickname as nick from sys_user")
    List<NickRef> nicknames();
}
