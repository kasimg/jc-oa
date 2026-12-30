import type { Tone } from "@/biz/states";

/** 请假域展示口径单源：余额条渲染模型（pct/tone）、审批状态语义色、半日档/时长词面。 */

/** 请假余额条渲染模型：视图只渲染模型，比例与配色规则钉在这里（余额卡进度条的唯一口径）。 */
export interface LeaveBalanceBar {
  key: string;
  name: string;
  grantedDays: number;
  usedDays: number;
  remainingDays: number;
  /** 已用占额度百分比（0-100 整数，超出截到 100，超休信息由 tone=danger 承载）。 */
  pct: number;
  tone: Tone;
}

export interface LeaveBalanceLike {
  id: string | number;
  leaveTypeText: string;
  grantedDays: number;
  usedDays: number;
  remainingDays: number;
}

/** 额度→余额条模型：remaining<0 显式超休（server 口径，负数即超用）→ danger；
 *  用量达 80% → warning；其余 primary。额度 0 时按有无超用折 0/100。 */
export function leaveBalanceBar(b: LeaveBalanceLike): LeaveBalanceBar {
  const granted = Number(b.grantedDays) || 0;
  const used = Number(b.usedDays) || 0;
  const remaining = Number(b.remainingDays) || 0;
  const raw = granted > 0 ? Math.round((used / granted) * 100) : used > 0 ? 100 : 0;
  const pct = Math.max(0, Math.min(100, raw));
  const tone: Tone = remaining < 0 ? "danger" : pct >= 80 ? "warning" : "primary";
  return {
    key: String(b.id),
    name: b.leaveTypeText,
    grantedDays: granted,
    usedDays: used,
    remainingDays: remaining,
    pct,
    tone,
  };
}

/** 审批单状态（1 审批中 / 2 已通过 / 3 已驳回 / 4 已撤销，ApprovalStatusEnum 同口径）→ 语义色。 */
export function approvalStatusTone(status: number): Tone {
  switch (status) {
    case 1:
      return "primary";
    case 2:
      return "success";
    case 3:
      return "danger";
    default:
      return "neutral";
  }
}

/* 半日档码值（ApprovalLeaveSlotEnum）：1 上午 / 2 下午；起止两槽皆空 = 全天（兼容旧整天载荷）。 */
function slotWord(slot: number | null): string {
  return slot === 1 ? "上午" : slot === 2 ? "下午" : "";
}

/** 半日档词面：皆空=全天；同档=单档词面；跨档=「上午~下午」。 */
export function leaveSlotText(startSlot: number | null, endSlot: number | null): string {
  if (startSlot == null && endSlot == null) return "全天";
  if (startSlot === endSlot) return slotWord(startSlot) === "" ? "全天" : slotWord(startSlot);
  return `${slotWord(startSlot)}~${slotWord(endSlot)}`;
}

/* 8 小时 = 1 天（AttendanceConstants.HOURS_PER_DAY 同口径）；durationHours 一位小数。 */
const HOURS_PER_DAY = 8;

/** 时长词面：null/非正给「—」；整天给「N 天」；不足一天给「N 小时」；余数给「N 天 M 小时」。 */
export function leaveDurationText(hours: number | null | undefined): string {
  if (hours == null || !Number.isFinite(hours) || hours <= 0) return "—";
  const days = Math.floor(hours / HOURS_PER_DAY);
  const rest = hours - days * HOURS_PER_DAY;
  if (days === 0) return `${rest} 小时`;
  if (rest === 0) return `${days} 天`;
  return `${days} 天 ${rest} 小时`;
}
