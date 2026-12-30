-- V11: customer 校正 (t1.1, 对齐 app/customers.js)
--   cus_customer.short_name 汇总简称 (app: short, 非必填, 空→name, 开票汇总匹配)
--   cus_customer_invoice.tax_no 纳税人识别号 (app 开票行字段, 行内非必填)
ALTER TABLE cus_customer ADD COLUMN short_name varchar(128);
UPDATE cus_customer SET short_name = name WHERE short_name IS NULL;

ALTER TABLE cus_customer_invoice ADD COLUMN tax_no varchar(64);
