-- V20: V19 补遗 — short_loan 缺逻辑删列 + 对公账户占位种子 (余额/明细由管理维护)
ALTER TABLE short_loan ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;

INSERT INTO bank_account (payer, bank, short_name, balance) VALUES
    ('镇江嘉创', '招商银行', '镇江-招行基本户', 0),
    ('毕节嘉创', '工商银行', '毕节-工行基本户', 0),
    ('马鞍山',   '中国银行', '马斯-中行基本户', 0);
