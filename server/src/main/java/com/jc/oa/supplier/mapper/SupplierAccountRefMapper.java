package com.jc.oa.supplier.mapper;

import com.jc.oa.supplier.SupplierConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 供应商账号归属只读反查 (sys_user / sys_user_role / sys_role / sup_contact / sup_supplier; 禁写)。
 * 两段绑定并轨: 门户账号 s00xx 约定 ∪ sup_contact.user_id。
 * 2026-11-07 数据域清欠期② 收编: 变更通知收件人 (商务总监三跳 / 门户账号, 原 SupplierChangeNotifier
 * 直注 system 域 mapper)、self 白名单 sid 编号约定级 (原 SupplierScopeService 直注 SysUserMapper)、
 * 变更单审批人账号与留痕昵称反查 (原 SupChangeReqMapper.accounts / SupChangeLogMapper.nicknames, SQL 原样) 归此。
 */
@Mapper
public interface SupplierAccountRefMapper {

    /** 门户账号行 (含停用, 供系统账号列表标注归属) */
    record PortalAccountRef(Long uid, String uname) {
    }

    record ContactRef(Long uid, Long sid) {
    }

    record SupplierNameRef(Long sid, String sname) {
    }

    /** 账号类型投影行 (self 白名单编号约定级: user_type 守卫 + username 反解档案号) */
    record AccountTypeRef(Integer utype, String uname) {
    }

    /** 昵称投影行 (留痕 who; 别名单字母: PG 折叠未加引号别名为小写, 坑见 CusCustomerMapper 注释) */
    record NickRef(Long uid, String nick) {
    }

    /** 账号投影行 (变更单 reviewer_id → username) */
    record AcctRef(Long uid, String acct) {
    }

    /**
     * 角色挂人的启用账号 id (变更通知收件人, 原 SupplierChangeNotifier 三跳 wrapper 逐一对齐):
     * 角色按 role_key 精确定位 (软删角色不认, 不看角色停启用); 关联表 append-only 全收; 账号 status=0
     * 且未软删; 关联重复行由 distinct 去重 (原 LinkedHashSet); id 升序 (SupplierChangeNotifyTest 钉收件人顺序)。
     */
    @Select("""
        select distinct u.id from sys_user u
        join sys_user_role ur on ur.user_id = u.id
        join sys_role r on r.id = ur.role_id
        where r.role_key = #{roleKey} and r.deleted = false
        and u.status = 0 and u.deleted = false
        order by u.id
        """)
    List<Long> activeRoleUserIds(String roleKey);

    /** 该档全部启用门户账号 id (s00xx 精确匹配 + user_type=1 供应商 + status=0 启用 + 未软删, id 升序) */
    @Select("""
        select id from sys_user
        where username = #{account} and user_type = 1 and status = 0 and deleted = false
        order by id
        """)
    List<Long> portalAccountIds(@Param(SupplierConstants.PARAM_ACCOUNT) String account);

    /** 单账号 user_type + username (登录链路每请求走; 软删账号查不到 = null, 原 selectById 同口径) */
    @Select("select user_type as utype, username as uname from sys_user where id = #{uid} and deleted = false")
    AccountTypeRef accountTypeOf(Long uid);

    /** 该供应商的启用收件账号: 门户账号按编号约定 + 联系人绑定, 去重由 SQL UNION 完成 */
    @Select("""
        select u.id as uid from sys_user u
        where u.deleted = false and u.status = 0
        and ((u.user_type = 1 and u.username = #{account})
             or exists (select 1 from sup_contact c where c.user_id = u.id
                        and c.supplier_id = #{sid} and c.deleted = false))
        order by u.id
        """)
    List<Long> accountIdsBySupplier(@Param(SupplierConstants.PARAM_ACCOUNT) String account,
            @Param(SupplierConstants.PARAM_SID) Long sid);

    @Select("""
        select id as uid, username as uname from sys_user
        where user_type = 1 and deleted = false order by id
        """)
    List<PortalAccountRef> portalAccounts();

    @Select("""
        select user_id as uid, supplier_id as sid from sup_contact
        where user_id is not null and deleted = false order by id
        """)
    List<ContactRef> contacts();

    @Select("select id as sid, name as sname from sup_supplier where deleted = false")
    List<SupplierNameRef> suppliers();

    /**
     * sys_user id→nickname 全量映射, 供变更留痕 who 反查 (留痕只落 created_by, 显示名读侧还原)。
     * <b>含已删账号 —— 故意不带 deleted 过滤, 语义钉死</b>: 留痕是历史事实, 操作人删号后历史行仍须
     * 显示当年的名字; 补 deleted 过滤 = 历史留痕 who 静默变空 (勿「顺手修」)。
     */
    @Select("select id as uid, nickname as nick from sys_user")
    List<NickRef> nicknames();

    /** sys_user id→username 全量映射, 供变更单审批人账号反查 (reviewer_id 只落 id, 显示串读侧还原;
     *  与 {@link #nicknames} 同套路、同含已删账号) */
    @Select("select id as uid, username as acct from sys_user")
    List<AcctRef> accounts();

    /** 有效供应商收款账号索引 (仅内部商务审核跨供应商同卡提醒用, 禁下发供应商端) */
    record SharedAccountRef(Long sid, String sname, String acct) {
    }

    @Select("""
        select ba.supplier_id as sid, s.name as sname, ba.account_no_enc as acct
          from sup_bank_account ba
          join sup_supplier s on s.id = ba.supplier_id and s.deleted = false
         where ba.deleted = false
         order by ba.supplier_id, ba.id
        """)
    List<SharedAccountRef> activeBankAccounts();
}
