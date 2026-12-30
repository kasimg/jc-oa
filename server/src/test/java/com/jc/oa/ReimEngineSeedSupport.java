package com.jc.oa;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 报销 (2100) 审批测试夹具单源: 项目桩 + 内置模板行 + 默认流程定义。八个审批型测试类
 * @BeforeEach 清 form_type >= 2000 两表, 会卷走迁移只跑一次建的行 —— 各测试类在 @BeforeEach
 * 调本基类幂等补缺 (照迁移原文, 形状随 V252 固化)。
 */
abstract class ReimEngineSeedSupport extends PersonnelApprovalTestSupport {

    protected static final String PROJECT_CODE = "REIM-ENG-P";
    protected static final String PROJECT_NAME = "引擎报销测试项目";

    /** 项目桩 (客户 + 项目, WHERE NOT EXISTS 幂等) */
    protected void ensureReimProjectStub() {
        jdbc.update("""
                insert into cus_customer (code, name, short_name, status, biz_owners, biz_owner)
                select 'REIM-ENG-C', '引擎报销测试客户', '引擎报销', 0,
                       jsonb_build_array('审批张三'), '审批张三'
                where not exists (select 1 from cus_customer where code = 'REIM-ENG-C')
                """);
        Long custId = jdbc.queryForObject("select id from cus_customer where code = 'REIM-ENG-C'",
                Long.class);
        jdbc.update("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners,
                    biz_owner, start_on, acceptance_stages, tags, members)
                select 'REIM-ENG-P', ?, 1, ?, jsonb_build_array('审批张三'),
                       jsonb_build_array('审批张三'), jsonb_build_array('审批张三'), '审批张三',
                       current_date, '["标注"]'::jsonb, '[]'::jsonb, '[]'::jsonb
                where not exists (select 1 from prj_project where code = 'REIM-ENG-P' and deleted = false)
                """, PROJECT_NAME, custId);
    }

    /** 2100 模板行 = V252 基准形状 + V382 费用归属月 (缺则建行, 有则原地对齐) */
    protected void ensureReimTemplateRow() {
        ensureTemplateRow(jdbc);
    }

    static void ensureTemplateRow(JdbcTemplate db) {
        db.update("""
                INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
                SELECT 2100, '报销', '报销组件: 通过后回写待付款入 /ap 池 (刀3 迁引擎)', TRUE, NULL, TRUE,
                  '%s'::jsonb
                WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type WHERE form_type = 2100 AND deleted = FALSE)
                """.formatted(REIM_EXT));
        db.update("UPDATE hros_approval_custom_type SET ext = ?::jsonb, preset = TRUE, name = '报销' "
                + "WHERE form_type = 2100 AND deleted = FALSE", REIM_EXT);
    }

    /** 2100 默认流程 (金额 ≤500 单节点 / >500 两节点序签) 幂等补缺 */
    protected void ensureReimFlowDefRow() {
        ensureFlowDefRow(jdbc);
    }

    static void ensureFlowDefRow(JdbcTemplate db) {
        db.update("""
                INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                                    dedup_mode, empty_node_mode, enabled)
                SELECT 2100, '报销默认审批-按金额分支',
                  jsonb_build_array(
                    jsonb_build_object(
                      'kind', 'branch',
                      'branches', jsonb_build_array(
                        jsonb_build_object(
                          'name', '500及以内-初审',
                          'priority', 1,
                          'conditions', jsonb_build_array(jsonb_build_object(
                            'dim', 'amount', 'op', 5, 'values', '[]'::jsonb, 'value', 500)),
                          'nodes', jsonb_build_array(jsonb_build_object(
                            'kind', 'approver', 'mode', 'sequence', 'source', 'members',
                            'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                                         WHERE u.username = 'seed_apr01'))))),
                      'defaultNodes', jsonb_build_array(
                        jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
                          'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                                       WHERE u.username = 'seed_apr01')),
                        jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
                          'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                                       WHERE u.username = 'seed_apr02'))))
                  ),
                  1, 1, TRUE
                WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 2100 AND deleted = FALSE)
                """);
    }

    /** V252 基准形状 ext (与迁移字面量同形; 明细五列由 ApprovalCtrlPropsValidatorPresetTest 钉) */
    private static final String REIM_EXT = """
            {"controls":["dictPick","text","project","text#2","lines"],
             "meta":{
               "dictPick":{"name":"报销类型","dictType":"expense_flow_type","required":true},
               "text":{"name":"报销事由","required":false},
               "project":{"name":"关联项目","required":false},
               "text#2":{"name":"费用归属月","required":false,"hint":"yyyy-MM（留空默认取发生时间所在月份）"},
               "lines":{"name":"报销明细","required":true,"children":[
                 {"t":"dictPick","name":"费用类型","dictType":"expense_type","required":true},
                 {"t":"date","name":"发生时间","required":true},
                 {"t":"amount","name":"费用金额","required":true},
                 {"t":"textarea","name":"费用说明","required":false},
                 {"t":"attach","name":"","required":true}]}}}""";
}
