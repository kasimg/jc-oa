// 审批详情时长展示纯函数单源（计划档 3.4；逐点镜像 web data/approval.ts 同名函数）：
// 详情只消费服务端 ext 算好的实际时长，不再读 duration_hours 折算列（流程分支「时长」维仍用列值，不动）。
// 旧单缺键不炸：公出/出差/加班无 durationMinutes = 「—」；请假缺键兜既有 durationHours 文案。

/** 申请单 ext 新键 · 服务端算好的实际分钟数（公出/出差/加班/请假；镜像 web APPROVAL_EXT_DURATION_MINUTES） */
export const APPROVAL_EXT_DURATION_MINUTES = "durationMinutes";
/** 申请单 ext 新键 · 按天请假日历天数（镜像 web APPROVAL_EXT_DURATION_DAYS） */
export const APPROVAL_EXT_DURATION_DAYS = "durationDays";

/** 请假类型码（镜像 web LEAVE_FORM_TYPE） */
const LEAVE_FORM_TYPE = 9;
/** 公出/出差/加班类型码（镜像 web OUTING/TRIP/OVERTIME_FORM_TYPE） */
const OUTING_FORM_TYPE = 10;
const TRIP_FORM_TYPE = 11;
const OVERTIME_FORM_TYPE = 12;

/** ext 正数键 → 数值（无 ext/无键/非正/非数 = null） */
function extPositiveNumberOf(ext: string | null | undefined, key: string): number | null {
  if (!ext) return null;
  let parsed: unknown;
  try {
    parsed = JSON.parse(ext);
  } catch {
    return null;
  }
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) return null;
  const raw = (parsed as Record<string, unknown>)[key];
  if (typeof raw !== "number" || !Number.isFinite(raw) || raw <= 0) return null;
  return raw;
}

/** ext.durationMinutes → 分钟（无键/非正/非数 = null；镜像 web durationMinutesOf） */
export function durationMinutesOf(ext: string | null | undefined): number | null {
  const raw = extPositiveNumberOf(ext, APPROVAL_EXT_DURATION_MINUTES);
  return raw === null ? null : Math.round(raw);
}

/** ext.durationDays → 日历天数（无键/非正/非数 = null；镜像 web durationDaysOf） */
export function durationDaysOf(ext: string | null | undefined): number | null {
  return extPositiveNumberOf(ext, APPROVAL_EXT_DURATION_DAYS);
}

/** 服务端分钟数 → 「X.X 小时」/「—」（0.1 小时四舍五入；镜像 web durationMinutesText + outingDurationText） */
export function durationMinutesText(ext: string | null | undefined): string {
  const minutes = durationMinutesOf(ext);
  if (minutes === null) return "—";
  const hours = Math.round(minutes / 6) / 10;
  return `${hours.toFixed(1)} 小时`;
}

/** 公出/出差/加班详情时长（三型同口径读 ext.durationMinutes；其余类型「—」） */
export function attendanceDurationText(formType: number, ext: string | null | undefined): string {
  return formType === OUTING_FORM_TYPE || formType === TRIP_FORM_TYPE || formType === OVERTIME_FORM_TYPE
    ? durationMinutesText(ext)
    : "—";
}

/**
 * 请假详情时长分档（镜像 web leaveDurationText，但 app 无假种单位字典消费面，按服务端下发键分档）：
 * 按天假种服务端同时写 durationDays 与 durationMinutes → 有 durationDays 即天档出「X 天」；
 * 否则读 durationMinutes 折「X.X 小时」；旧单全缺键兜既有 durationHours 文案，全缺「—」。
 */
export function leaveDurationText(
  ext: string | null | undefined, durationHours: number | null,
): string {
  const days = durationDaysOf(ext);
  if (days !== null) return `${days} 天`;
  const minutesText = durationMinutesText(ext);
  if (minutesText !== "—") return minutesText;
  return durationHours === null ? "—" : `${durationHours} 小时`;
}

/** 审批详情「时长」是否走服务端实际时长行（公出/出差/加班/请假四型；其余类型仍显示 durationHours 列） */
export function isServerDurationFormType(formType: number): boolean {
  return formType === LEAVE_FORM_TYPE || formType === OUTING_FORM_TYPE
    || formType === TRIP_FORM_TYPE || formType === OVERTIME_FORM_TYPE;
}
