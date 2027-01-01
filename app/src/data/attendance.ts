import { defineStore } from "pinia";

import { apiGet, apiPost } from "@/api/http";

import type { DailyRow, PunchRow } from "@/biz/attendance";
import { EP } from "@/data/endpoints";

/**
 * 考勤读数据层 (打卡考勤联动刀)：我的身份行 + 我的日结区间 + 我的打卡流水。
 * 全部走门户口「会话反查/自己指回自己」读口 (attendanceSelf/attendanceDailies/attendancePunches
 * 读键全员开放)，App 不新增权限面。
 */

/** ReadGate 壳 + 服务端分页壳两层包裹：{rows: {rows: [...]}} */
interface PagedEnvelope<T> {
  rows?: { rows?: T[] | null } | null;
}

/** 门户自助总览行 (employeeId 回显仅供前端把筛选指回自己; 班次两列供补卡表单只读带出) */
interface AttendanceSelfRow {
  employeeId: number | null;
  workStartTime?: string;
  workEndTime?: string;
}

/** 分页壳解包：缺壳/缺行折空数组 (读键被砍不炸页面) */
async function paged<T>(path: string): Promise<T[]> {
  const d = await apiGet<PagedEnvelope<T>>(path);
  return d.rows?.rows ?? [];
}

/** 我的员工 id (会话反查；未绑定员工档案 = null，统计页据此给「未绑定」空态) */
export async function fetchMyEmployeeId(): Promise<number | null> {
  const d = await apiGet<{ rows?: AttendanceSelfRow | null }>(EP.attendance.self);
  return d.rows?.employeeId ?? null;
}

/** 指定日班次时刻 (自研总览行 workStartTime/workEndTime; 空串 = 当日无班次;
 *  与 web fetchSelfOverview 同源，补卡表单只读带出卡类型/班段与默认时刻用) */
export async function fetchSelfShift(date: string): Promise<{ start: string; end: string }> {
  const d = await apiGet<{ rows?: AttendanceSelfRow | null }>(
    `${EP.attendance.self}?date=${date}`,
  );
  return { start: d.rows?.workStartTime ?? "", end: d.rows?.workEndTime ?? "" };
}

/** 我的日结区间 (归属日倒序；from/to = yyyy-MM-dd) */
export function fetchMyDailies(employeeId: number, from: string, to: string): Promise<DailyRow[]> {
  return paged<DailyRow>(
    `${EP.attendance.dailies}?employeeId=${employeeId}&from=${from}&to=${to}&size=31`,
  );
}

/** 我某天的打卡流水 (时刻倒序；页面时间线翻转为升序) */
export function fetchMyPunches(employeeId: number, date: string): Promise<PunchRow[]> {
  return paged<PunchRow>(
    `${EP.attendance.punches}?employeeId=${employeeId}&from=${date}&to=${date}&size=50`,
  );
}

/** 请假时长试算视图 (考勤日历逐出勤日 × 当日班次实际段; 与 web data/leave.ts 同形状) */
export interface LeaveEstimate {
  hours: number;
  days: number;
  minutes: number;
  naturalDays: number;
  restDays: number;
  /** false = 未挂考勤组 (全零, 不能请假) */
  hasGroup: boolean;
}

function numOr(v: unknown, fallback: number): number {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

/** 请假时长试算 (start/end = yyyy-MM-dd; 时段 0/缺省 = 全天档; 事假传 startTime/endTime → 窗口工时精算 V301) */
export async function fetchLeaveEstimate(
  start: string, end: string, startSlot: number, endSlot: number,
  startTime?: string, endTime?: string,
): Promise<LeaveEstimate> {
  // app 端 JS 核无 URLSearchParams（照 data/approval 手写 query 约定）
  const parts = [`start=${encodeURIComponent(start)}`, `end=${encodeURIComponent(end)}`];
  if (startSlot) parts.push(`startSlot=${encodeURIComponent(String(startSlot))}`);
  if (endSlot) parts.push(`endSlot=${encodeURIComponent(String(endSlot))}`);
  if (startTime) parts.push(`startTime=${encodeURIComponent(startTime)}`);
  if (endTime) parts.push(`endTime=${encodeURIComponent(endTime)}`);
  const d = await apiGet<{ rows?: Record<string, unknown> | null }>(
    `${EP.attendance.leaveEstimate}?${parts.join("&")}`,
  );
  const r = d.rows ?? {};
  return {
    hours: numOr(r.hours, 0),
    days: numOr(r.days, 0),
    minutes: numOr(r.minutes, 0),
    naturalDays: numOr(r.naturalDays, 0),
    restDays: numOr(r.restDays, 0),
    hasGroup: r.hasGroup !== false,
  };
}

/** 班次候选行（全量台账展示子集；调班表单目标班次下拉用） */
export interface ShiftOption {
  id: string;
  name: string;
  span: string;
  shiftType: number;
}

/** 班次候选（读键 attendanceShiftOptions ["*"] 全员可读，与 web loadShiftOptions 同源；
 *  ReadGate 壳 rows 直出数组，无分页壳；断链修复刀） */
export async function fetchShiftOptions(): Promise<ShiftOption[]> {
  const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(EP.attendance.shiftOptions);
  return (d.rows ?? []).map((r) => ({
    id: String(r.id ?? ""),
    name: String(r.name ?? ""),
    span: String(r.span ?? ""),
    shiftType: Number(r.shiftType ?? 0),
  }));
}
// ------------------------------------------------------------ 员工自助月历 store（PR #2 并 main 重贴）
/** 考勤自助月历读行与补卡写口契约（形状=server AttendanceSelfCalendarView / AttendanceMonthlyView /
 *  AttendanceSelfCalendarDayView / AttendancePunchView，一一对应，不防御性改名）。
 *  契约来源：origin/feat/self-reads-month-calendar 的 hros/attendance dto（PR #1，未合并时端点 404 由视图降级）。 */

export interface AttendancePunchRow {
  id: string;
  punchType: number;
  punchTypeText: string;
  stageNo: number | null;
  source: number | null;
  sourceText: string;
  punchedAt: string;
}

export interface AttendanceCalendarDayRow {
  workDate: string;
  workday: boolean;
  shiftName: string;
  shiftSpan: string;
  /** 日状态码 1 正常/2 迟到/3 早退/4 缺卡/5 旷工/6 请假；未重算无日结行出 null + statusText 空串。 */
  status: number | null;
  statusText: string;
  punches: AttendancePunchRow[];
}

export interface AttendanceMonthlyRow {
  id: string;
  employeeId: string;
  employeeName: string;
  statYear: number;
  statMonth: number;
  shouldDays: number;
  attendDays: number;
  lateCount: number;
  lateMinutes: number;
  earlyCount: number;
  earlyMinutes: number;
  missCardCount: number;
  absentDays: number;
  leaveDays: number;
  overtimeCount: number;
  confirmStatus: number | null;
  confirmStatusText: string;
}

/** rows 壳即日历视图本身（单层：{monthly, days}），无二次 rows 包裹。 */
export interface AttendanceCalendar {
  monthly: AttendanceMonthlyRow | null;
  days: AttendanceCalendarDayRow[];
}

/** 补卡发起草稿（ext 形状照 server ApprovalConstants.NODE_KEY_*：workDate/punchType/punchedAt/stageNo）。 */
export interface PatchCardDraft {
  workDate: string;
  /** 1 上班 / 2 下班（AttendancePunchTypeEnum 同码）。 */
  punchType: number;
  stageNo: number;
  /** yyyy-MM-dd HH:mm:ss（服务端 OaTime.DATE_TIME 解析）。 */
  punchedAt: string;
  reason: string;
}

export const useAttendanceStore = defineStore("attendance", {
  state: () => ({
    calendar: null as AttendanceCalendar | null,
    loadedMonth: "",
  }),
  actions: {
    /** 月历（month=YYYY-MM，空=本月由调用方决定传不传）；按月缓存，force 重取。 */
    async fetchCalendar(month: string, force = false): Promise<void> {
      if (!force && this.calendar != null && this.loadedMonth === month) return;
      const d = await apiGet<{ rows?: AttendanceCalendar | null }>(
        `/api/attendance/self/calendar?month=${encodeURIComponent(month)}`,
      );
      this.calendar = d.rows ?? null;
      this.loadedMonth = month;
    },
    /** 发起补卡：formType=13（PATCH_CARD），startDate=workDate，扩展四键拼 ext JSON 原文（web ApprovalApplyModal 同式）。 */
    async applyPatchCard(draft: PatchCardDraft): Promise<void> {
      const reason = draft.reason.trim();
      if (reason === "") throw new Error("申请事由为必填");
      await apiPost("/api/approval/form/apply", {
        formType: 13,
        reason,
        startDate: draft.workDate,
        ext: JSON.stringify({
          workDate: draft.workDate,
          punchType: draft.punchType,
          punchedAt: draft.punchedAt,
          stageNo: draft.stageNo,
        }),
      });
      this.loadedMonth = "";
    },
  },
});
