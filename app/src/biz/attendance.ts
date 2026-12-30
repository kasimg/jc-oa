import type { Tone } from "@/biz/states";

/**
 * 考勤联动展示纯规则 (打卡考勤联动刀)：圆钮状态机 / 打卡间隔软提示 / 月历格 / 当日时间线。
 * 数据契约：班次锚来自服务端 checkin/self 的 shift（与日结判定同源），本地只做「我该亮什么钮」
 * 的推导；能不能打、算不算迟到始终由服务端判定。
 */

/** 今日班次锚（服务端 CheckinShiftView 词面；null = 未挂考勤组，App 折自由打卡态） */
export interface ShiftAnchor {
  shiftName: string | null;
  shiftType: number | null;
  restDay: boolean;
  stages: Array<{ no: number; start: string; end: string }>;
  graceMinutes: number | null;
  cardStart: string | null;
  cardEnd: string | null;
}

/** 今日已落卡行（打卡域记录；只有 result=1 通过卡会镜像进考勤流水） */
export interface PunchedCard {
  punchType: number;
  result: number;
  checkinTime: string;
}

/** 免卡段值域（V222 G3，与服务端 AttendanceConstants.LEAVE_FREE_* 同值） */
export const LEAVE_FREE_NONE = 1;
export const LEAVE_FREE_FULL = 2;
export const LEAVE_FREE_AM = 3;
export const LEAVE_FREE_PM = 4;
export const LEAVE_FREE_TIME = 5;

/** 圆钮状态机输出：action = 点圆钮提交的打卡类型（null = 无可打动作） */
export interface ButtonState {
  /** 圆钮大字（上班打卡/下班打卡/今日打卡完成） */
  label: string;
  /** 圆钮推荐提交类型 (1 上班 / 2 下班；done 态 null) */
  punchType: 1 | 2 | null;
  /** 圆钮语义色 */
  tone: Tone;
  /** 钮下软提示（间隔不足 > 迟到 > 请假 > 休息 > 时段外，一屏只讲最重要的一句） */
  hint: string;
  /** 灰态 = 无可打动作（今日已齐），点钮无效 */
  done: boolean;
  /** 提前打下班卡（未到下班时刻）——页面点击时先弹确认弹窗，可打区间内服务端不拦 */
  confirmOff: boolean;
}

const PUNCH_INTERVAL_SEC = 300;

/** 服务端时刻词面 "yyyy-MM-dd HH:mm:ss" → 当日分钟数；解析不动折 -1（调用方按未知时刻放行） */
export function minuteOf(timeText: string): number {
  const m = /^(\d{2}):(\d{2})/.exec(timeText);
  if (m == null) return -1;
  return Number(m[1]) * 60 + Number(m[2]);
}

/** 服务端时刻词面 → 当日秒数（间隔倒计时用；解析不动折 -1） */
function secondOf(timeText: string): number {
  const m = /^(\d{2}):(\d{2}):(\d{2})/.exec(timeText);
  if (m == null) return -1;
  return Number(m[1]) * 3600 + Number(m[2]) * 60 + Number(m[3]);
}

/** 秒数 → 「X 分 Y 秒」 */
function spanText(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return m > 0 ? `${m} 分 ${s} 秒` : `${s} 秒`;
}

/** 今天已通过打卡的卡（拒绝/可疑不算已打 —— 可疑卡不镜像考勤流水） */
function passedCards(today: PunchedCard[], punchType: number): PunchedCard[] {
  return today.filter((c) => c.punchType === punchType && c.result === 1);
}

/**
 * 大圆钮状态机（企微式自动切段；V222 G3 请假放行）：
 * - 未挂组：自由态，按今日记录折上班/下班钮；
 * - 休息日：照打（灰条软提示），动作推导同工作日；
 * - 工作班：定位当前段（最后一个 start ≤ now 的段），段内未打上班 → 上班钮；
 *   打了上班未到下班点 → 照出下班钮（confirmOff = 页面先弹确认，区间内服务端不拦；
 *   下午假〔免卡段 4〕此钮即「离岗卡」）；到点未打下班 → 下班钮；全段打齐 → done。
 *   请假日提示按免卡段出（整天假「打卡仅作记录」、上午假返岗不出迟到误导）。
 */
export function buttonState(
  shift: ShiftAnchor | null,
  serverTime: string,
  today: PunchedCard[],
  leaveFreeSlot: number | null = null,
  leaveFreeFrom: string | null = null,
  leaveFreeTo: string | null = null,
): ButtonState {
  const nowSec = secondOf(serverTime.slice(11));
  // 间隔软提示：距最近一条记录（含被拒）不足 5 分钟 = 打了也会被拒，优先级最高
  const intervalHint = tooFrequentHint(serverTime, today);

  const onCards = passedCards(today, 1);
  const offCards = passedCards(today, 2);

  if (shift == null || shift.stages.length === 0) {
    // 自由态：无段窗口（休息班无段窗口；未挂组 shift=null 由页面禁圆钮，服务端 G5 拒打）
    // 2026-11-25 打齐不锁刀: 两卡齐续推「更新下班卡」(末卡覆盖口径, 日结取最晚下班卡)
    const action = onCards.length === 0 ? { label: "上班打卡", punchType: 1 as const }
      : offCards.length === 0 ? { label: "下班打卡", punchType: 2 as const }
        : { label: "更新下班卡", punchType: 2 as const };
    const restNote = shift?.restDay === true ? "今日休息，打卡照常记录" : "";
    return finish(action, false, intervalHint, restNote, false);
  }

  const rest = shift.restDay === true;
  const restNote = rest ? "今日休息，打卡照常记录" : "";

  // 班中假窗 (V281): 四卡引导 上班 → 离岗 (假起下班卡) → 返岗 (假止上班卡) → 下班。
  // 离岗卡 = 早于假止的下班卡; 返岗卡 = 晚于假起的上班卡; 与日结 evaluateMidWindow 同口径。
  if (leaveFreeSlot === LEAVE_FREE_TIME && leaveFreeFrom && leaveFreeTo) {
    const fromMin = minuteOf(leaveFreeFrom);
    const toMin = minuteOf(leaveFreeTo);
    const cardMin = (c: PunchedCard): number => minuteOf(c.checkinTime.slice(11));
    const hasDepartOff = offCards.some((c) => cardMin(c) < toMin);
    const hasReturnOn = onCards.some((c) => cardMin(c) > fromMin);
    const hasEveningOff = offCards.some((c) => cardMin(c) >= toMin);
    const win = `班中假 ${leaveFreeFrom}~${leaveFreeTo}`;
    if (onCards.length === 0) {
      return finish({ label: "上班打卡", punchType: 1 }, false, intervalHint, restNote, false);
    }
    if (!hasDepartOff) {
      return finish({ label: "下班打卡", punchType: 2 }, false, intervalHint, `${win}，可打离岗卡`, false);
    }
    if (!hasReturnOn) {
      return finish({ label: "返岗打卡", punchType: 1 }, false, intervalHint, `${win}，${leaveFreeTo} 可打返岗卡`, false);
    }
    if (!hasEveningOff) {
      return finish({ label: "下班打卡", punchType: 2 }, false, intervalHint, restNote, false);
    }
    return finish({ label: "更新下班卡", punchType: 2 }, false, intervalHint, "今日打卡已完成，可更新下班卡", false);
  }

  const nowMin = Math.floor(nowSec / 60);
  let active = shift.stages[0];
  for (const stage of shift.stages) {
    const startMin = minuteOf(stage.start);
    if (startMin >= 0 && startMin <= nowMin) active = stage;
  }
  // checkin 记录不带班段，第 N 段的卡按序数近似（第 N 张上班卡 = 第 N 段上班卡）
  const activeOn = onCards.length >= active.no;
  const activeOff = offCards.length >= active.no;
  const isLastStage = active.no === shift.stages.length;

  // 当前段未打上班 → 上班钮；迟到软提示只对「真该按时到」的日子出（免卡段 3 = 上午假，
  // 返岗迟到由服务端按下午段锚判定，App 不吓人）；整天假出「仅作记录」
  if (!activeOn) {
    const grace = shift.graceMinutes ?? 0;
    const startMin = minuteOf(active.start);
    const late = !rest && leaveFreeSlot !== LEAVE_FREE_AM && startMin >= 0
      && nowMin > startMin + grace;
    const hint = leaveFreeSlot === LEAVE_FREE_FULL
      ? "今日已批假，打卡仅作记录"
      : late ? "已过上班时刻，可正常打卡，迟到以日结判定为准" : restNote;
    return finish({ label: "上班打卡", punchType: 1 }, false, intervalHint, hint, false);
  }
  const endMin = minuteOf(active.end);
  // 当前段有上班无下班：V222 起未到下班点也照出下班钮（confirmOff = 先弹确认；
  // 下午假〔免卡段 4〕此钮即「离岗卡」，提示带假语境）
  if (!activeOff) {
    if (endMin >= 0 && nowMin < endMin) {
      const hint = leaveFreeSlot === LEAVE_FREE_PM
        ? `今日下午已批假，可打离岗卡`
        : `未到下班时刻 ${active.end}，可提前打下班卡，结果以日结判定为准`;
      return finish({ label: "下班打卡", punchType: 2 }, false, intervalHint, hint, true);
    }
    return finish({ label: "下班打卡", punchType: 2 }, false, intervalHint, restNote, false);
  }
  // 当前段打齐：后面还有未到时刻的段 → 灰态等下段（时段语义保留）
  if (!isLastStage) {
    const next = shift.stages[active.no];
    return finish(null, false, intervalHint, `${next.start} 后可打第${next.no}段卡`, false);
  }
  // 末段打齐不锁 (2026-11-25): 续推更新下班卡, 显式续打不弹 confirmOff
  return finish({ label: "更新下班卡", punchType: 2 }, false, intervalHint, "今日打卡已完成，可更新下班卡", false);
}

/** 组装输出：间隔提示存在则覆盖业务提示 */
function finish(
  action: { label: string; punchType: 1 | 2 } | null,
  done: boolean,
  intervalHint: string,
  hint: string,
  confirmOff: boolean,
): ButtonState {
  if (action == null) {
    return {
      label: done ? "今日打卡完成" : "上班已打卡",
      punchType: null,
      tone: done ? "success" : "neutral",
      hint: intervalHint !== "" ? intervalHint : hint,
      done: true,
      confirmOff: false,
    };
  }
  return {
    label: action.label,
    punchType: action.punchType,
    tone: action.punchType === 1 ? "info" : "success",
    hint: intervalHint !== "" ? intervalHint : hint,
    done: false,
    confirmOff,
  };
}

/** 打卡间隔软提示：距最近一条今日记录不足 5 分钟 → 「X 分 Y 秒后可再打卡」；否则空串 */
export function tooFrequentHint(serverTime: string, today: PunchedCard[]): string {
  const nowSec = secondOf(serverTime.slice(11));
  if (nowSec < 0) return "";
  let last = -1;
  for (const card of today) {
    const t = secondOf(card.checkinTime.slice(11));
    if (t >= 0 && t > last) last = t;
  }
  if (last < 0) return "";
  const gap = nowSec - last;
  if (gap < 0 || gap >= PUNCH_INTERVAL_SEC) return "";
  return `打卡间隔过短，${spanText(PUNCH_INTERVAL_SEC - gap)}后可再打卡`;
}

// ==== 月历（我的考勤统计页） ====

/** 日结行展示子集（服务端 AttendanceDailyView 词面） */
export interface DailyRow {
  workDate: string;
  status: number;
  statusText: string;
  lateMinutes: number;
  earlyMinutes: number;
  firstPunchAt: string;
  lastPunchAt: string;
}

/** 月历格：日期 + 状态语义色（无日结行 = neutral） */
export interface CalendarCell {
  day: number;
  workDate: string;
  tone: Tone | null;
  statusText: string;
}

/** 日结状态码 → 月历格语义色（1正常/2迟到/3早退/4缺卡/5旷工/6请假，与 att_daily 枚举同值） */
export function dailyTone(status: number): Tone {
  if (status === 1) return "success";
  if (status === 2 || status === 3) return "warning";
  if (status === 6) return "info";
  return "danger";
}

/** 月份周矩阵（周一起始，6 行 × 7 列，空位 null）；workDate 出 "yyyy-MM-dd" */
export function monthGrid(year: number, month: number): Array<Array<CalendarCell | null>> {
  const first = new Date(year, month - 1, 1);
  const offset = (first.getDay() + 6) % 7;
  const days = new Date(year, month, 0).getDate();
  const pad = (n: number): string => String(n).padStart(2, "0");
  const grid: Array<Array<CalendarCell | null>> = [];
  let day = 1 - offset;
  for (let r = 0; r < 6; r += 1) {
    const row: Array<CalendarCell | null> = [];
    for (let c = 0; c < 7; c += 1) {
      if (day < 1 || day > days) {
        row.push(null);
      } else {
        const workDate = `${year}-${pad(month)}-${pad(day)}`;
        row.push({ day, workDate, tone: null, statusText: "" });
      }
      day += 1;
    }
    grid.push(row);
  }
  return grid;
}

/** 日结行按格回填状态色与词面 */
export function applyDailies(grid: Array<Array<CalendarCell | null>>,
  dailies: DailyRow[]): void {
  const byDate = new Map(dailies.map((d) => [d.workDate, d]));
  for (const row of grid) {
    for (const cell of row) {
      if (cell == null) continue;
      const daily = byDate.get(cell.workDate);
      if (daily == null) continue;
      cell.tone = dailyTone(daily.status);
      cell.statusText = daily.statusText;
    }
  }
}

/** 今日时间线行（左=班次刻度/卡点，右=语义） */
export interface TimelineRow {
  time: string;
  label: string;
  tone: Tone;
}

/** 打卡流水展示子集（服务端 AttendancePunchView 词面；punchedAt = yyyy-MM-dd HH:mm:ss） */
export interface PunchRow {
  punchType: number;
  punchTypeText: string;
  stageNo: number | null;
  sourceText: string;
  punchedAt: string;
}

/**
 * 当日时间线：班次段刻度（今日有锚才画）+ 打卡流水点（升序）。
 * 上下班卡与刻度对位：有卡 = success「已打」，缺 = neutral「未打」。
 */
export function timelineRows(
  shift: ShiftAnchor | null,
  punches: PunchRow[],
): TimelineRow[] {
  const rows: TimelineRow[] = [];
  const asc = [...punches].reverse();
  if (shift != null && shift.stages.length > 0) {
    for (const stage of shift.stages) {
      const on = asc.some((p) => p.punchType === 1 && p.stageNo === stage.no);
      const off = asc.some((p) => p.punchType === 2 && p.stageNo === stage.no);
      rows.push({ time: stage.start, label: `第${stage.no}段上班 ${on ? "已打" : "未打"}`, tone: on ? "success" : "neutral" });
      rows.push({ time: stage.end, label: `第${stage.no}段下班 ${off ? "已打" : "未打"}`, tone: off ? "success" : "neutral" });
    }
    return rows;
  }
  // 下班卡只留最晚一张（考勤按最晚下班卡计，早下班卡折叠；上班卡照列）
  let lastOffIdx = -1;
  for (let i = 0; i < asc.length; i += 1) {
    if (asc[i].punchType === 2) lastOffIdx = i;
  }
  for (let i = 0; i < asc.length; i += 1) {
    const p = asc[i];
    if (p.punchType === 2 && i !== lastOffIdx) continue;
    rows.push({ time: p.punchedAt.slice(11), label: `${p.punchTypeText}卡（${p.sourceText}）`, tone: "success" });
  }
  return rows;
}

// ------------------------------------------------------------ 员工自助（PR #2 并 main 重贴）
/** 考勤月历展示与补卡预填口径单源。
 *  行形状照 server AttendanceSelfCalendarDayView / AttendancePunchView（GET /api/attendance/self/calendar，
 *  origin/feat/self-reads-month-calendar 分支）；补卡发起口径照 web ApprovalApplyModal PATCH_CARD 组装 +
 *  oa-src 老 app 月历点日期补卡（feature/app-unix-settlement-ui 9258e014）。 */

/** 日状态（AttendanceDailyStatusEnum 同码：1 正常/2 迟到/3 早退/4 缺卡/5 旷工/6 请假）→ 语义色；
 *  无日结行（status null，休日/未重算）→ neutral。 */
export function attDayTone(status: number | null): Tone {
  switch (status) {
    case 1:
      return "success";
    case 2:
    case 3:
    case 4:
    case 5:
      return "danger";
    case 6:
      return "info";
    default:
      return "neutral";
  }
}

/** 日格最小形状（biz 不 import data：调用方把 store 行当此形状喂进来）。 */
export interface AttDayLike {
  workDate: string;
  workday: boolean;
  punches: { punchType: number }[];
}

function hasPunch(day: { punches: { punchType: number }[] }, punchType: number): boolean {
  return day.punches.some((p) => p.punchType === punchType);
}

/** 可补卡判定（老 app 同口径）：今天或过去的应上班日，且缺上班或下班卡；休息日/未来日不补。 */
export function canPatchCard(day: AttDayLike, today: string): boolean {
  if (day.workDate === "" || day.workDate > today) return false;
  if (!day.workday) return false;
  return !hasPunch(day, 1) || !hasPunch(day, 2);
}

/** 缺哪一边 → 预填 punchType（AttendancePunchTypeEnum：1 上班 / 2 下班）：
 *  只缺一边预填那一边，两边都缺返回 null 让用户选，两卡齐返回 null。 */
export function missingPunchType(day: { punches: { punchType: number }[] }): number | null {
  const inMissing = !hasPunch(day, 1);
  const outMissing = !hasPunch(day, 2);
  if (inMissing && !outMissing) return 1;
  if (outMissing && !inMissing) return 2;
  return null;
}

/** 班次时刻解析：shiftSpan 词面 "09:00~18:00"（多段班空格分隔，休日出空串）→
 *  上班默认首段起、下班默认末段止；解析不出给 null（调用方回落 09:00/18:00）。 */
export function shiftBoundTimes(shiftSpan: string): { inTime: string | null; outTime: string | null } {
  const stages = shiftSpan.trim().split(/\s+/).filter((s) => s !== "");
  if (stages.length === 0) return { inTime: null, outTime: null };
  const first = /^(\d{2}:\d{2})~/.exec(stages[0] ?? "");
  const last = /~(\d{2}:\d{2})$/.exec(stages[stages.length - 1] ?? "");
  return { inTime: first?.[1] ?? null, outTime: last?.[1] ?? null };
}

export interface PatchPrefill {
  /** 缺哪一边：1 上班 / 2 下班 / null 两边缺（让用户选）。 */
  punchType: number | null;
  /** 班段：照日格已有卡的段号，缺省 1（单段班）。 */
  stageNo: number;
  /** 上班卡默认时刻（yyyy-MM-dd HH:mm:ss）。 */
  inAt: string;
  /** 下班卡默认时刻。 */
  outAt: string;
}

/** 补卡预填模型：时刻以班次 span 为准（解析不出回落 09:00/18:00），stageNo 照日格已有卡。 */
export function patchPrefill(day: {
  workDate: string;
  shiftSpan: string;
  punches: { punchType: number; stageNo: number | null }[];
}): PatchPrefill {
  const times = shiftBoundTimes(day.shiftSpan);
  const stageNo = day.punches.find((p) => typeof p.stageNo === "number")?.stageNo ?? 1;
  const at = (hm: string | null, fallback: string): string => `${day.workDate} ${hm ?? fallback}:00`;
  return {
    punchType: missingPunchType(day),
    stageNo,
    inAt: at(times.inTime, "09:00"),
    outAt: at(times.outTime, "18:00"),
  };
}

/** 日格卡时刻文本：上班取首条 type=1、下班取末条 type=2（HH:mm）；缺一边显「—」；无卡显「无卡」。 */
export function dayPunchText(punches: { punchType: number; punchedAt: string }[]): string {
  const hm = (s: string): string => (s.length >= 16 ? s.slice(11, 16) : s);
  const ins = punches.filter((p) => p.punchType === 1).map((p) => p.punchedAt);
  const outs = punches.filter((p) => p.punchType === 2).map((p) => p.punchedAt);
  const inT = ins.length > 0 ? hm(ins[0] ?? "") : "";
  const outT = outs.length > 0 ? hm(outs[outs.length - 1] ?? "") : "";
  if (inT === "" && outT === "") return "无卡";
  return `${inT === "" ? "—" : inT} ~ ${outT === "" ? "—" : outT}`;
}

/** 日格底注：休息日显「休」，应上班日显出卡时刻。 */
export function cellSubText(day: AttDayLike & { punches: { punchType: number; punchedAt: string }[] }): string {
  return day.workday ? dayPunchText(day.punches) : "休";
}

/* 月份导航：YYYY-MM 推移（跨年进位），非法输入原样返回（调用方不臆造）。 */
export function shiftMonth(month: string, delta: number): string {
  const m = /^(\d{4})-(\d{2})$/.exec(month);
  if (m == null) return month;
  let y = Number(m[1]);
  let mo = Number(m[2]) + delta;
  while (mo > 12) {
    mo -= 12;
    y += 1;
  }
  while (mo < 1) {
    mo += 12;
    y -= 1;
  }
  return `${y}-${String(mo).padStart(2, "0")}`;
}

/** 本月 YYYY-MM（与 biz/settle.currentMonth 同式，各自域内聚）。 */
export function thisMonth(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}

/** 月历标题词面：YYYY年M月。 */
export function monthTitle(month: string): string {
  const m = /^(\d{4})-(\d{2})$/.exec(month);
  return m == null ? month : `${m[1]} 年 ${Number(m[2])} 月`;
}

/** 月历格矩阵：周一开头，前导补 null（月外空格）；items 须为该月 1 号起的升序日格。 */
export function monthCells<T>(items: T[], year: number, month: number): (T | null)[] {
  const lead = (new Date(year, month - 1, 1).getDay() + 6) % 7;
  return [...Array<T | null>(lead).fill(null), ...items];
}
