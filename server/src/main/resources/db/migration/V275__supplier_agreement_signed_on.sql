-- =====================================================================
-- V275__supplier_agreement_signed_on.sql — 供应商档案「框架协议签署日期」
--   * agreement_signed_on: 框架协议签署日期 (可空; 写侧非未来校验, 空串=清空落 NULL)
--   * uk_sup_supplier_agreement_no: 框架协议号跨供应商唯一 (空白/逻辑删不占位;
--     照 uk_sup_supplier_person_id 的 partial unique index 口径)
-- =====================================================================

alter table sup_supplier add column agreement_signed_on date;
comment on column sup_supplier.agreement_signed_on is '框架协议签署日期';

-- 存量空白归一 (与写侧 trim/blankToNull 同口径): 纯空白 → NULL, 余者去首尾空白;
-- 归一后若出现重复号, 下面的唯一索引会 fail-closed, 需人工清理后再迁移 (方案 §2.4)
update sup_supplier set agreement_no = NULL
    where agreement_no is not null and btrim(agreement_no) = '';
update sup_supplier set agreement_no = btrim(agreement_no)
    where agreement_no is not null and agreement_no <> btrim(agreement_no);

create unique index uk_sup_supplier_agreement_no on sup_supplier (agreement_no)
    where agreement_no is not null and btrim(agreement_no) <> '' and deleted = false;