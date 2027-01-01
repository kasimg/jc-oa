// 基地门户上下文与基地隔离数据层（对接 GET /api/base-portal/context 与 GET /api/base-operating/roster）
// 严守 fail-closed：单基地账号锁死所属基地，总部兼管仅可在授权已启用基地集合内切换，绝不放宽空 baseId。
import { reactive, ref } from 'vue'
import { get } from '@/api/http'
import type { OperatingBaseOption, OperatingRosterRow } from '@/data/baseOperating'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { reqSeq } from '@/utils/reqSeq'
import type { BasePortalRole } from './nav'

export interface BasePortalContextView {
  scopeMode: string
  canSwitchBase: boolean
  defaultBaseId: string | null
  portalRole: BasePortalRole
  bases: OperatingBaseOption[]
  permissions: string[]
  zone: number
}

interface ReadShell {
  rows: Record<string, unknown>[]
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function normalizeRole(raw: unknown): BasePortalRole {
  const val = text(raw)
  if (val === 'hq_multi' || val === 'base_manager' || val === 'task_leader') return val
  return 'employee'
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

function contextOf(raw: Record<string, unknown>): BasePortalContextView {
  const rawBases = Array.isArray(raw.bases) ? raw.bases : []
  const rawPerms = Array.isArray(raw.permissions) ? raw.permissions : []
  return {
    scopeMode: text(raw.scopeMode) || 'NONE',
    canSwitchBase: Boolean(raw.canSwitchBase),
    defaultBaseId: raw.defaultBaseId == null ? null : text(raw.defaultBaseId),
    portalRole: normalizeRole(raw.portalRole),
    bases: rawBases.map((item) => baseOptionOf((item ?? {}) as Record<string, unknown>)),
    permissions: rawPerms.map((p) => text(p)).filter(Boolean),
    zone: raw.zone == null ? 2 : num(raw.zone),
  }
}

/** 是否允许当前账号在顶栏切换基地 */
export function canSwitchPortalBase(ctx: BasePortalContextView | null): boolean {
  if (!ctx) return false
  return ctx.canSwitchBase && ctx.bases.length > 1
}

/**
 * 解析当前生效的 baseId：
 * - 无可用基地时返回空字符串（fail-closed）
 * - 单基地账号锁死所属默认基地，忽略任何外部传入的 baseId
 * - 多基地账号仅允许选中 bases 列表内的合法 baseId，越权值回退默认基地
 */
export function resolveBaseSelection(ctx: BasePortalContextView, preferredBaseId: string): string {
  if (ctx.bases.length === 0) return ''
  const allowedIds = new Set(ctx.bases.map((b) => b.id))
  const fallback =
    ctx.defaultBaseId && allowedIds.has(ctx.defaultBaseId)
      ? ctx.defaultBaseId
      : (ctx.bases[0]?.id ?? '')

  if (!canSwitchPortalBase(ctx)) return fallback
  if (preferredBaseId && allowedIds.has(preferredBaseId)) return preferredBaseId
  return fallback
}

// ===== 模块级响应式上下文状态 =====
export const portalContext = ref<BasePortalContextView | null>(null)
export const activeBaseId = ref<string>('')
export const portalContextError = ref<string>('')
export const portalRoster = reactive<OperatingRosterRow[]>([])
export const portalRosterLoading = ref(false)
export const portalRosterError = ref('')

const contextSeq = reqSeq()
const rosterSeq = reqSeq()

const LAST_BASE_KEY = 'oa-base-portal.last-base-id'

function readPreferredBaseId(): string {
  try {
    return typeof localStorage !== 'undefined' ? (localStorage.getItem(LAST_BASE_KEY) ?? '') : ''
  } catch {
    return ''
  }
}

function persistPreferredBaseId(id: string): void {
  try {
    if (typeof localStorage !== 'undefined') {
      if (id) localStorage.setItem(LAST_BASE_KEY, id)
      else localStorage.removeItem(LAST_BASE_KEY)
    }
  } catch {
    // 忽略隐私模式存储失败
  }
}

/** 拉取基地门户上下文并按范围规则初始化当前生效基地 */
export async function loadBasePortalContext(requestedBaseId?: string): Promise<BasePortalContextView> {
  const seq = contextSeq.next()
  portalContextError.value = ''
  try {
    const qs = requestedBaseId ? `?baseId=${encodeURIComponent(requestedBaseId)}` : ''
    const env = await get<Envelope<ReadShell>>(`/base-portal/context${qs}`)
    if (!contextSeq.isLatest(seq)) {
      if (portalContext.value) return portalContext.value
    }
    const data = unwrap(env, '加载基地门户上下文')
    const first = Array.isArray(data.rows) ? data.rows[0] : undefined
    if (!first) throw new Error('基地门户上下文为空')
    const ctx = contextOf(first)
    portalContext.value = ctx
    const nextBase = resolveBaseSelection(ctx, requestedBaseId ?? readPreferredBaseId())
    activeBaseId.value = nextBase
    persistPreferredBaseId(nextBase)
    return ctx
  } catch (err) {
    const msg = err instanceof Error ? err.message : '加载基地门户上下文失败'
    portalContextError.value = msg
    portalContext.value = null
    activeBaseId.value = ''
    throw err
  }
}

/** 切换当前基地（仅总部兼管多基地账号可用；越权或单基地直接拒绝） */
export async function switchActiveBase(nextBaseId: string): Promise<void> {
  const ctx = portalContext.value
  if (!ctx || !canSwitchPortalBase(ctx)) {
    throw new Error('当前账号仅限所属基地，不可切换基地')
  }
  const target = resolveBaseSelection(ctx, nextBaseId)
  if (!target || target !== nextBaseId) {
    throw new Error('无权切换至目标基地')
  }
  activeBaseId.value = target
  persistPreferredBaseId(target)
  await loadPortalRoster(target)
}

/** 加载选定基地实时花名册（强制携带 baseId，绝不放宽） */
export async function loadPortalRoster(baseId: string, kw = ''): Promise<void> {
  if (!baseId) {
    portalRoster.splice(0, portalRoster.length)
    portalRosterError.value = '请先选择基地'
    throw new Error('请先选择基地')
  }
  const seq = rosterSeq.next()
  portalRosterLoading.value = true
  portalRosterError.value = ''
  try {
    const qs = new URLSearchParams({ baseId })
    const trimmed = kw.trim()
    if (trimmed) qs.set('kw', trimmed)
    const env = await get<Envelope<ReadShell>>(`/base-operating/roster?${qs.toString()}`)
    if (!rosterSeq.isLatest(seq)) return
    const data = unwrap(env, '加载基地花名册')
    const rows = Array.isArray(data.rows) ? data.rows.map(rosterRowOf) : []
    portalRoster.splice(0, portalRoster.length, ...rows)
  } catch (err) {
    if (!rosterSeq.isLatest(seq)) return
    portalRoster.splice(0, portalRoster.length)
    portalRosterError.value = err instanceof Error ? err.message : '加载基地花名册失败'
    throw err
  } finally {
    if (rosterSeq.isLatest(seq)) {
      portalRosterLoading.value = false
    }
  }
}

/** 登出时清理基地门户状态 */
export function resetPortalContext(): void {
  portalContext.value = null
  activeBaseId.value = ''
  portalContextError.value = ''
  portalRoster.splice(0, portalRoster.length)
  portalRosterError.value = ''
  persistPreferredBaseId('')
}
