-- App 打卡 (定位判定 + 拍照人脸比对) —— 与考勤引擎物理隔离的两张表。
-- 记录表 append-only (不 UPDATE/DELETE): 拒绝也落行, 坐标与照片本身就是证据。
-- 照片/缩略图存相对路径 (FileStore 形状 checkin/yyyyMM/<hex>_<name>.jpg), 本仓无文件主键表。
CREATE TABLE hros_checkin_record (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT       NOT NULL,
    checkin_type    SMALLINT     NOT NULL,   -- 1上班 / 2下班
    checkin_time    TIMESTAMPTZ  NOT NULL,   -- 服务端时钟 (客户端时间只入 signals 留证)
    work_date       DATE         NOT NULL,   -- 东八区归属日
    card_point_id   BIGINT,                  -- 最近打卡点 (hros_att_card_point.id)
    distance_m      INT,                     -- 与最近打卡点直线距离 (米)
    lat             NUMERIC(10,6),           -- 客户端上报 (原坐标系)
    lng             NUMERIC(10,6),
    accuracy_m      NUMERIC(8,2),
    coord_type      VARCHAR(16),             -- gcj02 / wgs84
    loc_source      VARCHAR(16),             -- gps / wifi / cell / network
    loc_time        TIMESTAMPTZ,             -- 客户端定位时刻 (原样留证)
    device_id       VARCHAR(128),
    ip              VARCHAR(64),
    time_skew_sec   INT,                     -- 客户端与服务端时间偏差
    signals         JSONB        NOT NULL,   -- 客户端上报原文 (全量信号快照)
    result          SMALLINT     NOT NULL,   -- 1通过 / 2可疑 / 3拒绝
    reasons         JSONB,                   -- 命中原因码数组 (CheckinReasonEnum.code)
    photo_path      VARCHAR(300),            -- 原图相对路径 (保 EXIF)
    thumb_path      VARCHAR(300),            -- 缩略图相对路径
    face_similarity NUMERIC(5,4),            -- 0.0000~1.0000 (腾讯云 Score/100)
    face_pass       BOOLEAN,                 -- 未配置比对 = NULL (不参与判定)
    created_by      BIGINT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_hros_checkin_record_emp_date ON hros_checkin_record (employee_id, work_date);
CREATE INDEX idx_hros_checkin_record_point_time ON hros_checkin_record (card_point_id, checkin_time);
COMMENT ON TABLE hros_checkin_record IS 'App 打卡记录 (append-only, 判定结果+信号快照+照片路径)';

CREATE TABLE hros_checkin_face (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT       NOT NULL,
    file_path   VARCHAR(300) NOT NULL,       -- 人脸底片相对路径
    created_by  BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_checkin_face_emp ON hros_checkin_face (employee_id) WHERE deleted = FALSE;
COMMENT ON TABLE hros_checkin_face IS '员工人脸底片 (一名员工一张在用底片; 换底片 = 软删旧行+插新行)';

-- 打卡点一条 (经纬度取高德/腾讯拾取器口径 = GCJ02; 真机采点后由管理端点校正半径)
INSERT INTO hros_att_card_point (name, address_name, card_range_m, longitude, latitude)
SELECT '公司总部', '待真机采点校正', 200, 119.505296, 32.213621
 WHERE NOT EXISTS (SELECT 1 FROM hros_att_card_point WHERE name = '公司总部' AND deleted = FALSE);

-- 自助打卡点 checkin.punch.self: 双轨 (sysadmin.role 载体 + sys_menu 树), 照 V112/V157 纪律。
-- 预览与打卡共用本点; 与 attendance.punch.self 互不包含 (本点只落 checkin 域记录)。
UPDATE sys_field_data SET data =
  '{"base":"employee","points":["menu:approval","approval.form.apply","approval.form.review","attendance.punch.self","checkin.punch.self","menu:my-attendance","menu:my-requests","attendance.confirm.self","menu:my-payslip","payroll.slip.self"]}'::jsonb
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff');

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, 'App 打卡', 2, 'checkin.punch.self', 11 FROM sys_menu m WHERE m.perms = 'menu:my-attendance';

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'approval_staff'
   AND m.perms = 'checkin.punch.self';
