-- =====================================================================
-- V111__hros_recruitment_seed.sql — 招聘演示种子 (前端联调 / 人工测试用)
--   1) 演示渠道 x3: 官网投递 / 内部推荐 / 猎头推荐 (sort 10/20/30; 颜色列一期不做)。
--   2) 演示候选人 x4: 覆盖漏斗档位 30/31/40/53 各一 (赵一 待初筛、钱二 初筛通过、
--      孙三 面试中、李四 已入职), 手机一律 199 虚号, 人名为假名。
--   3) 流转留痕: 每人一条建档行 (from NULL → 30), 已流转者补逐级轨迹行,
--      与「读详情含流转轨迹 / 漏斗计数」演示动线直接可跑。
--   引用 id 全走子查询 (同 V103/V105/V109 手法); 无真实数据。
-- =====================================================================

INSERT INTO hros_rec_channel (name, enabled, sort_order) VALUES
    ('官网投递', TRUE, 10),
    ('内部推荐', TRUE, 20),
    ('猎头推荐', TRUE, 30);

INSERT INTO hros_rec_candidate (name, mobile, intent_position, channel_id, status, remark, apply_date) VALUES
    ('赵一', '19900001001', '后端开发工程师',
     (SELECT id FROM hros_rec_channel WHERE name = '官网投递' AND deleted = FALSE),
     30, '演示: 官网新投递, 待初筛', DATE '2026-10-18'),
    ('钱二', '19900001002', '前端开发工程师',
     (SELECT id FROM hros_rec_channel WHERE name = '内部推荐' AND deleted = FALSE),
     31, '演示: 内推初筛通过', DATE '2026-10-16'),
    ('孙三', '19900001003', 'HRBP',
     (SELECT id FROM hros_rec_channel WHERE name = '猎头推荐' AND deleted = FALSE),
     40, '演示: 猎头渠道面试中', DATE '2026-10-12'),
    ('李四', '19900001004', '产品经理',
     (SELECT id FROM hros_rec_channel WHERE name = '官网投递' AND deleted = FALSE),
     53, '演示: 已入职留档 (转员工联动后置)', DATE '2026-09-28');

-- 建档登记行 (from NULL → 30, 每人一行)
INSERT INTO hros_rec_stage_log (candidate_id, from_status, to_status, remark)
SELECT c.id, NULL, 30, '演示: 建档登记'
  FROM hros_rec_candidate c
 WHERE c.deleted = FALSE AND c.name IN ('赵一', '钱二', '孙三', '李四');

-- 已流转者轨迹行 (30→31: 钱二/孙三/李四; 31→40 与 40→50 与 50→53: 孙三止于 40, 李四走满全链)
INSERT INTO hros_rec_stage_log (candidate_id, from_status, to_status, remark)
SELECT c.id, 30, 31, '演示: 初筛通过'
  FROM hros_rec_candidate c
 WHERE c.deleted = FALSE AND c.name IN ('钱二', '孙三', '李四');

INSERT INTO hros_rec_stage_log (candidate_id, from_status, to_status, remark)
SELECT c.id, 31, 40, '演示: 进入面试'
  FROM hros_rec_candidate c
 WHERE c.deleted = FALSE AND c.name IN ('孙三', '李四');

INSERT INTO hros_rec_stage_log (candidate_id, from_status, to_status, remark)
SELECT c.id, 40, 50, '演示: 面试通过录用'
  FROM hros_rec_candidate c
 WHERE c.deleted = FALSE AND c.name = '李四';

INSERT INTO hros_rec_stage_log (candidate_id, from_status, to_status, remark)
SELECT c.id, 50, 53, '演示: 已入职'
  FROM hros_rec_candidate c
 WHERE c.deleted = FALSE AND c.name = '李四';
