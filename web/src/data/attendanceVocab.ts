// 考勤域·打卡/日汇总/工作日词表 (刀D4 自 data/attendance.ts 拆出, 纯搬移零行为变化)
// 覆盖: 打卡类型 + 日汇总六档状态 + 工作日/月份候选词表。
// 纯词表叶 (零 data 层依赖); 台账与读写端点住 hub attendance.ts。
export const PUNCH_TYPES = { on: 1, off: 2 } as const

/** 打卡类型下拉 (补录表单) */
export const PUNCH_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: PUNCH_TYPES.on, label: '上班' },
  { code: PUNCH_TYPES.off, label: '下班' },
]

/** 日汇总六档状态码 (AttendanceDailyStatusEnum) */
export const DAILY_STATES = {
  normal: 1,
  late: 2,
  early: 3,
  missCard: 4,
  absent: 5,
  leave: 6,
} as const

/** 日汇总状态下拉 (筛选; 文案与后端 statusText 同词) */
export const DAILY_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: DAILY_STATES.normal, label: '正常' },
  { code: DAILY_STATES.late, label: '迟到' },
  { code: DAILY_STATES.early, label: '早退' },
  { code: DAILY_STATES.missCard, label: '缺卡' },
  { code: DAILY_STATES.absent, label: '旷工' },
  { code: DAILY_STATES.leave, label: '请假' },
]

/** 日级调整值域码 (AttendanceAdjustValueEnum; 刀 E) —— 请假类永不进值域 (涉余额走流程) */
export const ADJUST_VALUES = {
  trip: 1,
  outing: 2,
  exemptNormal: 3,
  absent: 4,
} as const

/** 日级调整值域下拉 (矩阵 select 编辑器; 文案与后端 adjustValueText 同词) */
export const ADJUST_VALUE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: ADJUST_VALUES.trip, label: '出差' },
  { code: ADJUST_VALUES.outing, label: '外出' },
  { code: ADJUST_VALUES.exemptNormal, label: '免计正常' },
  { code: ADJUST_VALUES.absent, label: '缺勤' },
]

/** 工作日选项 (1~7 = 周一~周日; 写侧 workdays 列表元素值域, 后端 ATT-1006 闸) */
export const WORKDAY_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '周一' },
  { code: 2, label: '周二' },
  { code: 3, label: '周三' },
  { code: 4, label: '周四' },
  { code: 5, label: '周五' },
  { code: 6, label: '周六' },
  { code: 7, label: '周日' },
]

/** 假期类型码/下拉已拆去 leave.ts (V146 刀3: 假种字典化 + 码位换轨 1事假..14医疗期, 5/6 额度假种);
 *  本文件只留余额行的假种归一化兜底锚点 (LEAVE_CODES.annual = 5)。 */

/** 月份下拉 (1~12, 后端 ATT-1036 闸; 月报表筛选 + 单人明细抽屉共用) */
export const MONTH_OPTIONS: readonly { code: number; label: string }[] = Array.from(
  { length: 12 },
  (_, i) => ({ code: i + 1, label: `${i + 1} 月` }),
)

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

