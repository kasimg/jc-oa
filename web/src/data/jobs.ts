// 定时任务管理数据层 (定时任务刀 2026-11-14): sysadmin「定时任务」页签的读写面。
// 端点 (server JobAdminController, 路径照 sysadmin 域扁平动词风格):
//   GET  /sysadmin/jobs                    任务列表 (cron/开关/参数/上次与下次触发)
//   GET  /sysadmin/job-runs?jobId=         执行历史 (后端按 id 倒序留最近 100 条)
//   POST /sysadmin/job-update              编辑 (cron/enabled/params 三字段独立更新, 缺省 = 不改, 改 cron 重算下次触发)
//   POST /sysadmin/job-run                 立即执行 (异步提交即返回, 结果进执行历史)
// 判码走 helpers 四件套 (红线 E11); 读面落模块级 reactive 台账, 写面回灌单行 (D4① 页内自闭环);
// mock 轨没有任务表可算, 显式报错不回落 (sysadmin 特别读同规)。
import { reactive } from 'vue'

import { get as apiGet, post as apiPost } from '@/api/http'
import { AUTH_API_ON } from '@/data/auth'
import { unwrap, unwrapRow, unwrapVoid, type Envelope } from '@/data/helpers'
import { reqSeq } from '@/utils/reqSeq'

export interface JobRow {
  id: number
  jobKey: string
  name: string
  description: string
  cron: string
  enabled: boolean
  params: string
  nextFireTime: string | null
  lastFireTime: string | null
  lastStatus: string | null
}

export interface JobRunRow {
  id: number
  triggerType: 'schedule' | 'manual'
  status: 'success' | 'fail' | 'skipped' | 'missed'
  startedAt: string
  durationMs: number
  errorBrief: string | null
}

/** 编辑补丁: 三字段独立更新, 缺省 = 不改 (后端同语义, null 不落库) */
interface JobPatch {
  cron?: string
  enabled?: boolean
  params?: string
}

/** 执行结果码 (状态比较引常量键, 红线 A8 同规) */
export const JOB_RUN_STATUS = {
  success: 'success',
  fail: 'fail',
  skipped: 'skipped',
  missed: 'missed',
} as const

/** 触发方式 / 执行结果 → 界面文案 (标签映射单源住 data 层, 红线 A3) */
export const JOB_TRIGGER_LABELS: Record<string, string> = { schedule: '定时', manual: '手动' }
export const JOB_RUN_STATUS_LABELS: Record<string, string> = {
  success: '成功',
  fail: '失败',
  skipped: '跳过',
  missed: '错过',
}

/** 结果码 → 文案; 未知码原样回 (不替后端编词), 空回 — */
export function jobStatusText(status: string | null): string {
  if (!status) return '—'
  return JOB_RUN_STATUS_LABELS[status] ?? status
}

/** 结果码 → badge 色档 (OaTable tone 注入单源; 空 = 灰牌) */
export function jobStatusTone(status: string | null): string {
  if (status === JOB_RUN_STATUS.success) return 'up'
  if (status === JOB_RUN_STATUS.fail) return 'down'
  if (status === JOB_RUN_STATUS.skipped) return 'mute'
  if (status === JOB_RUN_STATUS.missed) return 'warn'
  return ''
}

/** op-log-cleanup 参数 jsonb 的单源构造 (后端 OpLogCleanupParams(int retainDays) 同形):
 *  保留天数必须是正整数 —— <=0 后端会静默回落 180, 前端先说破, 免「填了 0 结果按 180 跑」的误会。 */
export function opLogCleanupParamsOf(retainDays: number): string {
  if (!Number.isFinite(retainDays) || retainDays < 1) throw new Error('保留天数必须是大于 0 的整数')
  return JSON.stringify({ retainDays: Math.floor(retainDays) })
}

/** 任务列表台账 (页签 computed 原地读, 换水不换引用 —— 契约同 sysadmin 三表) */
export const SYS_JOBS = reactive<JobRow[]>([])

/** 执行历史台账 (抽屉打开即重拉, D4② 消费点即拉) */
export const SYS_JOB_RUNS = reactive<JobRunRow[]>([])

const jobsSeq = reqSeq()
const runsSeq = reqSeq()

const MSG_API_OFF = '定时任务管理需要连接后端（mock 轨未提供）'
const MSG_JOB_GONE = '这条任务不在了，刷新列表再看'

/** 后端 Long 全局序列化成字符串出参, 本层收数后折数字 (照 sysadmin.ts `Number(row.id)` 同规) */
function toJobRow(row: JobRow): JobRow {
  return { ...row, id: Number(row.id) }
}

function toRunRow(row: JobRunRow): JobRunRow {
  return { ...row, id: Number(row.id), durationMs: Number(row.durationMs) || 0 }
}

/** 读: 任务列表; 落台账并返回同一批行 */
export async function loadJobs(): Promise<JobRow[]> {
  if (!AUTH_API_ON) throw new Error(MSG_API_OFF)
  const my = jobsSeq.next()
  const env = await apiGet<Envelope<{ rows?: JobRow[] }>>('/sysadmin/jobs')
  const rows = (unwrap(env, '读取定时任务').rows ?? []).map(toJobRow)
  if (!jobsSeq.isLatest(my)) return rows // 竞态守卫: 晚到响应不覆盖新台账
  SYS_JOBS.splice(0, SYS_JOBS.length, ...rows)
  return rows
}

/** 读: 某任务最近执行记录 (id 倒序); 换水前先清台账 (失败挂空表 + toast 警示, 不回落上一任务的旧记录) */
export async function loadJobRuns(jobId: number): Promise<JobRunRow[]> {
  if (!AUTH_API_ON) throw new Error(MSG_API_OFF)
  const my = runsSeq.next()
  SYS_JOB_RUNS.splice(0, SYS_JOB_RUNS.length)
  const env = await apiGet<Envelope<{ rows?: JobRunRow[] }>>(`/sysadmin/job-runs?jobId=${encodeURIComponent(String(jobId))}`)
  const rows = (unwrap(env, '读取执行历史').rows ?? []).map(toRunRow)
  if (!runsSeq.isLatest(my)) return rows // 竞态守卫: 晚到响应不覆盖新台账
  SYS_JOB_RUNS.splice(0, SYS_JOB_RUNS.length, ...rows)
  return rows
}

/** 写: 编辑任务; 返回整行并原地回灌台账 (D4① 写后自闭环) */
export async function saveJob(id: number, patch: JobPatch): Promise<JobRow> {
  if (!AUTH_API_ON) throw new Error(MSG_API_OFF)
  const cron = patch.cron === undefined ? undefined : patch.cron.trim()
  if (cron !== undefined && cron === '') throw new Error('cron 表达式不能为空')
  if (patch.params !== undefined && patch.params.trim() === '') throw new Error('任务参数不能为空')
  // 只传改动字段 (undefined 键被 JSON.stringify 丢弃, 后端 null = 不改)
  const env = await apiPost<Envelope<JobRow>>('/sysadmin/job-update', { id, ...patch, cron })
  const row = toJobRow(unwrapRow(env, '保存定时任务', MSG_JOB_GONE))
  const raw = SYS_JOBS.find((r) => r.id === row.id)
  if (raw) Object.assign(raw, row)
  else SYS_JOBS.unshift(row)
  return row
}

/** 写: 立即执行 (后端异步提交, 结果进执行历史) */
export async function runJobNow(id: number): Promise<void> {
  if (!AUTH_API_ON) throw new Error(MSG_API_OFF)
  const env = await apiPost<Envelope<null>>('/sysadmin/job-run', { id })
  unwrapVoid(env, '立即执行任务')
}
