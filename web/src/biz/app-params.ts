// 业务参数纯规则 (2026-11 配置化刀立; 2026-11-07 web api 分层刀把状态与 IO 迁 data/appParams —— biz 不发请求、
// 不揣状态, 本模块只留键白名单与 /config 行解析口径)。后端 application.yml 是唯一事实源, 白名单键经
// GET /api/config 以 param.* 前缀下发 (ConfigService.snapshot 合并, 键名 SystemConstants.PARAM_*)。

/** 白名单键 (去 param. 前缀; 与后端 SystemConstants.PARAM_* 一一对应; 新增键先过后端 FrontendProps 安全口径) */
export type AppParamKey =
  | 'upload.personnelMaxFileMb'
  | 'approval.attachMaxFiles'
  | 'approval.chainMaxSize'
  | 'report.maxReceivers'
  | 'report.maxAttachments'
  | 'task.maxAssignees'

/** /config 的 rows 里 param.* 键 → 去前缀的覆写值 (非正数/非数忽略 —— 脏值不覆盖兜底) */
export function parseAppParams(rows: Record<string, unknown> | null | undefined): Partial<Record<AppParamKey, number>> {
  const out: Partial<Record<AppParamKey, number>> = {}
  if (!rows) return out
  for (const [k, v] of Object.entries(rows)) {
    if (!k.startsWith('param.')) continue
    const n = Number(v)
    if (Number.isFinite(n) && n > 0) out[k.slice(6) as AppParamKey] = n
  }
  return out
}
