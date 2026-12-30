-- =====================================================================
-- V214__org_position_dept_attach.sql — 组织岗位按图挂部门 (2026-11-04 拍板)
--
--   组织架构图 = 唯一真值 (任务计划《任务计划-组织岗位挂图-2026-11-04》):
--   部门树 hros_department 14 节点已与图一致, 本迁移只动岗位面。
--     * 软删 7 个图外岗位 (5 演示岗 SEED-JOB-01..05 + 总经办 ROLE-POST-01
--       + 待定 IMP-POST-001), 按名字或编号双口径匹配 (改名行靠编号兜住);
--       在岗员工岗位引用置空 (21 人, 档案保留), 连清其角色映射。
--     * 现存 24 个图内岗位回填 department_id (多部门同名岗的现存行归
--       「在职员工最多部门」, 平票取图中靠前者)。
--     * 同名多部门拆行: 补建 39 行 (ROLE-POST-26..64), 每行最小字段 + 启用。
--     * 未挂映射的在岗岗位补同名角色映射 (V191 口径原样, 多岗同名角色
--       不触 uk_sys_post_role_post); 载体面不动 (sys_role_menu 未变, V213 已同步)。
--     * 员工按档案部门归行: 同名岗位在其部门存在专属行时改挂过去
--       (归不进的留原行, 如基地运营部本部的 1 名运营主管)。
--     * 汇报边 46 条按图写入 hros_position_relation (马鞍山/肇庆无运营主管,
--       基地负责人直管运营组长), 快照文本按边表回拼。
--     * on_duty_count 改现算收口 (V100 预告的「员工模块接入后改现算」)。
--   全程按名字对齐、幂等可重跑; 生产漂移行 (手工录入了同名岗) 只会多挂
--   不会报错, 差异收工报告列出。不建外键, 沿用全库软引用口径。
-- =====================================================================

-- ---------- 1) 现存行回填主部门 (23 行; 运营总监已挂项目部不在列) ----------
WITH attach(name, dept_name) AS (VALUES
    ('总账会计',     '财务部'),
    ('现金会计',     '财务部'),
    ('财务专员',     '财务部'),
    ('IT总监',       '技术部'),
    ('IT经理',       '技术部'),
    ('IT工程师',     '技术部'),
    ('项目总监',     '项目部'),
    ('项目经理',     '项目部'),
    ('项目助理',     '项目部'),
    ('人力资源总监', '人事部'),
    ('HRM',          '人事部'),
    ('HR',           '人事部'),
    ('商务总监',     '商务部'),
    ('商务经理',     '商务部'),
    ('商务助理',     '商务部'),
    ('采购经理',     '采购部'),
    ('采购专员',     '采购部'),
    ('基地负责人',   '毕节子公司'),
    ('运营主管',     '镇江保密区'),
    ('运营组长',     '毕节子公司'),
    ('培训师',       '镇江保密区'),
    ('质检员',       '镇江保密区'),
    ('标注员',       '镇江保密区')
)
UPDATE hros_position p
   SET department_id = d.id,
       updated_at    = now()
  FROM attach a
  JOIN (SELECT name, min(id) AS id FROM hros_department WHERE deleted = FALSE GROUP BY name) d
    ON d.name = a.dept_name
 WHERE p.name = a.name
   AND p.deleted = FALSE
   AND p.department_id IS NULL;

-- ---------- 2) 同名多部门拆行: 补建 39 行 (缺则建, 部门缺失则跳过) ----------
WITH pair(name, dept_name, number) AS (VALUES
    ('项目经理',     '常州子公司',   'ROLE-POST-26'),
    ('项目助理',     '常州子公司',   'ROLE-POST-27'),
    ('人力资源总监', '常州子公司',   'ROLE-POST-28'),
    ('人力资源总监', '毕节子公司',   'ROLE-POST-29'),
    ('人力资源总监', '金华子公司',   'ROLE-POST-30'),
    ('HRM',          '常州子公司',   'ROLE-POST-31'),
    ('HRM',          '毕节子公司',   'ROLE-POST-32'),
    ('HRM',          '金华子公司',   'ROLE-POST-33'),
    ('HR',           '常州子公司',   'ROLE-POST-34'),
    ('HR',           '毕节子公司',   'ROLE-POST-35'),
    ('HR',           '金华子公司',   'ROLE-POST-36'),
    ('基地负责人',   '镇江保密区',   'ROLE-POST-37'),
    ('基地负责人',   '常州子公司',   'ROLE-POST-38'),
    ('基地负责人',   '金华子公司',   'ROLE-POST-39'),
    ('基地负责人',   '马鞍山子公司', 'ROLE-POST-40'),
    ('基地负责人',   '肇庆基地',     'ROLE-POST-41'),
    ('运营主管',     '常州子公司',   'ROLE-POST-42'),
    ('运营主管',     '毕节子公司',   'ROLE-POST-43'),
    ('运营主管',     '金华子公司',   'ROLE-POST-44'),
    ('运营组长',     '镇江保密区',   'ROLE-POST-45'),
    ('运营组长',     '常州子公司',   'ROLE-POST-46'),
    ('运营组长',     '金华子公司',   'ROLE-POST-47'),
    ('运营组长',     '马鞍山子公司', 'ROLE-POST-48'),
    ('运营组长',     '肇庆基地',     'ROLE-POST-49'),
    ('培训师',       '常州子公司',   'ROLE-POST-50'),
    ('培训师',       '毕节子公司',   'ROLE-POST-51'),
    ('培训师',       '金华子公司',   'ROLE-POST-52'),
    ('培训师',       '马鞍山子公司', 'ROLE-POST-53'),
    ('培训师',       '肇庆基地',     'ROLE-POST-54'),
    ('质检员',       '常州子公司',   'ROLE-POST-55'),
    ('质检员',       '毕节子公司',   'ROLE-POST-56'),
    ('质检员',       '金华子公司',   'ROLE-POST-57'),
    ('质检员',       '马鞍山子公司', 'ROLE-POST-58'),
    ('质检员',       '肇庆基地',     'ROLE-POST-59'),
    ('标注员',       '常州子公司',   'ROLE-POST-60'),
    ('标注员',       '毕节子公司',   'ROLE-POST-61'),
    ('标注员',       '金华子公司',   'ROLE-POST-62'),
    ('标注员',       '马鞍山子公司', 'ROLE-POST-63'),
    ('标注员',       '肇庆基地',     'ROLE-POST-64')
)
INSERT INTO hros_position (name, job_title_number, status, open_date, department_id)
SELECT v.name, v.number, 1, CURRENT_DATE, d.id
  FROM pair v
  JOIN (SELECT name, min(id) AS id FROM hros_department WHERE deleted = FALSE GROUP BY name) d
    ON d.name = v.dept_name
 WHERE NOT EXISTS (
        SELECT 1 FROM hros_position p
         WHERE p.name = v.name AND p.department_id = d.id AND p.deleted = FALSE);

-- ---------- 3) 图外岗位的在岗员工: 岗位引用置空 (名字或编号命中, 档案保留) ----------
UPDATE hros_employee e
   SET position_id = NULL,
       updated_at  = now()
 WHERE e.deleted = FALSE
   AND e.position_id IN (
        SELECT p.id FROM hros_position p
         WHERE p.deleted = FALSE
           AND (p.name IN ('Java开发工程师', '测试工程师', '产品经理', '商务专员',
                           '行政主管', '总经办', '待定')
             OR p.job_title_number IN ('SEED-JOB-01', 'SEED-JOB-02', 'SEED-JOB-03',
                                       'SEED-JOB-04', 'SEED-JOB-05', 'ROLE-POST-01',
                                       'IMP-POST-001')));

-- ---------- 4) 图外岗位: 摘汇报边 → 软删 → 连清角色映射 ----------
UPDATE hros_position_relation r
   SET deleted = TRUE,
       updated_at = now()
 WHERE r.deleted = FALSE
   AND (r.job_title_id IN (SELECT p.id FROM hros_position p
                            WHERE p.deleted = FALSE
                              AND (p.name IN ('Java开发工程师', '测试工程师', '产品经理', '商务专员',
                                              '行政主管', '总经办', '待定')
                                OR p.job_title_number IN ('SEED-JOB-01', 'SEED-JOB-02', 'SEED-JOB-03',
                                                          'SEED-JOB-04', 'SEED-JOB-05', 'ROLE-POST-01',
                                                          'IMP-POST-001')))
     OR r.parent_job_title_id IN (SELECT p.id FROM hros_position p
                            WHERE p.deleted = FALSE
                              AND (p.name IN ('Java开发工程师', '测试工程师', '产品经理', '商务专员',
                                              '行政主管', '总经办', '待定')
                                OR p.job_title_number IN ('SEED-JOB-01', 'SEED-JOB-02', 'SEED-JOB-03',
                                                          'SEED-JOB-04', 'SEED-JOB-05', 'ROLE-POST-01',
                                                          'IMP-POST-001'))));

UPDATE hros_position p
   SET deleted = TRUE,
       updated_at = now()
 WHERE p.deleted = FALSE
   AND (p.name IN ('Java开发工程师', '测试工程师', '产品经理', '商务专员',
                   '行政主管', '总经办', '待定')
     OR p.job_title_number IN ('SEED-JOB-01', 'SEED-JOB-02', 'SEED-JOB-03',
                               'SEED-JOB-04', 'SEED-JOB-05', 'ROLE-POST-01',
                               'IMP-POST-001'));

UPDATE sys_post_role pr
   SET deleted = TRUE,
       updated_at = now()
 WHERE pr.deleted = FALSE
   AND pr.post_id IN (SELECT p.id FROM hros_position p
                       WHERE p.deleted = TRUE
                         AND (p.name IN ('Java开发工程师', '测试工程师', '产品经理', '商务专员',
                                         '行政主管', '总经办', '待定')
                           OR p.job_title_number IN ('SEED-JOB-01', 'SEED-JOB-02', 'SEED-JOB-03',
                                                     'SEED-JOB-04', 'SEED-JOB-05', 'ROLE-POST-01',
                                                     'IMP-POST-001')));

-- ---------- 5) 未挂映射的在岗岗位补同名角色映射 (V191 口径原样) ----------
INSERT INTO sys_post_role (post_id, role_id)
SELECT p.id, r.id
  FROM hros_position p
  JOIN sys_role r ON r.name = p.name AND r.deleted = FALSE
                 AND r.is_preset = FALSE AND r.status = 0
 WHERE p.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM sys_post_role x
                    WHERE x.post_id = p.id AND x.deleted = FALSE);

-- ---------- 6) 员工按档案部门归行 (同名岗在其部门有专属行时改挂) ----------
UPDATE hros_employee e
   SET position_id = (
        SELECT min(t.id) FROM hros_position t
         WHERE t.name = c.name AND t.deleted = FALSE AND t.department_id = e.department_id),
       updated_at = now()
  FROM hros_position c
 WHERE e.position_id = c.id
   AND c.deleted = FALSE
   AND e.department_id IS NOT NULL
   AND EXISTS (SELECT 1 FROM hros_position t
                WHERE t.name = c.name AND t.deleted = FALSE
                  AND t.department_id = e.department_id AND t.id <> c.id);

-- ---------- 7) 汇报边 46 条按图写入 (缺行则静默跳过该边, 幂等) ----------
WITH edge(child_name, child_dept, parent_name, parent_dept) AS (VALUES
    -- 总部职能链
    ('现金会计',   '财务部',   '总账会计',   '财务部'),
    ('财务专员',   '财务部',   '现金会计',   '财务部'),
    ('IT经理',     '技术部',   'IT总监',     '技术部'),
    ('IT工程师',   '技术部',   'IT经理',     '技术部'),
    ('项目经理',   '项目部',   '项目总监',   '项目部'),
    ('项目助理',   '项目部',   '项目经理',   '项目部'),
    ('HRM',        '人事部',   '人力资源总监', '人事部'),
    ('HR',         '人事部',   'HRM',        '人事部'),
    ('商务经理',   '商务部',   '商务总监',   '商务部'),
    ('商务助理',   '商务部',   '商务经理',   '商务部'),
    ('采购专员',   '采购部',   '采购经理',   '采购部'),
    -- 镇江保密区
    ('运营主管',   '镇江保密区', '基地负责人', '镇江保密区'),
    ('运营组长',   '镇江保密区', '运营主管',   '镇江保密区'),
    ('培训师',     '镇江保密区', '运营组长',   '镇江保密区'),
    ('质检员',     '镇江保密区', '培训师',     '镇江保密区'),
    ('标注员',     '镇江保密区', '培训师',     '镇江保密区'),
    -- 常州子公司
    ('项目助理',   '常州子公司', '项目经理',     '常州子公司'),
    ('HRM',        '常州子公司', '人力资源总监', '常州子公司'),
    ('HR',         '常州子公司', 'HRM',          '常州子公司'),
    ('运营主管',   '常州子公司', '基地负责人',   '常州子公司'),
    ('运营组长',   '常州子公司', '运营主管',     '常州子公司'),
    ('培训师',     '常州子公司', '运营组长',     '常州子公司'),
    ('质检员',     '常州子公司', '培训师',       '常州子公司'),
    ('标注员',     '常州子公司', '培训师',       '常州子公司'),
    -- 毕节子公司
    ('HRM',        '毕节子公司', '人力资源总监', '毕节子公司'),
    ('HR',         '毕节子公司', 'HRM',          '毕节子公司'),
    ('运营主管',   '毕节子公司', '基地负责人',   '毕节子公司'),
    ('运营组长',   '毕节子公司', '运营主管',     '毕节子公司'),
    ('培训师',     '毕节子公司', '运营组长',     '毕节子公司'),
    ('质检员',     '毕节子公司', '培训师',       '毕节子公司'),
    ('标注员',     '毕节子公司', '培训师',       '毕节子公司'),
    -- 金华子公司
    ('HRM',        '金华子公司', '人力资源总监', '金华子公司'),
    ('HR',         '金华子公司', 'HRM',          '金华子公司'),
    ('运营主管',   '金华子公司', '基地负责人',   '金华子公司'),
    ('运营组长',   '金华子公司', '运营主管',     '金华子公司'),
    ('培训师',     '金华子公司', '运营组长',     '金华子公司'),
    ('质检员',     '金华子公司', '培训师',       '金华子公司'),
    ('标注员',     '金华子公司', '培训师',       '金华子公司'),
    -- 马鞍山子公司 (无运营主管, 基地负责人直管)
    ('运营组长',   '马鞍山子公司', '基地负责人', '马鞍山子公司'),
    ('培训师',     '马鞍山子公司', '运营组长',   '马鞍山子公司'),
    ('质检员',     '马鞍山子公司', '培训师',     '马鞍山子公司'),
    ('标注员',     '马鞍山子公司', '培训师',     '马鞍山子公司'),
    -- 肇庆基地 (无运营主管, 基地负责人直管)
    ('运营组长',   '肇庆基地', '基地负责人', '肇庆基地'),
    ('培训师',     '肇庆基地', '运营组长',   '肇庆基地'),
    ('质检员',     '肇庆基地', '培训师',     '肇庆基地'),
    ('标注员',     '肇庆基地', '培训师',     '肇庆基地')
)
INSERT INTO hros_position_relation (job_title_id, parent_job_title_id)
SELECT c.id, pt.id
  FROM edge e
  JOIN (SELECT name, min(id) AS id FROM hros_department WHERE deleted = FALSE GROUP BY name) cd
    ON cd.name = e.child_dept
  JOIN (SELECT name, min(id) AS id FROM hros_department WHERE deleted = FALSE GROUP BY name) pd
    ON pd.name = e.parent_dept
  JOIN hros_position c ON c.name = e.child_name AND c.deleted = FALSE AND c.department_id = cd.id
  JOIN hros_position pt ON pt.name = e.parent_name AND pt.deleted = FALSE AND pt.department_id = pd.id
 WHERE NOT EXISTS (SELECT 1 FROM hros_position_relation x
                    WHERE x.job_title_id = c.id AND x.parent_job_title_id = pt.id
                      AND x.deleted = FALSE);

-- ---------- 8) 汇报快照文本按边表回拼 (OrgPositionRelationWriteService 同逗号拼法) ----------
UPDATE hros_position p
   SET parent_job_title_text   = COALESCE((SELECT string_agg(pp.name, ',' ORDER BY pp.id)
                                             FROM hros_position_relation r
                                             JOIN hros_position pp ON pp.id = r.parent_job_title_id
                                            WHERE r.job_title_id = p.id AND r.deleted = FALSE), ''),
       children_job_title_text = COALESCE((SELECT string_agg(cc.name, ',' ORDER BY cc.id)
                                             FROM hros_position_relation r
                                             JOIN hros_position cc ON cc.id = r.job_title_id
                                            WHERE r.parent_job_title_id = p.id AND r.deleted = FALSE), ''),
       updated_at = now()
 WHERE p.deleted = FALSE;

-- ---------- 9) on_duty_count 现算收口 (V100: 员工模块接入后改现算; 已离职除外) ----------
UPDATE hros_position p
   SET on_duty_count = (SELECT count(*) FROM hros_employee e
                         WHERE e.position_id = p.id AND e.deleted = FALSE AND e.work_status <> 4),
       updated_at = now()
 WHERE p.deleted = FALSE;
