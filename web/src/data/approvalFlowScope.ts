// 审批域·范围载荷折转单源 (v4 切片 D 自 approvalFlowShape 拆出控文件长):
// 节点行 ↔ 范围键两向转换 —— 自选追加 (allowAppend, 1/2/3) 与申请人自选 (applicant_choice, 0/1/2/3)
// 共用「型合法 + 型值成对」闸形态但各自独立判定; 另收手选链允许集交集 (自选追加审批 ∩ 申请人自选)。
// 本模块零业务词表值依赖: 来源键与型码集由调用方 (approvalFlowShape) 传入, 避免 data 值环
// (只 import type, 红线 A11 不算环)。
import type { ApprovalRouteNodeInput } from './approvalFlowShape'

/** 范围载荷键 (结构态与序列化共用; 未配的键不出现 = 序列化时省略) */
interface ScopePayload {
  appendScopeKind?: number | null
  appendScopeValues?: string[]
  choiceScopeKind?: number | null
  choiceScopeValues?: string[]
}

/**
 * 节点行 → 范围载荷键 (序列化前调用): 自选追加两键仅 allowAppend=true 且配了范围时写;
 * 申请人自选两键仅 source=applicantChoice 时写 (kind null/缺键 = 不限不写, 0 = 显式不限只写型)。
 * 型值成对闸照后端 ApprovalNodeParser 同口径, 非法型/有型无值抛人话。
 */
export function scopePayloadOf(
  nd: ApprovalRouteNodeInput,
  applicantChoice: string,
  kindOpts: readonly { code: number }[],
): ScopePayload {
  const payload: ScopePayload = {}
  if (nd.allowAppend === true) {
    const kind = nd.appendScopeKind ?? null
    if (kind !== null) {
      if (!kindOpts.some((o) => o.code === kind)) {
        throw new Error('追加范围类型非法（须为部门含下级 / 标签 / 指定成员）')
      }
      const values = (nd.appendScopeValues ?? []).map((s) => s.trim()).filter(Boolean)
      if (!values.length) throw new Error('追加范围选定类型后须至少选择一项')
      payload.appendScopeKind = kind
      payload.appendScopeValues = values
    }
  }
  if (nd.source === applicantChoice) {
    const kind = nd.choiceScopeKind ?? null
    if (kind !== null) {
      if (kind !== 0 && !kindOpts.some((o) => o.code === kind)) {
        throw new Error('自选范围类型非法（须为 0 不限 / 1 部门含下级 / 2 标签 / 3 指定成员）')
      }
      payload.choiceScopeKind = kind
      if (kind !== 0) {
        const values = (nd.choiceScopeValues ?? []).map((s) => s.trim()).filter(Boolean)
        if (!values.length) throw new Error('自选范围选定类型后须至少选择一项')
        payload.choiceScopeValues = values
      }
    }
  }
  return payload
}

/**
 * 树/节点 JSON → 范围载荷键 (解析回显): append 键仍只在 allowAppend=true 落结构态;
 * choice 键只在 applicantChoice 来源落结构态 (缺键折 null/[], 非该来源脏键不入)。
 */
export function parseScopePayload(
  item: Record<string, unknown>,
  source: string,
  applicantChoice: string,
  allowAppend: boolean,
): ScopePayload {
  const payload: ScopePayload = {}
  if (allowAppend) {
    payload.appendScopeKind = numOpt(item.appendScopeKind)
    payload.appendScopeValues = (listOf(item.appendScopeValues) ?? []).map((v) => text(v))
  }
  if (source === applicantChoice) {
    payload.choiceScopeKind = numOpt(item.choiceScopeKind)
    payload.choiceScopeValues = (listOf(item.choiceScopeValues) ?? []).map((v) => text(v))
  }
  return payload
}

/** 手选链允许集合并 (自选追加审批 ∩ 申请人自选): 皆 null = 不限; 单边 null 取另一边; 双非空取交集 */
export function intersectAllowed(a: string[] | null, b: string[] | null): string[] | null {
  if (a === null) return b
  if (b === null) return a
  const set = new Set(b)
  return a.filter((id) => set.has(id))
}

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function numOpt(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function listOf(v: unknown): unknown[] | null {
  return Array.isArray(v) ? v : null
}