-- =====================================================================
-- V33__permission_and_project_personnel.sql — 甲方需求线批 1 (Schema批准 2026-09-29批1)
--
-- 本文件是 U03 / U04 / U05 三行**共用**的单个 migration (协议 PROMPT.md【schema 批准台账】),
-- 先开工的行建号、后两行只 append 自己的段落。批 1 批准范围四项, 不得夹带:
--   ① prj_project 加 pms / biz_owners / biz_owner / assistants 四列      (U04, 已落 段①)
--   ② cus_customer 加 biz_owners / biz_owner 两列                       (U05, 已落 段②)
--   ③ 数据值段: 存量项目 biz_owners 回填 (U04, 已落 段③-1) + role 3 points 补
--      act:project.price (U03, 已落 段③-2)
--   ④ 定向消息零迁移 (U02 已确认 V6 receiver_id 本就每人一行, 本文件无相关 DDL)
--
-- ⚠ 追加段落的后果 (下一行开工必读): dev 库一旦落过 V33, flyway_schema_history 里那行的
--   checksum 就固定了; 之后往本文件 append 新段会让「文件 checksum ≠ 库里记录的 checksum」,
--   Spring Boot 缺省 validate-on-migrate=true → 8083 首启直接拒启。复位办法:
--     delete from flyway_schema_history where version = '33';
--   然后重启 8083 让整文件重放 —— 因此**本文件每一段都必须写成幂等** (判重 UPDATE /
--   ADD COLUMN IF NOT EXISTS / ON CONFLICT DO NOTHING), 现有段已照此办理。
--
-- 幂等纪律另一半: seed 管新库 (db/seed/auth.sql 同批改点集), 本文件管既有 dev 库,
--   两者不同步即视为未完成 (PROMPT.md【权限闸口】L1)。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 段 ③-2 (U03 / L1) · 项目负责人补「维护计价配置」权限点
--
-- 甲方口头需求③ / 0925-01#1「目前维护计价区间的功能无法配置权限」的根因是**数据不是代码**:
-- permission-policy.json 的 /api/project/range-save、/range-del、/pricing-save 三端点
-- 要点 project.price 且 bases=["admin"], pm 基线≠admin 就落到点判定;
-- 而 seed 里 role 3「项目负责人」的点集有 act:project.party/qty/daily/stages/status.accept
-- 独缺 act:project.price (role 1/2/6/7/8 都有) —— 于是 pm 调这三个写端点恒 403 AUTH-403,
-- 前端表现为「计价区间维护按钮点了就红一行无权访问」。
--
-- 只补这一枚点, 不碰 base / money / scope: 补的是缺的那一格, 不是给 pm 换一档权限。
-- 判重条件用 @> 包含 (不依赖 points 数组里已存在该元素), 重放安全。
-- ---------------------------------------------------------------------
UPDATE sys_field_data d
    SET data = jsonb_set(
            d.data,
            '{points}',
            COALESCE(d.data -> 'points', '[]'::jsonb) || '["act:project.price"]'::jsonb)
   FROM sys_role r
  WHERE d.biz_object = 'sysadmin.role'
    AND d.biz_id = r.id
    AND r.role_key = 'pm'
    AND d.data IS NOT NULL
    AND NOT d.deleted
    AND NOT COALESCE(d.data -> 'points', '[]'::jsonb) @> '["act:project.price"]'::jsonb;

-- ---------------------------------------------------------------------
-- 段 ② (U05 / 批1 第 2 项连带) · cus_customer 落「商务负责人」两列
--
-- 甲方 0924-01#1~#3 把客户的「对接人 / 联系电话」整条链下线, 换成**商务负责人** (可多位);
-- 前端侧 (F66) 早就在发/收 bizOwners, 库里却没有落点 —— 真库链一刷新就丢, 也无从做
-- U06 的必填与 U07 的「商务审批只认项目的商务负责人」行级资格 (后者的项目侧回填正读这一列)。
--
-- 落库形态 = 逗号串, 与本仓 cus_customer.industry 多选同型 (写入 join、读出 split 成数组),
-- 不借原站的 JSON 文档行 (原站 bizOwners 存 cus_customer.data JSON、没有关系列, 本仓该表是
-- 关系表 —— 依 2026-09-29 裁「加字段优先跟原站」的前提是原站有可照抄的列, 此处没有,
-- 故仍走批1 已批准的两列)。biz_owner 单值是**给老读者的兼容格** (结算发起人、看板按负责人
-- 分组认的是单值), 保存时恒由 biz_owners[0] 回写, 不由前端说了算。
--
-- 幂等: ADD COLUMN IF NOT EXISTS 可反复重放 (本文件 checksum 变了要删
-- flyway_schema_history 里 version='33' 那行让整文件重跑, 见文件头)。
-- NOT NULL DEFAULT '' 与写侧「可空文本一律落 "" 不落 null」同口径, 存量行不 UPDATE ——
-- 新列对老行就是「一位商务都没指定」, 由 U07 的拦截文案兜, 不猜人。
-- ---------------------------------------------------------------------
ALTER TABLE cus_customer ADD COLUMN IF NOT EXISTS biz_owners VARCHAR(500) NOT NULL DEFAULT '';
ALTER TABLE cus_customer ADD COLUMN IF NOT EXISTS biz_owner  VARCHAR(100) NOT NULL DEFAULT '';
COMMENT ON COLUMN cus_customer.biz_owners IS
    '商务负责人显示名清单，逗号串（0924-01 / V33 段②；读侧 split 成 bizOwners[]）';
COMMENT ON COLUMN cus_customer.biz_owner IS
    '商务负责人首位单值（老读者兼容格，保存时由 biz_owners[0] 回写，不接受客户端指定）';

-- ---------------------------------------------------------------------
-- 段 ① (U04 / 批1 第 1 项) · prj_project 落「三组多人」四列
--
-- 甲方 0924-01#10/#11「项目负责人多选必填至少一位」「商务负责人逻辑同项目负责人、只能从
-- 对应客户的商务负责人里选」+ 0925-01#2「项目助理」—— 前端侧 (F68/F69/F70) 早就在发/收
-- pms / bizOwners / bizOwner / assistants, 库里却没有落点: 真库链一刷新就丢, U06 的必填强校验
-- 与 U07 的「结算申请商务审批只认项目的商务负责人」都无从挂起。
--
-- 落库形态 = JSONB 显示名数组, 与本表 members (V31:107) 同型先例 (原站把这三组存进
-- prj_project.data 的 JSON 文档行、没有关系列可照抄, 本表是关系表 —— 依批1 已批准的四列)。
-- biz_owner 单值是**给老读者的兼容格** (结算发起人、看板按负责人分组认的是单值),
-- 保存时恒由 biz_owners[0] 回写; pm 列 (V13) 是它的同型前辈, 本轮不动其形状、只改为恒由
-- pms[0] 回写 (口径见段③-1 注释与 docs/api-contracts/projects.md §2)。
--
-- 幂等: ADD COLUMN IF NOT EXISTS 可反复重放; NOT NULL DEFAULT '[]' / '' 让存量行不必 UPDATE
-- 就有确定形状 —— 读侧 (前端 nameList 语义) 遇到空数组自动回落单值 pm / biz_owner,
-- 于是 0921 老行「只有一个拼接串 pm」的形态照样读得出人。
-- ---------------------------------------------------------------------
ALTER TABLE prj_project ADD COLUMN IF NOT EXISTS pms        JSONB NOT NULL DEFAULT '[]';
ALTER TABLE prj_project ADD COLUMN IF NOT EXISTS biz_owners JSONB NOT NULL DEFAULT '[]';
ALTER TABLE prj_project ADD COLUMN IF NOT EXISTS biz_owner  VARCHAR(100) NOT NULL DEFAULT '';
ALTER TABLE prj_project ADD COLUMN IF NOT EXISTS assistants JSONB NOT NULL DEFAULT '[]';
COMMENT ON COLUMN prj_project.pms IS
    '项目负责人显示名数组（0924-01 / V33 段①；第一位回写 pm 单值兼容老读者，判定走 projPms 语义）';
COMMENT ON COLUMN prj_project.biz_owners IS
    '项目商务负责人显示名数组（0924-01 / V33 段①；候选=所属客户 biz_owners 的子集；第一位回写 biz_owner，U07 的商务审批行级资格读这一列）';
COMMENT ON COLUMN prj_project.biz_owner IS
    '商务负责人首位单值（老读者兼容格，保存时由 biz_owners[0] 回写，不接受客户端指定）';
COMMENT ON COLUMN prj_project.assistants IS
    '项目助理显示名数组（0925-01 第 2 条 / V33 段①；服务端 mine 数据范围多认这一名单，读链与写闸同一谓词）';

-- ---------------------------------------------------------------------
-- 段 ③-1 (U04 / 批1 第 3 项) · 存量项目的商务负责人从所属客户回填
--
-- 批1 第 3 项原话「存量项目 biz_owners 从所属客户 biz_owners[0] 自动回填，补不出的留空数组
-- 由 U07 拦截提示、**不猜人**」。读的就是段② 那两列（客户侧逗号串，取首位）。
--
-- 只填「biz_owners 仍是默认空数组」的行 ⇒ 幂等（重放不会把后来人工清空的名单再灌回去,
-- 前提是清空发生在本段跑过之后；dev 库整文件重放属复位语义, 复位本来就重灌 seed, 同一口径）。
-- 首位取空（客户只有分隔符之类的脏值）也留给拦截文案, 不写 [''] 这种「有名单但没人」。
-- pms / assistants **不回填**: 存量只有 pm 一个拼接串（如「沈枭雄白慧娟」）, 拆成两个人是猜,
-- 助理名单库里从来没有过 —— 读侧 nameList 回落 pm 单值即可, 与本段「不猜人」同一条理由。
-- biz_owner 与 biz_owners 同批灌同一个首位, 保持「单值 = 数组首位」这条不变量在存量行上成立。
-- ---------------------------------------------------------------------
UPDATE prj_project p
   SET biz_owners = jsonb_build_array(btrim(split_part(c.biz_owners, ',', 1))),
       biz_owner  = btrim(split_part(c.biz_owners, ',', 1))
  FROM cus_customer c
 WHERE p.customer_id = c.id
   AND NOT p.deleted
   AND NOT c.deleted
   AND p.biz_owners = '[]'::jsonb
   AND btrim(split_part(COALESCE(c.biz_owners, ''), ',', 1)) <> '';
