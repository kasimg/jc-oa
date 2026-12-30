// 基地考勤与核对矩阵的纯展示样式映射（清爽日历色块风）
import { ADJUST_VALUES, DAILY_STATES } from '@/data/attendanceVocab'

export type ChipTone = 'accent' | 'up' | 'info' | 'warn' | 'down' | 'mute'

interface ToneStyle {
  chip: string
  bg: string
  border: string
}

const TONE_STYLES: Record<ChipTone, ToneStyle> = {
  accent: { chip: 'bg-accent-soft text-accent', bg: 'var(--color-accent-soft)', border: 'var(--color-accent)' },
  up: { chip: 'bg-up-soft text-up', bg: 'var(--color-up-soft)', border: 'var(--color-up)' },
  info: { chip: 'bg-info-soft text-info', bg: 'var(--color-info-soft)', border: 'var(--color-info)' },
  warn: { chip: 'bg-warn-soft text-warn', bg: 'var(--color-warn-soft)', border: 'var(--color-warn)' },
  down: { chip: 'bg-down-soft text-down', bg: 'var(--color-down-soft)', border: 'var(--color-down)' },
  mute: { chip: 'bg-panel-2 text-ink-3', bg: 'var(--color-panel-2)', border: 'var(--color-ink-3)' },
}

const CYCLE_TONES: readonly ChipTone[] = ['accent', 'up', 'info', 'warn']

/** 班次颜色词归一化为语义色档；未登记色词按索引轮换柔色块 */
export function resolveShiftTone(color: string, index = 0): ChipTone {
  const c = color.trim().toLowerCase()
  if (c === 'teal') return 'accent'
  if (c in TONE_STYLES) return c as ChipTone
  return CYCLE_TONES[Math.abs(index) % CYCLE_TONES.length] ?? 'accent'
}

/** 排班格内单行等高短名：最多取前 2 个字符，完整名称看图例与悬浮提示 */
export function shiftShortLabel(name: string): string {
  const s = name.trim()
  if (!s) return '—'
  return Array.from(s).slice(0, 2).join('')
}

/** 班次色块 class（无外框、无圆点） */
export function shiftChipClass(tone: ChipTone): string {
  return TONE_STYLES[tone].chip
}

/** 图例色点背景色（对齐 @theme 令牌） */
export function toneSwatchBg(tone: ChipTone): string {
  return TONE_STYLES[tone].bg
}

/** 图例色点边框色（比底色深一档便于辨识） */
export function toneSwatchBorder(tone: ChipTone): string {
  return TONE_STYLES[tone].border
}

/** 日状态是否属于异常（用于纯前端异常计数与「仅看异常人员」快筛） */
export function isDailyAnomaly(status: number | null, adjustValue: number | null): boolean {
  if (adjustValue != null) return adjustValue === ADJUST_VALUES.absent
  return status === DAILY_STATES.late
    || status === DAILY_STATES.early
    || status === DAILY_STATES.missCard
    || status === DAILY_STATES.absent
}

/** 调班与改判矩阵格色块（无外框、无圆点；改判为缺勤仍标红，其余改判标蓝灰） */
export function matrixCellClass(status: number | null, adjustValue: number | null): string {
  if (adjustValue != null) {
    return adjustValue === ADJUST_VALUES.absent
      ? TONE_STYLES.down.chip
      : TONE_STYLES.info.chip
  }
  if (status === DAILY_STATES.normal) return TONE_STYLES.up.chip
  if (status === DAILY_STATES.late || status === DAILY_STATES.early || status === DAILY_STATES.leave) {
    return TONE_STYLES.warn.chip
  }
  if (status === DAILY_STATES.missCard || status === DAILY_STATES.absent) {
    return TONE_STYLES.down.chip
  }
  return 'bg-transparent text-ink-3'
}
