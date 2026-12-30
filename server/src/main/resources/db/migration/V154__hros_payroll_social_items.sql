-- =====================================================================
-- V154__hros_payroll_social_items.sql — 薪酬「月度算薪升级」刀 (全量复刻刀5/10)
--   本刀无新表: 引擎翻案全部长在既有表上 (档案/考勤规则/方案/企业设置/停薪 V150~V152)。
--   种子补两条系统扣项: 社保个人缴纳 / 公积金个人缴纳 (企业设置 is_auto_sync_social 开时,
--   生成计薪单按 hros_soc_record 员工×月 personal_amount 预填; 模板未引用则不出列)。
--   引擎翻案清单 (payroll.md §6-8 未做清单对账销账):
--   ① 生成取数接薪资档案版本 (enable_date ≤ 计薪期, 转正调薪三档: 转正月按后/按前/分段);
--   ② 考勤折算接 hros_sal_att_rule (扣款基数三档×百分比 + 单次扣额 + 请假扣减两档,
--      仅不带薪假种口径经审批请假单×假种字典 has_salary 投影; 企业设置 auto_sync_attendance 关 = 扣 0);
--   ③ 津补贴/计时方案生成预填 (岗位匹配固定月额 / 时薪×月计薪工时);
--   ④ 停薪名单 stopped=TRUE 者不生成计薪单;
--   ⑤ 正算/反算/混合: 全月在职反算 (足额), 入离职当月正算 (出勤天数÷应出勤天数 折算);
--   ⑥ 同模板同月防重沿用 uk (员工×月), 跨组重复生成由 SAL-1040 员工粒度拒 —— 原站
--      「该模板本月已核算」词面在 SAL-1040 提示语中承载。
--   V119 种子的「社保个人缴纳/公积金个人缴纳」两条系统项目由本刀补播 (is_system=TRUE 禁删)。
-- =====================================================================

INSERT INTO hros_sal_item (name, category, is_system, include_gross, taxable, include_net, include_cost, sort_order)
VALUES
    ('社保个人缴纳',   2, TRUE, TRUE, FALSE, TRUE,  FALSE, 35),
    ('公积金个人缴纳', 2, TRUE, TRUE, FALSE, TRUE,  FALSE, 36);
