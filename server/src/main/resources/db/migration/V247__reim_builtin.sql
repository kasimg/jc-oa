-- =====================================================================
-- V247__reim_builtin.sql — 报销升级为内置型 + 关联项目放开必填 (2026-11-12 拍板;
--   同日撤案: 原挂靠项目方案 (占位客户 GK-001 + 挂靠项目 PMU-GK1 两段 INSERT) 改为
--   直接留空, 不插任何行 —— 留空单与「非项目费用」同口径: 实付归集落 F134 末行
--   「非项目支出」桶, 权责口径不计入项目成本; 回写侧 foldEngineCtrls 对缺 project
--   本就折 null, 零代码兜底):
--   * 报销行 (form_type=2100) 打预设标记 preset=TRUE + 名称统一为「报销」:
--     预设行在设计器里**不可删除** (APR-1101) —— 2100 背后挂着 ReimWritebackHandler 回写,
--     删掉这一行等于悄悄掐断报销业务链。码位不动, 控件清单与存量单据零迁移。
--   * 关联项目控件放开必填 (meta.project.required → false): 没有实际项目就留空。
--   幂等: 定向 UPDATE; jsonb_set create_missing=false —— 路径不存在 (设计器已重构
--   表单) 时原样返回不新建, 重放无变化行。
-- =====================================================================

-- ---------- 报销行: 升内置预设 + 项目控件放开必填 ----------
UPDATE hros_approval_custom_type
   SET name = '报销', preset = TRUE,
       ext = jsonb_set(ext, '{meta,project,required}', 'false'::jsonb, false),
       updated_at = now()
 WHERE form_type = 2100 AND deleted = FALSE;
