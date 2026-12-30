-- =====================================================================
-- V115__hros_rec_job_interview_seed.sql — 招聘深化第一刀演示种子 (人工测试/前端联调用)
--   1) 在招职位 x3: 一律挂 org 既有岗位 (V101 SEED-JOB-01/02/03), 证明「复用不重建」;
--      招聘中 2 + 停止招聘 1 (toggle 演示位)。
--   2) 候选人挂职位: 赵一→Java 开发工程师、李四→产品经理 (intent_position 文本列原样不动,
--      钱二/孙三留 NULL = 可空增量口径的活样本)。
--   3) 面试 x3: 钱二 (31 初筛通过) 一场待面 (时刻取「当下 + 3 天」→ 即将到来列表恒有演示行),
--      孙三 (40 面试中) 一场已完成 (40→50 跃迁过闸的现成样本), 李四 (53 已入职) 一场已完成。
--      时刻用 now() ± interval 动态落值〔自研定案: 静态日期会随演示日过期, 「今日/即将到来」
--      视图将永远空转〕; 引用 id 全走子查询 (同 V111 手法), 人名/手机均为假数据。
-- =====================================================================

INSERT INTO hros_rec_job (position_id, title, headcount, recruiting, duty_require, channel_ids) VALUES
    ((SELECT id FROM hros_position WHERE code = 'SEED-JOB-01' AND deleted = FALSE),
     'Java 开发工程师（急招）', 3, TRUE,
     '负责后端服务开发与维护；三年以上经验，熟悉 Spring Boot 与 PostgreSQL。',
     jsonb_build_array(
         (SELECT id::text FROM hros_rec_channel WHERE name = '官网投递' AND deleted = FALSE),
         (SELECT id::text FROM hros_rec_channel WHERE name = '内部推荐' AND deleted = FALSE))),
    ((SELECT id FROM hros_position WHERE code = 'SEED-JOB-02' AND deleted = FALSE),
     '测试工程师', 2, TRUE,
     '负责功能与回归测试；熟悉用例设计与自动化框架。',
     jsonb_build_array(
         (SELECT id::text FROM hros_rec_channel WHERE name = '猎头推荐' AND deleted = FALSE))),
    ((SELECT id FROM hros_position WHERE code = 'SEED-JOB-03' AND deleted = FALSE),
     '产品经理', 1, FALSE,
     '需求分析与产品设计（演示: 已停止招聘, 不可新挂候选人 REC-1055）。',
     '[]'::jsonb);

-- 候选人挂职位 (可空增量; 已有档位与文本列不动)
UPDATE hros_rec_candidate c SET position_id =
        (SELECT id FROM hros_position WHERE code = 'SEED-JOB-01' AND deleted = FALSE)
 WHERE c.deleted = FALSE AND c.name = '赵一';
UPDATE hros_rec_candidate c SET position_id =
        (SELECT id FROM hros_position WHERE code = 'SEED-JOB-03' AND deleted = FALSE)
 WHERE c.deleted = FALSE AND c.name = '李四';

-- 面试安排 (形式 1 现场 / 2 电话 / 3 视频; 状态 1 待面 / 2 完成)
INSERT INTO hros_rec_interview (candidate_id, interview_at, way, place, status, opinion, remark) VALUES
    ((SELECT id FROM hros_rec_candidate WHERE name = '钱二' AND deleted = FALSE),
     now() + interval '3 days', 1, '总部三楼会议室 A', 1, NULL, '演示: 内推初筛通过后约面'),
    ((SELECT id FROM hros_rec_candidate WHERE name = '孙三' AND deleted = FALSE),
     now() - interval '5 days', 3, '腾讯会议 888-123-456', 2,
     '沟通与项目经验扎实，建议进入录用评估', '演示: 猎头渠道视频面已完成'),
    ((SELECT id FROM hros_rec_candidate WHERE name = '李四' AND deleted = FALSE),
     now() - interval '20 days', 2, '电话联系 19900001004', 2,
     '产品思维清晰，已发录用意向', '演示: 入职前电话面已完成');
