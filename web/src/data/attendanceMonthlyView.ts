// 月报展示派生 (月报增强刀 B: 口径 tip 词面 + 明细网格连击色档) — 自 attendance.ts 同域拆分防 >800 行软线。
// 纯展示函数: 只吃后端下发的 leaveBreakdown / 日结行分钟, 不重新聚合业务口径 (聚合单源在后端
// AttendanceMonthlyAggSupport)。词面口径见 docs/任务计划-考勤月报增强-2026-11-13.md §二:
// 事假恒小时 (分 ÷ 60), 其余假种恒天数 (0.5 半天粒度); 年假只进 tip 不进算薪列。
import { dayMarkTone } from '@/data/attendanceMonthly'
import type { AttendanceLeaveBreakdown } from '@/data/attendance'
import { LEAVE_CODES, LEAVE_TYPE_FALLBACKS } from '@/data/leave'

/** 迟到/早退计次口径 (列头 tip 单源; 与后端 AttendanceMonthlyAggSupport G1 状态机同义) */
export const LATE_EARLY_COUNT_TIP = '≥5 分钟当日记 1 次；1–4 分钟连续 3 个工作日记 1 次（普通区；保密区迟到累计 3 次记 1 次，早退仍连续）；请假 / 缺对应侧卡 / 休息日断连击（保密区仅影响早退，迟到累计不断）'

/** 迟到/早退列单元格 tip: 次数与分钟分轨 (计次按 G1, 分钟照记总额) */
export function countMinutesTip(count: number, minutes: number): string {
  if (!count && !minutes) return ''
  return `计次 ${count}（${LATE_EARLY_COUNT_TIP}）· 迟到/早退分钟照记总额 ${minutes} 分`
}

/** 请假列列头 tip (口径: 不含年假; 年假与其余假种见单元格 tip) */
export const LEAVE_MINUTES_TIP = '总请假分钟（不含年假）；年假与其余假种见单元格 tip'

/**
 * 全假种聚合 → tip 词面 (刀 B 消费后端 leaveBreakdown, 不重新聚合):
 * 事假恒小时 (分 ÷ 60, 一位小数), 其余假种恒天数 (半天 0.5 粒度); 年假也在这里 (不进算薪列)。
 * 空表 = 该月未按新口径重算 → 空串 (tip 不出)。
 */
export function leaveBreakdownText(rows: AttendanceLeaveBreakdown[]): string {
  return rows
    .map((r) => {
      const name = r.typeText || LEAVE_TYPE_FALLBACKS.find((t) => t.code === r.type)?.label || ''
      if (!name) return ''
      return r.type === LEAVE_CODES.personal
        ? `${name} ${(r.minutes / 60).toFixed(1)} 小时`
        : `${name} ${r.days} 天`
    })
    .filter(Boolean)
    .join(' · ')
}

/**
 * 日结行的迟到/早退连击档 (刀 B 网格色档, 纯前端推导): 1–4 分钟属「连击中的一日」,
 * ≥5 分钟 (后端 late-count-minutes 缺省) 属「当日成记」——两者成色不同。
 * 阈值与后端 oa.attendance.late-count-minutes 缺省值同源; 改配置时须同步这里 (前端无该配置读口)。
 */
export const LATE_COUNT_MINUTES = 5

/** 分钟 → 连击档: 'counted' 当日成记 / 'streak' 连击中的一日 / '' 无 */
export function lateStreakTier(minutes: number): '' | 'counted' | 'streak' {
  if (minutes <= 0) return ''
  return minutes >= LATE_COUNT_MINUTES ? 'counted' : 'streak'
}

/**
 * 日结网格格文案色档 (刀 B 在 dayMarkTone 之上加连击档):
 * 迟到/早退日分两档 —— ≥5 分当日成记 = warn 实色 (dayMarkTone 原档), 1–4 分「连击中的一日」
 * 弱化成 accent (与假种默认 ink-2 区分); 其余文案沿用 dayMarkTone。
 */
export function dayMarkToneByMinutes(mark: string, lateMinutes: number, earlyMinutes: number): string {
  const base = dayMarkTone(mark)
  if (base !== 'text-warn') return base
  return lateStreakTier(Math.max(lateMinutes, earlyMinutes)) === 'streak' ? 'text-accent' : base
}

