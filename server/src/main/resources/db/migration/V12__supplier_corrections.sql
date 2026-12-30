-- V12: supplier 校正 (t1.2, 对齐 app/assets/js/pages/suppliers.js + supplier-detail.js)
--   补 app 表单缺列:
--     headcount            人数 (表单输入 + 列表列, app: people)
--     agreement_no         框架协议号/合同号 (可选, app: agreementNo, 结算链回写来源)
--     credit_report_expiry 信用报告到期日 (必填 date, app: creditExp, BR-SUP-17 材料)
--   删 app 表单没有的列 (办公地址 4 列, 仅 db/02 遗留; 表单字段以 app 为验收基准):
--     office_country / office_province / office_city / office_address
ALTER TABLE sup_supplier ADD COLUMN headcount INT NOT NULL DEFAULT 0;
ALTER TABLE sup_supplier ADD COLUMN agreement_no VARCHAR(64);
ALTER TABLE sup_supplier ADD COLUMN credit_report_expiry DATE;

ALTER TABLE sup_supplier DROP COLUMN office_country;
ALTER TABLE sup_supplier DROP COLUMN office_province;
ALTER TABLE sup_supplier DROP COLUMN office_city;
ALTER TABLE sup_supplier DROP COLUMN office_address;
