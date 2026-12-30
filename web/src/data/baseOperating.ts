// 基地经营数据层 (V451 ticket 01):
//   GET /api/base-operating/bases       -> 可见已启用基地列表（基地切换器）
//   GET /api/base-operating/roster      -> 所选基地绑定组织及下级在职人员实时花名册（不含逐人工资）
//   GET /api/base-operating/user-scope  -> 账号基地访问范围配置视图
//   POST /api/base-operating/user-scope -> 保存账号基地访问范围（DEFAULT/SPECIFIED/ALL）
// 严守真轨 fail-closed：不回落 mock 种子，不放宽空 baseId。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

const BASE_OPERATING_API_ON: boolean = domainOn('baseOperating')
export const BASE_OPERATING_BOOT_TAG = 'baseOperating'

export interface OperatingBaseOption {
  id: string
  deptId: string
  code: string
  baseName: string
  status: number
  operatingEnabled: boolean
}

export interface OperatingRosterRow {
  empId: string
  empNo: string
  empName: string
  deptId: string
  deptName: string
  positionName: string
  workStatus: number
  workStatusText: string
  hireDate: string
  hasAccount: boolean
}

export type BaseScopeMode = 'DEFAULT' | 'SPECIFIED' | 'ALL'

export interface UserBaseScopeView {
  userId: number
  username: string
  nickname: string
  ownBaseId: string | null
  ownBaseName: string
  scopeMode: BaseScopeMode
  baseIds: string[]
  allBases: OperatingBaseOption[]
}

export const BASE_SCOPE_OPTIONS: readonly { v: BaseScopeMode; t: string }[] = [
  { v: 'DEFAULT', t: '默认（仅所属基地）' },
  { v: 'SPECIFIED', t: '指定基地（总部兼管指定基地）' },
  { v: 'ALL', t: '全部基地（总部兼管全部已启用基地）' },
]

export const OPERATING_BASES = reactive<OperatingBaseOption[]>([])
export const OPERATING_ROSTER = reactive<OperatingRosterRow[]>([])
const basesSeq = reqSeq()
const rosterSeq = reqSeq()

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function baseOptionOf(raw: Record<string, unknown>): OperatingBaseOption {
  return {
    id: text(raw.id),
    deptId: text(raw.deptId),
    code: text(raw.code),
    baseName: text(raw.baseName),
    status: num(raw.status),
    operatingEnabled: Boolean(raw.operatingEnabled),
  }
}

function rosterRowOf(raw: Record<string, unknown>): OperatingRosterRow {
  return {
    empId: text(raw.empId),
    empNo: text(raw.empNo),
    empName: text(raw.empName),
    deptId: text(raw.deptId),
    deptName: text(raw.deptName),
    positionName: text(raw.positionName),
    workStatus: num(raw.workStatus),
    workStatusText: text(raw.workStatusText),
    hireDate: text(raw.hireDate),
    hasAccount: Boolean(raw.hasAccount),
  }
}

function userScopeOf(raw: Record<string, unknown>): UserBaseScopeView {
  const rawAll = Array.isArray(raw.allBases) ? raw.allBases : []
  const rawIds = Array.isArray(raw.baseIds) ? raw.baseIds : []
  const modeRaw = text(raw.scopeMode)
  const scopeMode: BaseScopeMode = modeRaw === 'SPECIFIED' || modeRaw === 'ALL' ? modeRaw : 'DEFAULT'
  return {
    userId: num(raw.userId),
    username: text(raw.username),
    nickname: text(raw.nickname),
    ownBaseId: raw.ownBaseId == null ? null : text(raw.ownBaseId),
    ownBaseName: text(raw.ownBaseName),
    scopeMode,
    baseIds: rawIds.map((id) => text(id)).filter(Boolean),
    allBases: rawAll.map((item) => baseOptionOf((item ?? {}) as Record<string, unknown>)),
  }
}

export function workStatusBadge(workStatus: number): 'up' | 'warn' | 'mute' {
  if (workStatus === 2) return 'up'
  if (workStatus === 1 || workStatus === 3) return 'warn'
  return 'mute'
}

interface ReadShell {
  rows: Record<string, unknown>[]
}

/** 加载当前账号可见的已启用基地列表 */
export async function loadOperatingBases(): Promise<void> {
  if (!BASE_OPERATING_API_ON) return
  const seq = basesSeq.next()
  try {
    const env = await get<Envelope<ReadShell>>('/base-operating/bases')
    if (!basesSeq.isLatest(seq)) return
    const data = unwrap(env, '加载可见基地')
    const rows = Array.isArray(data.rows) ? data.rows.map(baseOptionOf) : []
    OPERATING_BASES.splice(0, OPERATING_BASES.length, ...rows)
    delete BOOT_ERRORS[BASE_OPERATING_BOOT_TAG]
  } catch (err) {
    if (!basesSeq.isLatest(seq)) return
    OPERATING_BASES.splice(0, OPERATING_BASES.length)
    BOOT_ERRORS[BASE_OPERATING_BOOT_TAG] = bootErrorText(err)
    logHydrate(BASE_OPERATING_BOOT_TAG, err)
  }
}

/** 加载选定基地实时在职花名册（空 baseId 显式报错，绝不放宽） */
export async function loadOperatingRoster(baseId: string, kw = ''): Promise<void> {
  if (!baseId) {
    OPERATING_ROSTER.splice(0, OPERATING_ROSTER.length)
    throw new Error('请先选择基地')
  }
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '加载基地花名册')
  const seq = rosterSeq.next()
  try {
    const qs = new URLSearchParams({ baseId })
    const trimmed = kw.trim()
    if (trimmed) qs.set('kw', trimmed)
    const env = await get<Envelope<ReadShell>>(`/base-operating/roster?${qs.toString()}`)
    if (!rosterSeq.isLatest(seq)) return
    const data = unwrap(env, '加载基地花名册')
    const rows = Array.isArray(data.rows) ? data.rows.map(rosterRowOf) : []
    OPERATING_ROSTER.splice(0, OPERATING_ROSTER.length, ...rows)
    delete BOOT_ERRORS[BASE_OPERATING_BOOT_TAG]
  } catch (err) {
    if (!rosterSeq.isLatest(seq)) return
    OPERATING_ROSTER.splice(0, OPERATING_ROSTER.length)
    BOOT_ERRORS[BASE_OPERATING_BOOT_TAG] = bootErrorText(err)
    throw err
  }
}

/** 读取指定账号基地访问范围配置 */
export async function fetchUserBaseScope(userId: number): Promise<UserBaseScopeView> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '读取账号基地范围')
  const env = await get<Envelope<ReadShell>>(`/base-operating/user-scope?userId=${encodeURIComponent(String(userId))}`)
  const data = unwrap(env, '读取账号基地范围')
  const first = Array.isArray(data.rows) ? data.rows[0] : undefined
  if (!first) throw new Error('账号基地范围配置不存在')
  return userScopeOf(first)
}

/** 保存账号基地访问范围配置 */
export async function saveUserBaseScope(payload: {
  userId: number
  scopeMode: BaseScopeMode
  baseIds: number[]
}): Promise<UserBaseScopeView> {
  assertApiOn(BASE_OPERATING_API_ON, '基地经营', '保存账号基地范围')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/user-scope', payload)
  return userScopeOf(unwrap(env, '保存账号基地范围'))
}
