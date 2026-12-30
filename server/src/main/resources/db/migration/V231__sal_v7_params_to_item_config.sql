-- =====================================================================
-- V231__sal_v7_params_to_item_config.sql — B 刀配置下沉 (薪酬项目模型计划 §四, 行为不变):
--   v7 三参数从企业设置列下沉为各项目 calc_config (R4 参数随项目走):
--   * 现值拷贝: 企业设置单行 (min id, 与写侧 upsert 同口径) 三现值 jsonb 浅合并进
--     同名同类型项目的 calc_config —— 系统项目「加班补助/病假扣除/工龄工资」与各自建
--     同名类型项目; COALESCE 保既有绑定 (dayWageBaseItemIds 等) 不覆盖。
--     按名定位口径 = 设计档拍板; 改过名的同类项目取引擎缺省 (30/0.4/50, PayrollV7Constants)。
--   * 引擎侧同步改读 context.configOf(本项目) (B 刀同提交), 缺省回落常量。
--   * hros_sal_company_settings DROP 五列: 三参数 + seniority_enabled/work_years_enabled
--     两死列 (V150 开关, 引擎自 V229 起不消费 —— 模板挂了工龄工资项 = 要算)。
--   口径: 只搬数据 + 删列; hros_sal_item 结构不动 (calc_config V230 已建, JSONB 免迁移列)。
-- =====================================================================

UPDATE hros_sal_item i
   SET calc_config = COALESCE(i.calc_config, '{}'::jsonb)
       || jsonb_build_object('otHourlyWage', s.ot_hourly_wage)
  FROM hros_sal_company_settings s
 WHERE s.id = (SELECT min(id) FROM hros_sal_company_settings)
   AND i.deleted = FALSE AND i.value_kind = 8 AND i.name = '加班补助';

UPDATE hros_sal_item i
   SET calc_config = COALESCE(i.calc_config, '{}'::jsonb)
       || jsonb_build_object('sickPercent', s.sick_leave_percent)
  FROM hros_sal_company_settings s
 WHERE s.id = (SELECT min(id) FROM hros_sal_company_settings)
   AND i.deleted = FALSE AND i.value_kind = 6 AND i.name = '病假扣除';

UPDATE hros_sal_item i
   SET calc_config = COALESCE(i.calc_config, '{}'::jsonb)
       || jsonb_build_object('seniorityPerYear', s.seniority_pay_per_year)
  FROM hros_sal_company_settings s
 WHERE s.id = (SELECT min(id) FROM hros_sal_company_settings)
   AND i.deleted = FALSE AND i.value_kind = 4 AND i.name = '工龄工资';

ALTER TABLE hros_sal_company_settings
    DROP COLUMN ot_hourly_wage,
    DROP COLUMN sick_leave_percent,
    DROP COLUMN seniority_pay_per_year,
    DROP COLUMN seniority_enabled,
    DROP COLUMN work_years_enabled;
