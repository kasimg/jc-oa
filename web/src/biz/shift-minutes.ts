// 班次「上班区间+午休」→ 上/下午分钟派生 (V220 企微式模型, 与后端 common OaShiftMinutesUtils
// 同口径: 上午 = 上班起→午休起, 下午 = 午休止→下班止, 半天不等值)。
// 仅班次编辑页实时预览消费; 单据折算/统计的权威值仍在后端 (前端不算账)。

/** 上/下午/午休拆分 (分钟) */
interface ShiftSplit {
  am: number
  rest: number
  pm: number
}

/** HH:mm → 当日分钟 (非法/越界 = null) */
function minutesOf(hhmm: string): number | null {
  const m = /^(\d{1,2}):(\d{2})$/.exec(hhmm.trim())
  if (!m) return null
  const h = Number(m[1])
  const min = Number(m[2])
  if (h > 23 || min > 59) return null
  return h * 60 + min
}

/**
 * 上班区间+午休 → 拆分分钟; 任一时刻缺/非法、区间倒置或午休越界 = null (预览不显示)。
 * 与后端保存闸 ATT-1005 同口径 (午休须整体落在上班区间内)。
 */
export function shiftSplitMinutes(
  workStart: string,
  workEnd: string,
  restStart: string,
  restEnd: string,
): ShiftSplit | null {
  const s = minutesOf(workStart)
  const e = minutesOf(workEnd)
  const rs = minutesOf(restStart)
  const re = minutesOf(restEnd)
  if (s === null || e === null || rs === null || re === null) return null
  if (e <= s || re <= rs || rs < s || re > e) return null
  return { am: rs - s, rest: re - rs, pm: e - re }
}
