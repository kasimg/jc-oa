// 考勤组补卡配置两键 (G11/D44; 自 attendance.ts 拆出防超 800 行巨文件闸):
// 组行回显空折 null、0 保留 (0 = 不限 / 0 = 仅当天); 弹窗输入空串 = 不传 (跟全局),
// 负数/非整数前端预拦 (后端 ATT-1103 同口径)。
// 2026-12-15 补卡时限刀: 天窗口空值语义从「不限制」改「跟全局 sys_config 默认 7」(值形态不变)。
export interface AttendancePatchCardConfig {
  /** 补卡每月次数上限 (空 = 跟全局参数, 0 = 不限) */
  patchCardMonthlyLimit: number | null
  /** 可补天数窗口 (空 = 跟全局补卡时限默认 7, 0 = 仅当天) */
  patchCardDays: number | null
}

/** 弹窗输入形态 (字符串或 number 输入框原值; 空 = 不传) */
export interface AttendancePatchCardInput {
  patchCardMonthlyLimit: string | number
  patchCardDays: string | number
}

/** 保存请求值 (undefined = 请求不带 → 后端落 NULL) */
interface AttendancePatchCardSaveValues {
  patchCardMonthlyLimit: number | undefined
  patchCardDays: number | undefined
}

/** 可空整数 (空/脏值折 null; 0 是有效语义值) */
function nullableInt(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

/** 组行归一: 空折 null, 0 保留 */
export function patchCardConfigOf(r: Record<string, unknown>): AttendancePatchCardConfig {
  return {
    patchCardMonthlyLimit: nullableInt(r.patchCardMonthlyLimit),
    patchCardDays: nullableInt(r.patchCardDays),
  }
}

/** 输入 → 请求值 (空串 = undefined; 负数/非整数 throw 人话) */
export function patchCardSaveValues(input: AttendancePatchCardInput): AttendancePatchCardSaveValues {
  return {
    patchCardMonthlyLimit: optionalCount(input.patchCardMonthlyLimit, '每月补卡次数'),
    patchCardDays: optionalCount(input.patchCardDays, '可补最近几天'),
  }
}

function optionalCount(raw: string | number | undefined, label: string): number | undefined {
  const s = String(raw ?? '').trim()
  if (!s) return undefined
  const n = Number(s)
  if (!Number.isInteger(n) || n < 0) throw new Error(`${label}须为不小于 0 的整数`)
  return n
}