-- ADR 0027 (工单 08): 收缩退役角色级数据行范围配置
-- 运行时读链、写闸与身份解析已彻底停止消费 sys_role.data_scope，改由显式页签权限点与服务端筛选裁行。
-- 为兼容历史测试夹具与种子脚本 INSERT 语句，保留列定义 (DEFAULT 5 NOT NULL)，仅标注废弃注释。
COMMENT ON COLUMN sys_role.data_scope IS '已退役（ADR 0027）：不再参与运行时数据行范围鉴权，仅保留兼容历史写入';
