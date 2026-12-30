-- V49 (HK1, 流程钩子计划 2026-10-16): flow_def 增业务钩子配置列
--   hooks JSONB 顶层列, 形状 [{event:'approved'|'rejected', bean:'<springBeanName>'}]
--   随 def 版本化 append-only (保存即新版本行, 实例按 def_version 快照取自己那一版);
--   引擎在 approve 走完 / reject 两时机同事务调用 (HookInvoker, 接口即白名单 FlowHook),
--   钩子抛错 = 审批操作整体回滚 (业务副作用与审批原子绑定)。
--   划界: 存量四域写死链不迁; 节点级钩子 / sla / notify 消费不做 (见 docs/归档/任务计划-流程钩子-2026-10-16.md)。

ALTER TABLE flow_def ADD COLUMN hooks JSONB NOT NULL DEFAULT '[]';
COMMENT ON COLUMN flow_def.hooks IS '业务钩子 [{event:approved|rejected, bean:springBeanName}]; 随版本快照, 执行器 HookInvoker 白名单只认 FlowHook 实现';
