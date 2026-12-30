// 考勤管理配置面数据层 — /attendanceconfig 页单源 (V144 刀1)
// 与 attendance.ts 同域拆分 (照 payroll/payrollMonthly 先例, 单文件 <800 行): 统计/流水/月报/余额
// 真值单源在 attendance.ts, 这里只管配置台账 —— 班次/全局节假日/打卡地点/打卡 WiFi/组级特殊日期。
// 契约照后端实装 (server com.jc.oa.hros.attendance, dto 实拿核对):
//   读 GET /api/attendance/shifts|card-points|card-wifis?page&size (data.rows = {total,page,size,rows[]}
//     嵌套分页壳)、GET /api/attendance/holidays?year= (rows = {year, rows[]})、
//     GET /api/attendance/group/special-days?groupId= (rows = {groupId, rows[]});
//     Long 键 (id/cardRangeM) 经全局 Jackson 序列化成字符串, 本层统一 Number 收敛。
//   写 POST /api/attendance/shift/save|delete、holiday/save|delete、card-point/save|delete、
//     card-wifi/save|delete、group/special/save|delete;
//     HTTP 恒 200, 业务失败走信封 code (ATT-1xxx), 本层把 code≠OK 折成 Error(后端原句人话) ——
//     拒因文案单源在后端 AttendanceErrorCode: 班次重名 ATT-1045 / 在用拒删 ATT-1046 / 类型越界
//     ATT-1047 / 地点重名 ATT-1053 / WiFi 同 MAC ATT-1055 / 节假日日期唯一 ATT-1056 /
//     特殊日期唯一 ATT-1058 一律原句上屏。
// 轨口径照 attendance.ts 同律 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type TableSortState } from '@/biz/tableFilter'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, makeBoot, trimText, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { ATTENDANCE_API_ON, type AttendancePage } from '@/data/attendance'
import { SHIFT_TYPES, HOLIDAY_TYPES, SPECIAL_DAY_TYPES } from './attendanceconfigVocab'

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 enums 实装) ────

/** 班次类型码 (AttendanceShiftTypeEnum: 1 工作班 / 2 休息班; 休息班 = 排班日不出勤, 时刻段全空) */

/** 班次行 (AttendanceShiftView; V220 企微式上班区间+午休, workHours 服务端折算小时一位小数, span 连写词面) */
export interface AttendanceShiftRow {
  id: string
  name: string
  shiftType: number
  shiftTypeText: string
  workStart: string
  workEnd: string
  restStart: string
  restEnd: string
  cardStart: string
  cardEnd: string
  graceMinutes: number
  workHours: number
  span: string
  color: string
  isDefault: boolean
  createdAt: string
}

/** 全局节假日行 (AttendanceHolidayView; 日期 yyyy-MM-dd, 类型 1休/2班) */
export interface AttendanceHolidayRow {
  id: string
  holidayDate: string
  dayType: number
  dayTypeText: string
  name: string
  createdAt: string
}

/** 打卡地点行 (AttendanceCardPointView) */
export interface AttendanceCardPointRow {
  id: string
  name: string
  addressName: string
  cardRangeM: number
  longitude: string
  latitude: string
  /** 组织工作地点引用 (V297 联动; 空串 = 未挂工作地点) */
  workPlaceId: string
  createdAt: string
}

/** 打卡 WiFi 行 (AttendanceCardWifiView) */
export interface AttendanceCardWifiRow {
  id: string
  ssid: string
  mac: string
  /** 所属打卡点引用 (V297 一地点多 WiFi; 空串 = 未挂点) */
  cardPointId: string
  createdAt: string
}

/** 组级特殊日期行 (AttendanceSpecialDayView) */
export interface AttendanceSpecialDayRow {
  id: string
  groupId: string
  specialDate: string
  dayType: number
  dayTypeText: string
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const ATT_SHIFTS = reactive<AttendancePage<AttendanceShiftRow>>({ rows: [], total: 0, page: 1, size: 20 })
/** 班次候选台账 (GET /api/attendance/shifts/options = 全站班次下拉唯一数据源, 数据源单源刀;
 *  全行视图随行 —— 排班格取色/设班取时段都要, 组弹窗/设班/排班计划三弹窗打开即拉) */
export const SHIFT_OPTIONS = reactive<AttendanceShiftRow[]>([])
/** 全局节假日按年台账 (不分页, year 切换即整页换水) */
export const ATT_HOLIDAYS = reactive<{ year: string; rows: AttendanceHolidayRow[] }>({ year: '', rows: [] })
export const ATT_CARD_POINTS = reactive<AttendancePage<AttendanceCardPointRow>>({ rows: [], total: 0, page: 1, size: 20 })
export const ATT_CARD_WIFIS = reactive<AttendancePage<AttendanceCardWifiRow>>({ rows: [], total: 0, page: 1, size: 20 })
/** 打卡地点候选台账 (GET /api/attendance/card-points/options = 打卡方式选择唯一数据源, 数据源单源刀) */
export const CARD_POINT_OPTIONS = reactive<AttendanceCardPointRow[]>([])
/** 打卡 WiFi 候选台账 (GET /api/attendance/card-wifis/options, 同上口径) */
export const CARD_WIFI_OPTIONS = reactive<AttendanceCardWifiRow[]>([])

/** mock 轨演示行 (自助打卡双轨面, 随 fetchCardPointOptions/fetchCardWifiOptions 从 selfAttendance 迁入;
 *  [演示] 前缀 + 9001 假 id 段, 字段形状与真轨行同源) */
const DEMO_CARD_POINT_OPTIONS: AttendanceCardPointRow[] = [
  { id: '9001', name: '[演示] 总部园区 A 座', addressName: '北京市朝阳区示范路 88 号 A 座 1F', cardRangeM: 200, longitude: '116.486200', latitude: '39.914500', workPlaceId: '', createdAt: '2026-10-25 09:00:00' },
  { id: '9002', name: '[演示] 望京分部办公区', addressName: '北京市朝阳区望京东路 6 号 12F', cardRangeM: 500, longitude: '116.489100', latitude: '39.996300', workPlaceId: '', createdAt: '2026-10-25 09:05:00' },
]
const DEMO_CARD_WIFI_OPTIONS: AttendanceCardWifiRow[] = [
  { id: '9001', ssid: '[演示] HROS-Office', mac: 'AA:BB:CC:01:02:03', cardPointId: '', createdAt: '2026-10-25 09:00:00' },
  { id: '9002', ssid: '[演示] HROS-Guest', mac: 'AA:BB:CC:04:05:06', cardPointId: '', createdAt: '2026-10-25 09:05:00' },
]

/** 打卡地点候选 (数据源单源刀): 真轨吃候选端点 (无分页无截断) 并落台账; mock 轨出 [演示] 行不发网络 */
const cardPointOptionsSeq = reqSeq()

export async function fetchCardPointOptions(): Promise<AttendanceCardPointRow[]> {
  if (!domainOn('attendance')) return DEMO_CARD_POINT_OPTIONS
  const my = cardPointOptionsSeq.next()
  const env = unwrap(await get<Envelope<{ rows?: unknown }>>('/attendance/card-points/options'), '读取打卡地点候选')
  const rows = (Array.isArray(env.rows) ? env.rows : []) as Record<string, unknown>[]
  const mapped = rows.map(toCardPointRow)
  if (cardPointOptionsSeq.isLatest(my)) CARD_POINT_OPTIONS.splice(0, CARD_POINT_OPTIONS.length, ...mapped) // 竞态守卫
  return mapped // 返回值照给调用方, 只是晚到不落共享台账
}

/** 打卡 WiFi 候选 (同上口径) */
const cardWifiOptionsSeq = reqSeq()

export async function fetchCardWifiOptions(): Promise<AttendanceCardWifiRow[]> {
  if (!domainOn('attendance')) return DEMO_CARD_WIFI_OPTIONS
  const my = cardWifiOptionsSeq.next()
  const env = unwrap(await get<Envelope<{ rows?: unknown }>>('/attendance/card-wifis/options'), '读取打卡 WiFi 候选')
  const rows = (Array.isArray(env.rows) ? env.rows : []) as Record<string, unknown>[]
  const mapped = rows.map(toCardWifiRow)
  if (cardWifiOptionsSeq.isLatest(my)) CARD_WIFI_OPTIONS.splice(0, CARD_WIFI_OPTIONS.length, ...mapped) // 竞态守卫
  return mapped // 返回值照给调用方, 只是晚到不落共享台账
}

// 写成功后按「最近一次查询」重拉 —— 模块级记一笔, 视图不必把 query 穿透每个写函数
export interface ConfigPageQuery {
  page: number; size: number; keyword?: string; colFilters?: ColumnFilterMap; sort?: TableSortState
}
let lastShiftQuery: ConfigPageQuery = { page: 1, size: 20 }
let lastPointQuery: ConfigPageQuery = { page: 1, size: 20 }
let lastWifiQuery: ConfigPageQuery = { page: 1, size: 20 }
let lastHolidayYear = ''

function configPageQs(q: ConfigPageQuery): string {
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  const kw = trimText(q.keyword)
  if (kw) params.set('keyword', kw)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  return params.toString()
}

// ──── 行归一化 (照 attendance.ts 同款小样板: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function boolOr(v: unknown, fallback: boolean): boolean {
  if (typeof v === 'boolean') return v
  if (v === 'true') return true
  if (v === 'false') return false
  return fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toShiftRow(r: Record<string, unknown>): AttendanceShiftRow {
  return {
    id: text(r.id),
    name: text(r.name),
    shiftType: intOr(r.shiftType, SHIFT_TYPES.work),
    shiftTypeText: text(r.shiftTypeText),
    workStart: text(r.workStart),
    workEnd: text(r.workEnd),
    restStart: text(r.restStart),
    restEnd: text(r.restEnd),
    cardStart: text(r.cardStart),
    cardEnd: text(r.cardEnd),
    graceMinutes: intOr(r.graceMinutes, 0),
    workHours: intOr(r.workHours, 0),
    span: text(r.span),
    color: text(r.color),
    isDefault: boolOr(r.isDefault, false),
    createdAt: text(r.createdAt),
  }
}

function toHolidayRow(r: Record<string, unknown>): AttendanceHolidayRow {
  return {
    id: text(r.id),
    holidayDate: text(r.holidayDate),
    dayType: intOr(r.dayType, HOLIDAY_TYPES.off),
    dayTypeText: text(r.dayTypeText),
    name: text(r.name),
    createdAt: text(r.createdAt),
  }
}

function toCardPointRow(r: Record<string, unknown>): AttendanceCardPointRow {
  return {
    id: text(r.id),
    name: text(r.name),
    addressName: text(r.addressName),
    cardRangeM: intOr(r.cardRangeM, 0),
    longitude: text(r.longitude),
    latitude: text(r.latitude),
    workPlaceId: text(r.workPlaceId),
    createdAt: text(r.createdAt),
  }
}

function toCardWifiRow(r: Record<string, unknown>): AttendanceCardWifiRow {
  return {
    id: text(r.id),
    ssid: text(r.ssid),
    mac: text(r.mac),
    cardPointId: text(r.cardPointId),
    createdAt: text(r.createdAt),
  }
}

function toSpecialDayRow(r: Record<string, unknown>): AttendanceSpecialDayRow {
  return {
    id: text(r.id),
    groupId: text(r.groupId),
    specialDate: text(r.specialDate),
    dayType: intOr(r.dayType, SPECIAL_DAY_TYPES.off),
    dayTypeText: text(r.dayTypeText),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图写反馈走 submitWithToast) ────

/** 分页壳统一展开 (shifts/card-points/card-wifis 同款 data.rows = {total,page,size,rows[]}) */
function fillPage<T>(target: AttendancePage<T>, shell: { rows?: Record<string, unknown> }, rows: T[], q: { page: number; size: number }): void {
  const pageShell = shell.rows ?? {}
  target.rows = rows
  target.total = intOr(pageShell.total, 0)
  target.page = intOr(pageShell.page, q.page)
  target.size = intOr(pageShell.size, q.size)
}

/** 班次分页 (考勤组弹窗下拉吃全量: size 顶到后端 200 上限, 演示量级一页兜住) */
const shiftsSeq = reqSeq()

export async function loadAttendanceShifts(q: ConfigPageQuery): Promise<void> {
  lastShiftQuery = { ...q }
  const my = shiftsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/shifts?${configPageQs(q)}`), '读取班次')
  if (!shiftsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  fillPage(ATT_SHIFTS, shell, (listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toShiftRow), q)
}

/** 全局节假日按年台账 (year 空 = 后端当年口径; 切年即重拉) */
const holidaysSeq = reqSeq()

export async function loadAttendanceHolidays(year: string): Promise<void> {
  lastHolidayYear = year
  const my = holidaysSeq.next()
  const params = new URLSearchParams()
  const y = trimText(year)
  if (y) params.set('year', y)
  const qs = params.toString()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/holidays${qs ? `?${qs}` : ''}`), '读取节假日')
  if (!holidaysSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const view = shell.rows ?? {}
  ATT_HOLIDAYS.year = text(view.year) || year
  ATT_HOLIDAYS.rows = (listOf<Record<string, unknown>>(view.rows) ?? []).map(toHolidayRow)
}

/** 打卡地点分页 */
const cardPointsSeq = reqSeq()

export async function loadAttendanceCardPoints(q: ConfigPageQuery): Promise<void> {
  lastPointQuery = { ...q }
  const my = cardPointsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/card-points?${configPageQs(q)}`), '读取打卡地点')
  if (!cardPointsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  fillPage(ATT_CARD_POINTS, shell, (listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toCardPointRow), q)
}

/** 打卡 WiFi 分页 */
const cardWifisSeq = reqSeq()

export async function loadAttendanceCardWifis(q: ConfigPageQuery): Promise<void> {
  lastWifiQuery = { ...q }
  const my = cardWifisSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/card-wifis?${configPageQs(q)}`), '读取打卡 WiFi')
  if (!cardWifisSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  fillPage(ATT_CARD_WIFIS, shell, (listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toCardWifiRow), q)
}

/** 组级特殊日期按组台账 (抽屉打开时拉; 判定优先级: 特殊日期 > 全局节假日 > 工作日位图) */
export async function fetchAttendanceSpecialDays(groupId: string): Promise<AttendanceSpecialDayRow[]> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/group/special-days?groupId=${encodeURIComponent(groupId)}`), '读取特殊日期')
  const view = shell.rows ?? {}
  return (listOf<Record<string, unknown>>(view.rows) ?? []).map(toSpecialDayRow)
}

// ──── 换水单飞 (helpers.makeBoot): 四本配置台账一起灌 (量级小, 打开页即全量换水) ────

const attendanceConfigBoot = makeBoot(ATTENDANCE_API_ON, async () => {
  await Promise.all([
    loadAttendanceShifts(lastShiftQuery),
    loadAttendanceHolidays(lastHolidayYear),
    loadAttendanceCardPoints(lastPointQuery),
    loadAttendanceCardWifis(lastWifiQuery),
  ])
}, 'attendance')
export const ensureAttendanceConfigBoot = attendanceConfigBoot.boot

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/** 写成功后重拉对应台账 (组特殊日期由抽屉自己刷新) */
async function refreshShiftPage(): Promise<void> {
  await loadAttendanceShifts(lastShiftQuery)
}
async function refreshPointPage(): Promise<void> {
  await loadAttendanceCardPoints(lastPointQuery)
}
async function refreshWifiPage(): Promise<void> {
  await loadAttendanceCardWifis(lastWifiQuery)
}
async function refreshHolidayYear(): Promise<void> {
  await loadAttendanceHolidays(lastHolidayYear)
}

/**
 * 新增/编辑班次 (id 空 = 新增; V220 企微式「上班区间+午休」)。前端做名称/上班区间/午休必配
 * 薄预检; 时刻 HH:mm 闸 (ATT-1003)/名称唯一 (ATT-1045)/工时折算 (ATT-1048)/午休越界
 * (ATT-1005) 后端闸, 拒因原句上屏。休息班不传任何时刻段 (排班日不出勤语义);
 * 可打卡时段缺省 04:00~03:59 (card_end ≤ card_start = 次日语义)。
 */
export interface AttendanceShiftForm {
  id: string
  name: string
  shiftType: number
  workStart: string
  workEnd: string
  restStart: string
  restEnd: string
  cardStart: string
  cardEnd: string
  graceMinutes: number
  color: string
  isDefault: boolean
}

export async function saveAttendanceShift(form: AttendanceShiftForm): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存班次')
  const name = form.name.trim()
  if (!name) throw new Error('班次名称为必填')
  if (!(form.graceMinutes >= 0 && form.graceMinutes <= 120)) throw new Error('迟到宽限须为 0~120 的整数')
  const rest = form.shiftType === SHIFT_TYPES.rest
  if (!rest) {
    if (!form.workStart) throw new Error('上班时间为必填')
    if (!form.workEnd) throw new Error('下班时间为必填')
    if (!form.restStart || !form.restEnd) throw new Error('午休开始与结束时间为必填')
  }
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    name,
    shiftType: form.shiftType,
    workStart: rest ? undefined : form.workStart,
    workEnd: rest ? undefined : form.workEnd,
    restStart: rest || !form.restStart ? undefined : form.restStart,
    restEnd: rest || !form.restEnd ? undefined : form.restEnd,
    cardStart: form.cardStart || undefined,
    cardEnd: form.cardEnd || undefined,
    graceMinutes: form.graceMinutes,
    color: form.color.trim() || undefined,
    isDefault: form.isDefault,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/shift/save', body), '保存班次')
  await refreshShiftPage()
}

/** 删除班次 (仍被考勤组挂接整次拒 ATT-1046 原句上屏) */
export async function deleteAttendanceShift(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除班次')
  unwrapVoid(await post<Envelope<null>>('/attendance/shift/delete', { id }), '删除班次')
  await refreshShiftPage()
}

/**
 * 新增/编辑全局节假日 (id 空 = 新增; holidayDate yyyy-MM-dd 未删行内唯一, 重复新增 ATT-1056)。
 * 演示种子只含休日, 调休班日由本端点维护。
 */
export interface AttendanceHolidayForm {
  id: string
  holidayDate: string
  dayType: number
  name: string
}

export async function saveAttendanceHoliday(form: AttendanceHolidayForm): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存节假日')
  if (!form.holidayDate) throw new Error('日期为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    holidayDate: form.holidayDate,
    dayType: form.dayType,
    name: form.name.trim() || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/holiday/save', body), '保存节假日')
  await refreshHolidayYear()
}

/** 删除节假日 (查无 ATT-1057; 逻辑删) */
export async function deleteAttendanceHoliday(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除节假日')
  unwrapVoid(await post<Envelope<null>>('/attendance/holiday/delete', { id }), '删除节假日')
  await refreshHolidayYear()
}

/**
 * 新增/编辑打卡地点 (id 空 = 新增; 名称唯一 ATT-1053)。必填链照取证口径:
 * name/address_name/card_range/longitude/latitude。
 */
export interface AttendanceCardPointForm {
  id: string
  name: string
  addressName: string
  cardRangeM: number
  longitude: string
  latitude: string
  workPlaceId: string
}

export async function saveAttendanceCardPoint(form: AttendanceCardPointForm): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存打卡地点')
  const name = form.name.trim()
  if (!name) throw new Error('地点名称为必填')
  if (!form.addressName.trim()) throw new Error('详细地址为必填')
  if (!(form.cardRangeM > 0)) throw new Error('有效范围须大于 0 米')
  if (!form.longitude.trim()) throw new Error('经度为必填')
  if (!form.latitude.trim()) throw new Error('纬度为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    name,
    addressName: form.addressName.trim(),
    cardRangeM: form.cardRangeM,
    longitude: form.longitude.trim(),
    latitude: form.latitude.trim(),
    workPlaceId: form.workPlaceId || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/card-point/save', body), '保存打卡地点')
  await refreshPointPage()
}

/** 删除打卡地点 (查无 ATT-1052) */
export async function deleteAttendanceCardPoint(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除打卡地点')
  unwrapVoid(await post<Envelope<null>>('/attendance/card-point/delete', { id }), '删除打卡地点')
  await refreshPointPage()
}

/** 新增/编辑打卡 WiFi (id 空 = 新增; ssid+mac 未删行内唯一 ATT-1055) */
export interface AttendanceCardWifiForm {
  id: string
  ssid: string
  mac: string
  cardPointId: string
}

export async function saveAttendanceCardWifi(form: AttendanceCardWifiForm): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存打卡 WiFi')
  if (!form.ssid.trim()) throw new Error('WiFi 名称 (SSID) 为必填')
  if (!form.mac.trim()) throw new Error('MAC 地址为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    ssid: form.ssid.trim(),
    mac: form.mac.trim(),
    cardPointId: form.cardPointId || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/card-wifi/save', body), '保存打卡 WiFi')
  await refreshWifiPage()
}

/** 删除打卡 WiFi (查无 ATT-1054) */
export async function deleteAttendanceCardWifi(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除打卡 WiFi')
  unwrapVoid(await post<Envelope<null>>('/attendance/card-wifi/delete', { id }), '删除打卡 WiFi')
  await refreshWifiPage()
}


/**
 * 新增/编辑组级特殊日期 (id 空 = 新增; groupId + specialDate 未删行内唯一 ATT-1058)。
 * dayType 1 无需打卡 (当日按休处理) / 2 需打卡 (调休上班语义)。
 */
interface AttendanceSpecialDayForm {
  id: string
  groupId: string
  specialDate: string
  dayType: number
}

export async function saveAttendanceSpecialDay(form: AttendanceSpecialDayForm): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存特殊日期')
  if (!form.groupId) throw new Error('缺少考勤组')
  if (!form.specialDate) throw new Error('日期为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    groupId: form.groupId,
    specialDate: form.specialDate,
    dayType: form.dayType,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/group/special/save', body), '保存特殊日期')
}

/** 删除组级特殊日期 (查无 ATT-1059) */
export async function deleteAttendanceSpecialDay(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除特殊日期')
  unwrapVoid(await post<Envelope<null>>('/attendance/group/special/delete', { id }), '删除特殊日期')
}

// ──── 展示派生辅助 (色档单源留 data 层, 视图不重复造; 红线 A3) ────

/** 班次类型徽标色档 (内嵌 badge 可用 *-soft): 工作班 = up 实义, 休息班 = mute */
export function shiftTypeBadge(code: number): string {
  return code === SHIFT_TYPES.work ? 'up' : 'mute'
}

/** 节假日类型徽标色档: 休 = info, 班 = warn (调休上班是值得注意的日子); 文案一律吃后端 dayTypeText */
export function holidayTypeBadge(code: number): string {
  return code === HOLIDAY_TYPES.off ? 'info' : 'warn'
}

// ──── 排班与周期计划 (V148 刀4; 真轨 8113 报文核对) ────
// 读 GET /api/attendance/schedules?from&to&groupId&employeeId (data.rows = {rows[]}; from 缺省本周一,
//   to 缺省 from+6)、GET /api/attendance/schedule-plans?groupId (data.rows = {rows[]});
// 写 POST /api/attendance/schedule/set (shiftId 空 = 清班, 回处理格数; 组闸: 非排班制组拒 ATT-1077
//   原句)、schedule-plan/save (shiftSeq 传 JSON 字符串, 休位 "0", 7 位且班次存在闸 ATT-1076;
//   data = 计划 id 字符串)、schedule-plan/delete、schedule-plan/run (weeks 1~8 缺省 2,
//   data = 物化格数)。shiftSeq 读侧回 (string|null)[7] (休位 null; 班次 id 经 Jackson 序列化成字符串)。

/** 排班来源码 (排班行怎么来的: 1 手动 / 2 周期铺排 / 3 调换班; 文案单源 = 后端 sourceText) */
const SCHEDULE_SOURCES = { manual: 1, plan: 2, swap: 3 } as const

/** 排班行 (AttendanceScheduleView; 一人一日一行, 清班即删行) */
export interface AttendanceSchedRow {
  id: string
  employeeId: string
  employeeName: string
  workDate: string
  shiftId: string
  shiftName: string
  /** 班次连写时段词面 (随行带出, 格子悬浮提示用) */
  shiftSpan: string
  groupId: string
  source: number
  sourceText: string
}

/** 周期计划行 (AttendanceSchedulePlanView; shiftSeq 周一起 7 位, null = 休) */
export interface AttendancePlanRow {
  id: string
  groupId: string
  groupName: string
  name: string
  shiftSeq: (string | null)[]
  startDate: string
  enabled: boolean
}

/** 周期计划新增/编辑表单 (shiftSeq null = 休; save 折 JSON 字符串以 "0" 占休位) */
export interface AttendancePlanForm {
  id: string
  groupId: string
  name: string
  shiftSeq: (string | null)[]
  startDate: string
  enabled: boolean
}

export const ATT_SCHEDULES = reactive<AttendanceSchedRow[]>([])
/** 周期计划按组台账 (组筛选切换即整表换水) */
export const ATT_SCHEDULE_PLANS = reactive<AttendancePlanRow[]>([])

// 写成功后按「最近一次查询」重拉 —— 模块级记一笔 (照本文件台账同款小样板)
let lastScheduleQuery = { from: '', to: '', groupId: '', employeeId: '' }
let lastPlanGroupId = ''

function toSchedRow(r: Record<string, unknown>): AttendanceSchedRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    workDate: text(r.workDate),
    shiftId: text(r.shiftId),
    shiftName: text(r.shiftName),
    shiftSpan: text(r.shiftSpan),
    groupId: text(r.groupId),
    source: intOr(r.source, SCHEDULE_SOURCES.manual),
    sourceText: text(r.sourceText),
  }
}

function toPlanRow(r: Record<string, unknown>): AttendancePlanRow {
  return {
    id: text(r.id),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    name: text(r.name),
    shiftSeq: (listOf<unknown>(r.shiftSeq) ?? []).slice(0, 7).map((x) => {
      const s = text(x)
      return !s || s === '0' ? null : s
    }),
    startDate: text(r.startDate),
    enabled: boolOr(r.enabled, true),
  }
}

/** yyyy-MM-dd → 所在周周一 (排班表周切换锚点; 纯字符串拆装不吃时区漂移, 照 monthBoundsOf 同款) */
const schedulesSeq = reqSeq()

export async function loadAttendanceSchedules(q: { from?: string; to?: string; groupId?: string; employeeId?: string }): Promise<void> {
  lastScheduleQuery = { from: q.from ?? '', to: q.to ?? '', groupId: q.groupId ?? '', employeeId: q.employeeId ?? '' }
  const my = schedulesSeq.next()
  const params = new URLSearchParams()
  if (q.from) params.set('from', q.from)
  if (q.to) params.set('to', q.to)
  if (q.groupId) params.set('groupId', q.groupId)
  if (q.employeeId) params.set('employeeId', q.employeeId)
  const qs = params.toString()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/schedules${qs ? `?${qs}` : ''}`), '读取排班表')
  if (!schedulesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ATT_SCHEDULES.splice(0, ATT_SCHEDULES.length,
    ...(listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toSchedRow))
}

/** 周期计划按组读 (groupId 空串 = 全部组; 记住 groupId 供写后重拉) */
const schedulePlansSeq = reqSeq()

export async function loadAttendanceSchedulePlans(groupId: string): Promise<void> {
  lastPlanGroupId = groupId
  const my = schedulePlansSeq.next()
  const qs = groupId ? `?groupId=${encodeURIComponent(groupId)}` : ''
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/schedule-plans${qs}`), '读取周期计划')
  if (!schedulePlansSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ATT_SCHEDULE_PLANS.splice(0, ATT_SCHEDULE_PLANS.length,
    ...(listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toPlanRow))
}

/** 排班请假覆盖台账 (V149: 已批假单×区间, 网格「请假显假种」单源) */
export const ATT_SCHEDULE_LEAVES = reactive<AttendanceSchedLeaveRow[]>([])

export interface AttendanceSchedLeaveRow {
  employeeId: string
  leaveType: number
  leaveTypeText: string
  startDate: string
  endDate: string
}

function toSchedLeaveRow(r: Record<string, unknown>): AttendanceSchedLeaveRow {
  return {
    employeeId: text(r.employeeId),
    leaveType: intOr(r.leaveType, 0),
    leaveTypeText: text(r.leaveTypeText),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
  }
}

/** 请假覆盖读 (from/to 必传; 全量行, 组过滤由视图按成员收敛) */
const scheduleLeavesSeq = reqSeq()

export async function loadAttendanceScheduleLeaves(q: { from: string; to: string }): Promise<void> {
  const my = scheduleLeavesSeq.next()
  const params = new URLSearchParams({ from: q.from, to: q.to })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/schedule-leaves?${params}`), '读取请假覆盖')
  if (!scheduleLeavesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ATT_SCHEDULE_LEAVES.splice(0, ATT_SCHEDULE_LEAVES.length,
    ...(listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map(toSchedLeaveRow))
}

/**
 * 设班/清班 (shiftId 空 = 清班; 区间建议至多 7 天由后端口径管)。组闸拒因 ATT-1077 原句上屏
 * (「考勤组 X 非排班班制，不支持排班」), 员工未挂组 ATT-1033 同样原句上屏。回处理格数。
 */
export async function setAttendanceSchedule(input: { employeeId: string; startDate: string; endDate?: string; shiftId?: string }): Promise<number> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '排班')
  if (!input.employeeId) throw new Error('缺少员工')
  if (!input.startDate) throw new Error('开始日期为必填')
  const body: Record<string, unknown> = {
    employeeId: input.employeeId,
    startDate: input.startDate,
    endDate: input.endDate || undefined,
    shiftId: input.shiftId || undefined,
  }
  const cells = intOr(unwrap(await post<Envelope<unknown>>('/attendance/schedule/set', body), '排班'), 0)
  await loadAttendanceSchedules(lastScheduleQuery)
  return cells
}

/**
 * 新增/编辑周期计划 (id 空 = 新增)。前端只做组/名称/起始日期/7 位序列的薄预检;
 * 序列 7 位且班次存在 (ATT-1076)/组为排班制 (ATT-1077) 以后端闸为准, 拒因原句上屏。回计划 id。
 */
export async function saveAttendancePlan(form: AttendancePlanForm): Promise<string> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存周期计划')
  if (!form.groupId) throw new Error('考勤组为必填')
  const name = form.name.trim()
  if (!name) throw new Error('计划名称为必填')
  if (!form.startDate) throw new Error('生效周起始日期为必填')
  if (form.shiftSeq.length !== 7) throw new Error('周序列须为 7 位（周一~周日）')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    groupId: form.groupId,
    name,
    shiftSeq: JSON.stringify(form.shiftSeq.map((s) => s || '0')),
    startDate: form.startDate,
    enabled: form.enabled,
  }
  const id = text(unwrap(await post<Envelope<unknown>>('/attendance/schedule-plan/save', body), '保存周期计划'))
  await loadAttendanceSchedulePlans(lastPlanGroupId)
  return id
}

/** 删除周期计划 (查无原句上屏; 已铺排出的排班不受影响) */
export async function deleteAttendancePlan(id: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '删除周期计划')
  if (!id) throw new Error('缺少计划 id')
  unwrapVoid(await post<Envelope<null>>('/attendance/schedule-plan/delete', { id, weeks: null }), '删除周期计划')
  await loadAttendanceSchedulePlans(lastPlanGroupId)
}

/** 铺排周期计划 (weeks 1~8, 缺省 2; data = 物化格数, 已设班的日子会被覆盖) */
export async function runAttendancePlan(id: string, weeks?: number): Promise<number> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '铺排周期计划')
  if (!id) throw new Error('缺少计划 id')
  const body: Record<string, unknown> = weeks ? { id, weeks } : { id }
  const cells = intOr(unwrap(await post<Envelope<unknown>>('/attendance/schedule-plan/run', body), '铺排周期计划'), 0)
  await loadAttendanceSchedulePlans(lastPlanGroupId)
  return cells
}

/** 班次色词 → 徽标色档 (班次库 color 是自由词, 只收设计令牌词, 不认识的回落素牌不猜色) */
const CHIP_TOKENS: readonly string[] = ['up', 'info', 'warn', 'down', 'mute', 'teal']
export function shiftChipBadge(color: string): string {
  const w = color.trim()
  return CHIP_TOKENS.includes(w) ? w : ''
}

/** 班次候选换水 (数据源单源刀): 消费弹窗/页签打开即重拉 (D4②), 无分页无截断 */
const shiftOptionsSeq = reqSeq()

export async function loadShiftOptions(): Promise<void> {
  if (!ATTENDANCE_API_ON) return
  const my = shiftOptionsSeq.next()
  const env = unwrap(await get<Envelope<{ rows?: unknown }>>('/attendance/shifts/options'), '读取班次候选')
  const rows = listOf<Record<string, unknown>>(env.rows) ?? []
  if (!shiftOptionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SHIFT_OPTIONS.splice(0, SHIFT_OPTIONS.length, ...rows.map(toShiftRow))
}

/** 班次 id → 班次行 (排班格取色/取时段; 吃 SHIFT_OPTIONS 候选台账, 未拉到出 undefined) */
export function findShift(id: string): AttendanceShiftRow | undefined {
  return SHIFT_OPTIONS.find((s) => s.id === id)
}

/** 周序列摘要 (「早晚早晚早休休」式拼词): 休位出「休」, 班次位出班次名 (名册吃 ATT_SHIFTS 台账) */
export function planSeqText(seq: (string | null)[]): string {
  return seq.map((id) => (id ? findShift(id)?.name ?? '—' : '休')).join('')
}


// ──── 子模块转发 (刀D3 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export {
  SHIFT_TYPES, SHIFT_TYPE_OPTIONS, ATTENDANCE_GROUP_TYPES, ATTENDANCE_TYPE_OPTIONS,
  attendanceTypeDegraded, HOLIDAY_TYPES, HOLIDAY_TYPE_OPTIONS, SPECIAL_DAY_TYPES,
  SPECIAL_DAY_TYPE_OPTIONS, mondayOf, addDays, monthDaysOf, shiftMonth, isWeekend, weekdayCharOf,
} from './attendanceconfigVocab'

