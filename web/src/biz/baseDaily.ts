// 任务量填报纯函数（与 App 端 biz/baseDaily 对齐语义，无 DOM / 网络依赖）

/** 单日填报量上限（与后端 BaseOperatingConstants.DAILY_QTY_MAX 同值） */
export const DAILY_QTY_MAX = 1000000

/** 数字文本去尾零归一（12.50 → 12.5，0.00 → 0，空/非法 → ''） */
export function normalizeQtyText(raw: string | number | null | undefined): string {
  if (raw == null) return ''
  const s = String(raw).trim()
  if (s === '') return ''
  const n = Number(s)
  if (!Number.isFinite(n)) return s
  return String(n)
}

/** 字符串转非负数（空串折 0；非法返回 NaN） */
export function parseDailyQty(raw: string): number {
  const s = raw.trim()
  if (s === '') return 0
  return Number(s)
}

/** 判断某任务当日输入与服务端已存值是否有实质变动（未填留空不发；已填清空折 0 视作改动） */
export function isDailyDirty(input: string, loaded: string): boolean {
  const trimmedIn = input.trim()
  const trimmedLoaded = loaded.trim()
  if (trimmedIn === '' && trimmedLoaded === '') return false
  if (trimmedIn === '' && trimmedLoaded !== '') return true
  const inNum = Number(trimmedIn)
  if (trimmedLoaded === '') {
    return true
  }
  const loadedNum = Number(trimmedLoaded)
  if (Number.isFinite(inNum) && Number.isFinite(loadedNum)) {
    return inNum !== loadedNum
  }
  return trimmedIn !== trimmedLoaded
}

/** 校验单任务填报输入；通过返回空串，失败返回中文人话 */
export function validateDailyQty(taskTitle: string, raw: string): string {
  const s = raw.trim()
  if (s === '') return ''
  const n = Number(s)
  if (!Number.isFinite(n) || Number.isNaN(n)) {
    return `「${taskTitle}」当日工作量格式不正确`
  }
  if (n < 0) {
    return `「${taskTitle}」当日工作量不能为负数`
  }
  if (n > DAILY_QTY_MAX) {
    return `「${taskTitle}」当日工作量不能超过 ${DAILY_QTY_MAX}`
  }
  if (!/^\d+(\.\d{1,2})?$/.test(s)) {
    return `「${taskTitle}」当日工作量最多支持两位小数`
  }
  return ''
}

/** 判断日期字符串是否严格合法且不晚于今天 */
export function isValidReportDate(dateStr: string, todayStr: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(dateStr)) return false
  if (!/^\d{4}-\d{2}-\d{2}$/.test(todayStr)) return true
  return dateStr <= todayStr
}

/** 从 yyyy-MM-dd 提取 yyyy-MM */
export function ymOfDate(dateStr: string): string {
  return /^\d{4}-\d{2}-\d{2}$/.test(dateStr) ? dateStr.slice(0, 7) : ''
}
