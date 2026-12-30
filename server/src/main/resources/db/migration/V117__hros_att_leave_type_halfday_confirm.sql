-- =====================================================================
-- V117__hros_att_leave_type_halfday_confirm.sql — 考勤收口刀「假种落地 + 半天粒度 + 月度确认」
--   本刀三块全为〔自研定案〕(形态参照 recon/specs/attendance.md §2.8/§2.9, 未取证处自研并回填):
--
--   ① 假种列落地 (approval 域写侧最小改动, 差异登记 attendance.md 回填)
--     hros_approval_form.leave_type SMALLINT 可空 —— 请假单归属假种 (码值 1年假/2调休假/3事假/4病假,
--     与 hros_leave_balance.leave_type 同一值域; 单源枚举在 attendance 域 AttendanceLeaveTypeEnum,
--     approval 侧只存数值码不 import 该枚举, 避免域间耦合)。存量假单恒 null → 余额派生「无假种回退 FIFO」
--     口径不变; 有假种则按假种精确归因。CHECK 对可空列: NULL 天然满足, 只约束非空取值。
--
--   ② 半天粒度 (请假起止半日化)
--     hros_approval_form.start_slot / end_slot SMALLINT 可空 (1=上午/2=下午, ApprovalLeaveSlotEnum) ——
--     day 日期 + slot 半日枚举的自研形态 (任务钦定「day+slot」)。旧整天载荷 = 两列皆 null = 全天:
--       · start_slot null 或 1(上午): 起始日自上午起覆盖 → 整天; 2(下午): 起始日仅下午 → 半天。
--       · end_slot null 或 2(下午): 结束日至下午止覆盖 → 整天; 1(上午): 结束日仅上午 → 半天。
--     日结冲抵口径〔自研定案: 冲抵档不变, 加半天标记列〕: hros_att_daily 新增 leave_portion
--     SMALLINT (1=整天/2=半天) —— 请假日 status 仍记 6(LEAVE), 半天日不拆状态档, 只多挂一个
--     半天标记; 边界半日落 leave_portion=2, 其余整日落 1。月报 leave_days 聚合据此出小数:
--     半天 = 0.5 天, 全天 = 1.0 天, 故 hros_att_monthly.leave_days 列宽由 INT 改 NUMERIC(4,1)。
--
--   ③ 月度考勤确认 (月闭环自研简化, 原站 attendance_confirm 单据域族 §2.9 后置)
--     hros_att_monthly 加确认状态列〔自研定案选型: 落列而非独立 hros_att_confirm 表 —— monthly 已是
--     「员工×自然月」唯一行, 确认是该行的状态属性; 原站独立确认单(批量 generate/send/evidence 族)
--     是「一次确认覆盖多人多表的单据」语义, 本刀只做单人自研简化, 单列最省且无第二条写路径。〕:
--       confirm_status SMALLINT (0=未确认/1=已确认), confirmed_by BIGINT 可空 (确认人 sys_user id:
--       员工自助或管理端), confirmed_at TIMESTAMPTZ 可空。已确认月重算显式拒 (ATT-1043, 防事后翻案);
--       取消确认限管理端 (attendance.monthly.cancel 点)。
--     权限播种 (双轨, 照 V112 样板): 员工自助确认点 attendance.confirm.self 授 approval_staff;
--       管理端确认/取消点 attendance.monthly.confirm / .cancel 走 admin 基线 (PointGate admin 恒通, 无需播种)。
--   口径: 逻辑删表唯一位一律 partial unique WHERE deleted = FALSE (对齐 V100/V102/V104/V108/V113)。
-- =====================================================================

-- ① 假种列 (approval 请假单归属假种; 存量 null 回退 FIFO)
ALTER TABLE hros_approval_form
    ADD COLUMN leave_type SMALLINT CHECK (leave_type IN (1, 2, 3, 4));
COMMENT ON COLUMN hros_approval_form.leave_type IS
    '请假单假种 (1年假/2调休假/3事假/4病假, 值域同 hros_leave_balance; 可空=未归因, 余额派生回退 FIFO〔自研定案〕)';

-- ② 半日起止 (请假单起止半日化; 两列皆 null = 全天, 兼容旧载荷)
ALTER TABLE hros_approval_form
    ADD COLUMN start_slot SMALLINT CHECK (start_slot IN (1, 2)),
    ADD COLUMN end_slot   SMALLINT CHECK (end_slot IN (1, 2));
COMMENT ON COLUMN hros_approval_form.start_slot IS '起始日半天档 (1=上午/2=下午; null=全天); 2 → 起始日记半天';
COMMENT ON COLUMN hros_approval_form.end_slot IS '结束日半天档 (1=上午/2=下午; null=全天); 1 → 结束日记半天';

-- ② 日结半天标记 (请假日冲抵档不变, 多挂半天列)
ALTER TABLE hros_att_daily
    ADD COLUMN leave_portion SMALLINT NOT NULL DEFAULT 1 CHECK (leave_portion IN (1, 2));
COMMENT ON COLUMN hros_att_daily.leave_portion IS '请假冲抵粒度 (1=整天/2=半天; 仅 status=6 有意义, 半天边界日落 2〔自研定案〕)';

-- ② 月报请假天数出小数 (半天聚合 → NUMERIC)
ALTER TABLE hros_att_monthly
    ALTER COLUMN leave_days TYPE NUMERIC(4, 1) USING leave_days::numeric;
COMMENT ON COLUMN hros_att_monthly.leave_days IS '请假天数 (半天=0.5, 全天=1.0; 由 hros_att_daily status=6 按 leave_portion 聚合〔自研定案〕)';

-- ③ 月度确认状态列 (员工/管理端确认后该月重算拒改)
ALTER TABLE hros_att_monthly
    ADD COLUMN confirm_status SMALLINT NOT NULL DEFAULT 0 CHECK (confirm_status IN (0, 1)),
    ADD COLUMN confirmed_by   BIGINT,
    ADD COLUMN confirmed_at   TIMESTAMPTZ;
COMMENT ON COLUMN hros_att_monthly.confirm_status IS '月度考勤确认 (0=未确认/1=已确认; 已确认月重算显式拒 ATT-1043)';
COMMENT ON COLUMN hros_att_monthly.confirmed_by IS '确认人 sys_user id (员工自助口=本人 / 管理端=操作人; 未确认为 null)';
COMMENT ON COLUMN hros_att_monthly.confirmed_at IS '确认时刻 (服务端时钟单点; 未确认为 null)';

-- ③ 员工自助确认点权限播种 (双轨: 载体行 + sys_menu + sys_role_menu, 照 V112)
UPDATE sys_field_data SET data =
  '{"base":"employee","points":["menu:approval","approval.form.apply","approval.form.review","attendance.punch.self","menu:my-attendance","menu:my-requests","attendance.confirm.self"]}'::jsonb
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff');

-- sys_menu.id 是 GENERATED ALWAYS AS IDENTITY, 但早期种子 (V4/V106/招聘刀) 用 OVERRIDING SYSTEM VALUE
-- 显式塞了高段 id (现 max=1231), identity 序列却滞留在 150 → 直接隐式 INSERT 会撞 id=150 (字典管理)。
-- 播种前把序列对齐到当前 max (setval 后 nextval = max+1), 消除历史显式 id 造成的序列漂移〔自研定案〕。
SELECT setval('sys_menu_id_seq', (SELECT max(id) FROM sys_menu));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, '自助确认月考勤', 2, 'attendance.confirm.self', 11 FROM sys_menu m WHERE m.perms = 'menu:my-attendance';

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'approval_staff'
   AND m.perms = 'attendance.confirm.self';
