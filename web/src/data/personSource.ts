// 人员候选单源 (2026-11-15 刀1 选人统一): GET /api/approval/candidates = 账号快照 × 绑定
// 档案投影 (停用行照出 enabled=false 前端滤; 已删/演示前缀后端已排除), 与审批人候选
// (approvalLists 的全账号启用视图) 同端点两视图 —— 旧 personnel person/candidates 端点已退役。
// 两 id 域由本模块派生 (在册 = 绑定档案且 workStatus 1~3; 离职档案行两派生视图均不含,
// 全账号视图照出; 无档案绑定的账号 admin/供应商等不进两派生视图):
//   档案域 PERSON_ARCHIVE (值 = 员工档案 id, 在册绑定行全集): 考勤/薪酬/合同/负责人等按档案挂人的消费方;
//   账号域 PERSON_ACCOUNTS (值 = 账号 id, 在册绑定且账号启用子集): 任务指派/汇报对象/审批人等
//   按 sys_user id 挂人的消费方; nickname = displayName 显示名单源 (nickname 空白折档案名再折
//   用户名, SQL 单源; Proj/Customer 数据权限按显示名相等判取同键)。
// 守卫 tests/person-source.test.ts: 候选端点只许本模块与 approvalLists (approval 域消费方) 直摸。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { makeBoot, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

const PERSON_API_ON: boolean = domainOn('approval')

/** 候选行 (在册绑定行; userId = 账号 id, nickname = displayName 显示名单源) */
export interface PersonCandidateRow {
  employeeId: string
  empName: string
  departmentId: string
  departmentName: string
  userId: string
  nickname: string
  workStatus: number
  jobPositionId: string
  jobPositionName: string
}

/** 档案域台账 (值 = 员工档案 id; 在册绑定行全集) */
export const PERSON_ARCHIVE = reactive<PersonCandidateRow[]>([])
/** 账号域台账 (值 = 账号 id; 在册绑定且账号启用子集) */
export const PERSON_ACCOUNTS = reactive<PersonCandidateRow[]>([])

const text = (v: unknown): string => (v === null || v === undefined ? '' : String(v))
const intOr = (v: unknown, fallback: number): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}

/** 在册判定 (绑定档案且 workStatus 1~3; 离职档案/无档案绑定行不进两派生视图) */
const onDuty = (r: Record<string, unknown>): boolean => {
  const ws = intOr(r.workStatus, -1)
  return text(r.employeeId) !== '' && ws >= 1 && ws <= 3
}

/** 服务端候选行 → 本模块行 (Long 键全局序列化成字符串; id 列即账号 userId) */
function toRow(r: Record<string, unknown>): PersonCandidateRow {
  return {
    employeeId: text(r.employeeId),
    empName: text(r.empName),
    departmentId: text(r.departmentId),
    departmentName: text(r.departmentName),
    userId: text(r.id),
    nickname: text(r.displayName),
    workStatus: intOr(r.workStatus, -1),
    jobPositionId: text(r.jobPositionId),
    jobPositionName: text(r.jobPositionName),
  }
}

/** 候选换水 (单飞走 makeBoot; 失败显式落 BOOT_ERRORS[personCandidates], 旧名单留原地兜底) */
const personCandidatesSeq = reqSeq()

export async function loadPersonCandidates(): Promise<void> {
  const my = personCandidatesSeq.next()
  const shell = unwrap(
    await get<Envelope<{ rows?: Record<string, unknown>[] }>>('/approval/candidates'),
    '读取人员候选')
  if (!personCandidatesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  const onDutyRows = rows.filter(onDuty)
  PERSON_ARCHIVE.splice(0, PERSON_ARCHIVE.length, ...onDutyRows.map(toRow))
  PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length,
    ...onDutyRows.filter((r) => r.enabled !== false).map(toRow))
}

const personBoot = makeBoot(PERSON_API_ON, loadPersonCandidates, 'personCandidates')
/** 打开即拉 (D4②): 单飞一次, 四旧源换水同吃这一份 */
export const ensurePersonBoot = personBoot.boot
