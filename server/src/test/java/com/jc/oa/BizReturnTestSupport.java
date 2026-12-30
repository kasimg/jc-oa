package com.jc.oa;

/** 商务退回测试夹具: 多供应商唯一手机号桩 (SettleTestSupport.insertSup 手机号写死, 一例多供应商会撞唯一键)。 */
abstract class BizReturnTestSupport extends SettleChainSupport {

    protected long insertBizSup(long id, String name, String mainContact) {
        String phone = String.format("139%08d", id);
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement, agreement_no, agreement_signed_on,
                    person_id_type, person_id_no, person_id_expiry,
                    status, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01',
                    10, 6, true, true, ?, DATE '2025-01-01', '身份证', '110000000000000000',
                    DATE '2030-01-01', 0, now())
                """, id, name, "HT-" + id);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 1, true, now())
                """, id, id, mainContact, phone);
        jdbc.update("""
                insert into sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc,
                    account_name, is_default, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, '工商银行桩分行', '0000', ?, ?, true, now())
                """, id, id, "4402****" + id, name);
        grantPortalAccount(id, name);
        return id;
    }
}
