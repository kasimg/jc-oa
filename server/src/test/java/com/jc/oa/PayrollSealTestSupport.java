package com.jc.oa;

import java.util.Map;

/**
 * 整组封账计薪夹具 (V292 第二刀; PayrollEngineTestSupport 父类 = 封账/快照/直落建单独立保 Checkstyle 300 行线):
 * 计薪计算前置 = 考勤组×月封账行 + 封账名单快照; 「生成」端线下线后测试夹具按原 seed 路径直落当月计薪单
 * (列 = 模板启用项目快照), 再由 calculate 补建缺单并重做。窗口固定 2026-10。
 */
abstract class PayrollSealTestSupport extends PersonnelFlowTestSupport {

    protected static final int YEAR = 2026;
    protected static final int MONTH = 10;

    /** 封账行 + 在册名单快照 + 当月计薪单直落 (原「生成」建单路径; 快照 = 该组在册成员) */
    protected void seedSealedMonth(long configGroupId) {
        refreshSnapshot(configGroupId);
        Long groupMonthId = groupMonthIdOf(configGroupId);
        jdbc.update("""
                insert into hros_sal_monthly (employee_id, stat_year, stat_month, group_id, template_id, status,
                    item_values, taxable_amount, gross_amount, tax_amount, net_amount)
                select gm.employee_id, ?, ?, ?, s.template_id, 1, cols.item_values, 0, 0, 0, 0
                from hros_att_group_month_member gm
                join hros_sal_group s on s.id = ?
                cross join lateral (
                    select coalesce(jsonb_agg(jsonb_build_object('itemId', i.id, 'itemName', i.name,
                        'valueKind', coalesce(i.value_kind, 1), 'amount', 0) order by e.ord), '[]'::jsonb)
                        as item_values
                    from hros_sal_template t
                    cross join lateral jsonb_array_elements_text(t.item_ids) with ordinality as e(raw, ord)
                    join hros_sal_item i on i.id = e.raw::bigint and i.deleted = false and i.enabled = true
                    where t.id = s.template_id
                ) cols
                where gm.group_month_id = ? and gm.deleted = false
                  and not exists (
                      select 1 from hros_sal_monthly x
                      where x.employee_id = gm.employee_id and x.stat_year = ? and x.stat_month = ?
                        and x.deleted = false)
                """, YEAR, MONTH, configGroupId, configGroupId, groupMonthId, YEAR, MONTH);
    }

    /** 封账行 upsert + 在册名单快照重建 (不直落计薪单; 给「快照补建」用例单独刷新名单用) */
    protected void refreshSnapshot(long configGroupId) {
        Long attGroupId = jdbc.queryForObject("select att_group_id from hros_sal_group where id = ?",
                Long.class, configGroupId);
        jdbc.update("""
                insert into hros_att_group_month (group_id, stat_year, stat_month, sealed, sealed_at)
                select ?, ?, ?, true, now() - interval '1 minute'
                where not exists (
                    select 1 from hros_att_group_month gm
                    where gm.group_id = ? and gm.stat_year = ? and gm.stat_month = ? and gm.deleted = false)
                """, attGroupId, YEAR, MONTH, attGroupId, YEAR, MONTH);
        jdbc.update("""
                update hros_att_group_month set sealed = true,
                    sealed_at = now() - interval '1 minute', updated_at = now()
                where group_id = ? and stat_year = ? and stat_month = ? and deleted = false
                """, attGroupId, YEAR, MONTH);
        Long groupMonthId = jdbc.queryForObject("""
                select id from hros_att_group_month
                where group_id = ? and stat_year = ? and stat_month = ? and deleted = false
                """, Long.class, attGroupId, YEAR, MONTH);
        jdbc.update("delete from hros_att_group_month_member where group_month_id = ?", groupMonthId);
        jdbc.update("""
                insert into hros_att_group_month_member (group_month_id, employee_id)
                select ?, m.employee_id
                from hros_att_group_member m
                join hros_employee e on e.id = m.employee_id and e.deleted = false
                where m.group_id = ? and m.deleted = false
                  and (e.work_status <> 4 or exists (
                      select 1 from hros_employee_leave l
                      where l.employee_id = m.employee_id and l.deleted = false
                        and l.confirm_status = 1 and l.leave_date >= make_date(?, ?, 1)))
                order by m.id
                """, groupMonthId, attGroupId, YEAR, MONTH);
    }

    /** 配置行 → 该月封账行 id (refreshSnapshot 后必有) */
    private Long groupMonthIdOf(long configGroupId) {
        Long attGroupId = jdbc.queryForObject("select att_group_id from hros_sal_group where id = ?",
                Long.class, configGroupId);
        return jdbc.queryForObject("""
                select id from hros_att_group_month
                where group_id = ? and stat_year = ? and stat_month = ? and deleted = false
                """, Long.class, attGroupId, YEAR, MONTH);
    }

    /** 封账夹具 + 计算, 返回计算响应 (原 generateAndCalculate: 生成端线下线, 建单直落) */
    protected String generateAndCalculate(long groupId) {
        seedSealedMonth(groupId);
        return post("/api/payroll/monthly/calculate", period(groupId));
    }

    protected static Map<String, Object> period(long groupId) {
        return Map.of("groupId", String.valueOf(groupId), "year", YEAR, "month", MONTH);
    }
}