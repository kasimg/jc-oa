package com.jc.oa.settle.mapper;

import com.jc.oa.settle.SettleConstants;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 结算域跨域只读反查 (sup_supplier / sup_contact / sup_bank_account / settle_payer /
 * exp_node / sys_field_data, 禁写主档; 别名短字母照 ArProjectMapper 惯例)。
 */
@Mapper
public interface SettleRefMapper {

    /** 供应商投影行 (create 写侧状态+材料两闸共用; status 供 STL-0021, teamType+材料四日期列供
     *  STL-0022 判定 —— 证件有效期企业取 legalIdExpiry/个人取 personIdExpiry, 判定侧二选一) */
    record SupRef(Long sid, String sname, Integer status, Integer teamType, LocalDate licenseExpiry,
            LocalDate legalIdExpiry, LocalDate personIdExpiry, LocalDate creditReportExpiry) {
    }

    /** 供应商显示名窄投影 (读侧 B6 Q-C 名快照: 行级只认 id+名, 不带闸列 —— 构造映射按列对位,
     *  窄 SQL 配肥 record 会映射失败, 故拆行) */
    record SupNameRef(Long sid, String sname) {
    }

    /** 账号投影行 */
    record AcctRef(Long uid, String u) {
    }

    /** 启用账号 id + 昵称 (商务负责人通知按显示名反查账号) */
    record UserNameRef(Long uid, String uname) {
    }

    /** 收款账户快照行 (sup_bank_account 一对多全四要素) */
    record DefAcct(Long aid, String bank, String branchNo, String acct, String holder, Long sid) {
    }

    /** 按供应商编号字面定位 (create 写侧状态+材料两闸; 查无返回 null → STL-0005) */
    @Select("""
        select id as sid, name as sname, status, team_type, license_expiry, legal_id_expiry,
        person_id_expiry, credit_report_expiry from sup_supplier
        where id = #{id} and deleted = false limit 1
        """)
    SupRef supplierById(@Param(SettleConstants.ID) Long id);

    /** 门户成单前锁供应商主档行 (与停用/改收款账户串行; 查无/软删返回 null) */
    @Select("select id from sup_supplier where id = #{id} and deleted = false for update")
    Long lockSupplier(@Param(SettleConstants.ID) Long id);

    /** 供应商 main 联系人名 (契约 A4 例外: 门户 who 校验; 悬空档案返回 null → 校验拒绝) */
    @Select("""
        select name from sup_contact where supplier_id = #{sid} and is_main = true
        and deleted = false order by id limit 1
        """)
    String mainContactName(@Param(SettleConstants.SID) Long sid);

    /** 供应商名单查 (催办牵连供应商/演示文件名; 悬空档案返回 null → 调用方兜底编号) */
    @Select("select name from sup_supplier where id = #{id} and deleted = false limit 1")
    String supplierNameById(@Param(SettleConstants.ID) Long id);

    /** 结算单 Word 文档所需供应商投影 (乙方三行): 主对接人电话按
     *  「主对接人(contact_role=1) → main → 首条」取, 与前端 billContact 同判据; 悬空档案 → null */
    record DocSupRef(Long sid, String sname, String addr, String phone) {
    }

    /** 供应商文档字段 (软删行不进) */
    @Select("""
        select s.id as sid, s.name as sname, s.register_address as addr,
        (select c.phone from sup_contact c where c.supplier_id = s.id and c.deleted = false
         order by case when c.contact_role = 1 then 0 else 1 end,
         case when c.is_main then 0 else 1 end, c.id limit 1) as phone
        from sup_supplier s where s.id = #{id} and s.deleted = false limit 1
        """)
    DocSupRef docSupplierById(@Param(SettleConstants.ID) Long id);

    /** 全量供应商显示名投影 (B6, Q-C 跨域显示铁律: settleApplies/settleBills 行内 supplierName
     *  服务端解析进行, 前端禁拉供应商主档拼显示); 软删行不进, 悬空 id → 行字段空串 (B5 同律) */
    @Select("select id as sid, name as sname from sup_supplier where deleted = false")
    List<SupNameRef> supplierNames();

    /** 账号 id→登录名全量索引 (审批账号展示: steps[].acct / logs[].acct / genAcct;
     *  量级小一次装载, 供应商名快照同款只读反查。不判启用也不判删除 —— 已停用的账号
     */
    @Select("select id as uid, username as u from sys_user where deleted = false")
    List<AcctRef> accountIndex();

    /** 已开通门户账号的供应商 id (结算申请行 supAccount 判据: 能登录门户的只有 s00xx 约定账号,
     *  {@code SupplierMapping.parseAccount} 反解同一约定; 停用/软删不算开号) */
    @Select("""
        select distinct cast(substring(u.username from 2) as bigint) as sid from sys_user u
        where u.user_type = 1 and u.status = 0 and u.deleted = false
        and u.username ~ '^s[0-9]{4}$'
        """)
    List<Long> supplierIdsWithAccount();

    /** 启用账号 id + 昵称全量索引 (通知受众: 项目商务负责人名单 → 账号 id; 停用/已删不进) */
    @Select("select id as uid, nickname as uname from sys_user where status = 0 and deleted = false order by id")
    List<UserNameRef> activeUserNames();

    /** 单个账号的登录名 (结算单生成人逐行反查用; 已删账号返回 null → 调用方归 "") */
    @Select("select username from sys_user where id = #{id} and deleted = false limit 1")
    String usernameById(@Param(SettleConstants.ID) Long id);

    /** 打款公司按短名定位 (settle_payer; 读侧不反查, 写侧 payer_id 落库用) */
    @Select("""
        select id as pid from settle_payer where name = #{name}
        and enabled = true and deleted = false limit 1
        """)
    Long payerIdByName(@Param(SettleConstants.NAME) String name);

    /** 字典 payer 行窄投影 (did = 字典行 id → 惰性登记行的 code 尾缀; label = dict_label 短名; ext = ext_json 原文) */
    record PayerDictRef(Long did, String label, String ext) {
    }

    /** 字典 payer 行按短名定位 (sys_dict_data 单表只读投影, 禁写 —— 打款公司唯一维护入口是字典,
     *  settle_payer 由 SettlePayerWriteService 惰性登记; 查无返回 null → STL-0036) */
    @Select("""
        select id as did, dict_label as label, ext_json::text as ext from sys_dict_data
        where dict_type = #{dictType} and dict_label = #{name}
        and status = 0 and deleted = false
        order by id limit 1
        """)
    PayerDictRef payerDictByName(@Param(SettleConstants.DICT_TYPE) String dictType,
            @Param(SettleConstants.NAME) String name);

    /** 支出分类按编码定位 (markPaid 落 cost_node_id E2-4; 查无返回 null → 挂点置空) */
    @Select("select id as nid from exp_node where code = #{code} limit 1")
    Long expNodeIdByCode(@Param(SettleConstants.CODE) String code);

    /** 支出分类编码反查 (读侧 costNode 直出 E2-4; 悬空 id → "") */
    @Select("select code from exp_node where id = #{id} limit 1")
    String expNodeCodeById(@Param(SettleConstants.ID) Long id);

    /** 结算单→挂申请单号数组 (读侧 applies; 按 id 定序 = 并入顺序) */
    @Select("""
        select sa.code as acode from settle_bill_apply sba
        join settle_apply sa on sa.id = sba.apply_id
        where sba.bill_id = #{billId} order by sba.id
        """)
    List<String> billApplyCodes(@Param(SettleConstants.BILL_ID) Long billId);

    /** 按供应商+账户主键精确查收款账户 (bill-generate 按组所选) */
    @Select("""
        select id as aid, bank_name as bank, branch_no as branchNo,
               account_no_enc as acct, account_name as holder, supplier_id as sid
        from sup_bank_account
        where supplier_id = #{sid} and id = #{id} and deleted = false limit 1
        """)
    DefAcct accountById(@Param(SettleConstants.SID) Long sid, @Param(SettleConstants.ID) Long id);

    /** 按供应商+账号精确查收款账户 (bill-generate 兼容字面 / 旧单快照回补) */
    @Select("""
        select id as aid, bank_name as bank, branch_no as branchNo,
               account_no_enc as acct, account_name as holder, supplier_id as sid
        from sup_bank_account
        where supplier_id = #{sid} and account_no_enc = #{acct} and deleted = false limit 1
        """)
    DefAcct accountByAcct(@Param(SettleConstants.SID) Long sid, @Param(SettleConstants.ACCT) String acct);

    /** 全量生效供应商收款账户 (结算单读侧历史旧单缺 holder/bankNo 快照时回查补显) */
    @Select("""
        select id as aid, bank_name as bank, branch_no as branchNo,
               account_no_enc as acct, account_name as holder, supplier_id as sid
        from sup_bank_account
        where deleted = false
        order by id
        """)
    List<DefAcct> allSupplierAccounts();

    /** 载体行 (bid + data JSONB 文本, service 解析) */
    record CarrierRef(Long bid, String data) {
    }

    /** 全量装载 (读聚合跑批; 行数 = 有 stage 的明细行数, 量级小) */
    @Select("""
        select biz_id as bid, data::text as data from sys_field_data
        where biz_object = 'settle_apply_line' and deleted = false
        """)
    List<CarrierRef> loadAll();
}
