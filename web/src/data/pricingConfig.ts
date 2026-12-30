// 环节计价配置面数据层 (V297 三层模型: 客户环节字典 / 因子池 / 组合模板库)
// 读: GET /api/pricingConfig → {rows:{customerStages,factors,templates}, hiddenColumns}
// 写: POST /api/pricingConfig/{customerStageSave,customerStageDel,factorSave,factorDel,
//     templateSave,templateDel} (id 空 = 新建; 响应恒为全量快照, 结构锁拒因由后端 envelope message 回显)
// 双轨: mock 轨本地改 PRICING_CONFIG, API 轨换水快照; 失败一律 throw (红线 A9)
// 独立成篇 (照 systemMsgTpl 子模块先例): system.ts 已近 800 行巨文件闸; 消费方直引本源, 不转手导出
import { reactive } from 'vue'
import { get as apiGet, post as apiPost } from '@/api/http'
import { type Envelope, unwrap } from '@/data/helpers'
import { reqSeq } from '@/utils/reqSeq'
import { SYSTEM_API_ON } from './systemShared'

/** 客户环节字典行: 名 + 执行环节集合 (stages 引用 acceptStage 字典值) */
export interface PricingCustomerStage {
  id: string
  name: string
  stages: string[]
  sortNo: number
}

/** 因子池行: code 稳定标识不可改, label 可改, dictType = 值域字典 code */
export interface PricingFactor {
  id: string
  code: string
  label: string
  dictType: string
  semantic: string
  sortNo: number
  active: boolean
  /** 种子因子锁定 (data_type/unit): 后端 PRJ-0064 拒改删, 配置页隐藏改删入口 */
  locked?: boolean
}

/** 组合模板行: 引用若干因子 code (模板 1 : 组合行 N) */
export interface PricingComboTemplate {
  id: string
  name: string
  factorCodes: string[]
  sortNo: number
  /** 默认模板「数据类型×单位」锁定: 后端 PRJ-0064 拒改删, 配置页隐藏改删入口 */
  locked?: boolean
}

/** 可挂载到项目执行计价明细的基地选项 (启用且开启基地经营核算) */
export interface PricingOperatingBase {
  id: string
  code: string
  name: string
}

export interface PricingConfig {
  customerStages: PricingCustomerStage[]
  factors: PricingFactor[]
  templates: PricingComboTemplate[]
  operatingBases?: PricingOperatingBase[]
}

function asList<T>(v: unknown): T[] {
  return Array.isArray(v) ? v as T[] : []
}

function overwrite<T>(target: T[], next: T[]): void {
  target.splice(0, target.length, ...next)
}

/** 配置面读/写快照 (mock 种子照 V297 内置因子 + 默认模板; 客户环节执行环节互不重叠) */
export const PRICING_CONFIG: PricingConfig = reactive<PricingConfig>({
  customerStages: [
    { id: '1', name: '数据采集+标注', stages: ['数据采集', '标注'], sortNo: 0 },
    { id: '2', name: '质检+验收', stages: ['质检', '验收'], sortNo: 1 },
  ],
  factors: [
    { id: '1', code: 'data_type', label: '数据类型', dictType: 'dataType', semantic: '数据类型', sortNo: 0, active: true, locked: true },
    { id: '2', code: 'unit', label: '计价单位', dictType: 'unit', semantic: '计价单位', sortNo: 1, active: true, locked: true },
  ],
  templates: [
    { id: '1', name: '数据类型×单位', factorCodes: ['data_type', 'unit'], sortNo: 0, locked: true },
  ],
  operatingBases: [],
})

interface CustomerStageSnap {
  id?: string | null
  name?: string | null
  stages?: string[] | null
  sortNo?: number | null
}

interface FactorSnap {
  id?: string | null
  code?: string | null
  label?: string | null
  dictType?: string | null
  semantic?: string | null
  sortNo?: number | null
  active?: boolean | null
  locked?: boolean | null
}

interface ComboTemplateSnap {
  id?: string | null
  name?: string | null
  factorCodes?: string[] | null
  sortNo?: number | null
  locked?: boolean | null
}

interface OperatingBaseSnap {
  id?: string | null
  code?: string | null
  name?: string | null
}

/** 快照行字段声明可空: 服务端 JSON 可能回 null, 归一里的 ?? 兜空是对着真值格局写的 */
interface PricingConfigSnap {
  customerStages?: CustomerStageSnap[] | null
  factors?: FactorSnap[] | null
  templates?: ComboTemplateSnap[] | null
  operatingBases?: OperatingBaseSnap[] | null
}

/** 快照归一: 值域数组字段兜空, 因子 semantic 服务端可回 null */
function applyPricingConfig(snap: PricingConfigSnap | null | undefined): void {
  if (!snap) return
  overwrite(PRICING_CONFIG.customerStages, asList<CustomerStageSnap>(snap.customerStages).map((r) => ({
    id: String(r.id ?? ''), name: String(r.name ?? ''), stages: asList<string>(r.stages).map(String),
    sortNo: Number(r.sortNo ?? 0),
  })))
  overwrite(PRICING_CONFIG.factors, asList<FactorSnap>(snap.factors).map((r) => ({
    id: String(r.id ?? ''), code: String(r.code ?? ''), label: String(r.label ?? ''),
    dictType: String(r.dictType ?? ''), semantic: String(r.semantic ?? ''),
    sortNo: Number(r.sortNo ?? 0), active: r.active !== false, locked: r.locked === true,
  })))
  overwrite(PRICING_CONFIG.templates, asList<ComboTemplateSnap>(snap.templates).map((r) => ({
    id: String(r.id ?? ''), name: String(r.name ?? ''),
    factorCodes: asList<string>(r.factorCodes).map(String), sortNo: Number(r.sortNo ?? 0),
    locked: r.locked === true,
  })))
  PRICING_CONFIG.operatingBases ??= []
  overwrite(PRICING_CONFIG.operatingBases, asList<OperatingBaseSnap>(snap.operatingBases).map((r) => ({
    id: String(r.id ?? ''), code: String(r.code ?? ''), name: String(r.name ?? ''),
  })))
}

const pricingConfigSeq = reqSeq()

/** 消费点打开即拉 (D4②): API 轨取配置面快照; mock 轨恒空操作; reqSeq 竞态守卫 (晚到响应丢弃) */
export async function loadPricingConfig(): Promise<void> {
  if (!SYSTEM_API_ON) return
  const my = pricingConfigSeq.next()
  const shell = unwrap(await apiGet<Envelope<{ rows?: PricingConfigSnap | null }>>('/pricingConfig'), '读取环节计价配置')
  if (!pricingConfigSeq.isLatest(my)) return
  applyPricingConfig(shell.rows)
}

/** 配置面写出口: API 轨 POST 后换水全量快照, mock 轨本地改后同形返回 */
async function postPricingConfig(path: string, body: Record<string, unknown>, action: string): Promise<void> {
  const snap = unwrap(await apiPost<Envelope<PricingConfigSnap>>(`/pricingConfig/${path}`, body), action)
  applyPricingConfig(snap)
}

let mockPricingIdSeq = 100
const nextMockPricingId = (): string => String(++mockPricingIdSeq)

/** 种子配置锁定拒因 (与后端 PRJ-0064 同口径) */
const SEED_LOCKED_MSG = '内置因子和默认模板不能删除或修改'

interface CustomerStageInput {
  id?: string
  name: string
  stages: string[]
  sortNo?: number
}

/** 客户环节保存: 名称 + 执行环节集合必填; 被项目引用后改 stages/删由后端 PRJ-0042 拒 */
export async function saveCustomerStage(input: CustomerStageInput): Promise<void> {
  const name = input.name.trim()
  if (!name) throw new Error('客户环节名称为必填')
  const stages = input.stages.map((s) => s.trim()).filter((s) => s !== '')
  if (!stages.length) throw new Error('执行环节至少选一个')
  const body: Record<string, unknown> = { name, stages }
  if (input.id) body.id = input.id
  if (input.sortNo !== undefined) body.sortNo = input.sortNo
  if (!SYSTEM_API_ON) {
    if (PRICING_CONFIG.customerStages.some((r) => r.name === name && r.id !== input.id)) throw new Error('客户环节名称已存在')
    const row = PRICING_CONFIG.customerStages.find((r) => r.id === input.id)
    if (row) Object.assign(row, { name, stages })
    else PRICING_CONFIG.customerStages.push({ id: nextMockPricingId(), name, stages, sortNo: input.sortNo ?? 0 })
    return
  }
  await postPricingConfig('customerStageSave', body, '保存客户环节')
}

export async function deleteCustomerStage(id: string): Promise<void> {
  if (!SYSTEM_API_ON) {
    const i = PRICING_CONFIG.customerStages.findIndex((r) => r.id === id)
    if (i < 0) throw new Error('客户环节不存在或已删除')
    PRICING_CONFIG.customerStages.splice(i, 1)
    return
  }
  await postPricingConfig('customerStageDel', { id }, '删除客户环节')
}

interface FactorInput {
  id?: string
  code: string
  label: string
  dictType: string
  semantic?: string
  sortNo?: number
  active?: boolean
}

/** 因子保存: code 稳定标识不可改 (改由后端 PRJ-0053 拒), dictType 须为既有字典 */
export async function saveFactor(input: FactorInput): Promise<void> {
  const code = input.code.trim()
  const label = input.label.trim()
  const dictType = input.dictType.trim()
  if (!code) throw new Error('因子标识为必填')
  if (!label) throw new Error('因子文案为必填')
  if (!dictType) throw new Error('因子值域字典为必填')
  const body: Record<string, unknown> = { code, label, dictType }
  if (input.id) body.id = input.id
  if (input.semantic !== undefined) body.semantic = input.semantic
  if (input.sortNo !== undefined) body.sortNo = input.sortNo
  if (input.active !== undefined) body.active = input.active
  if (!SYSTEM_API_ON) {
    const row = PRICING_CONFIG.factors.find((r) => r.id === input.id)
    if (row?.locked) throw new Error(SEED_LOCKED_MSG)
    if (PRICING_CONFIG.factors.some((r) => r.code === code && r.id !== input.id)) throw new Error('因子标识已存在')
    if (row) {
      Object.assign(row, {
        label, dictType, semantic: input.semantic ?? row.semantic,
        active: input.active ?? row.active,
      })
    } else {
      PRICING_CONFIG.factors.push({
        id: nextMockPricingId(), code, label, dictType, semantic: input.semantic ?? '',
        sortNo: input.sortNo ?? 0, active: input.active ?? true, locked: false,
      })
    }
    return
  }
  await postPricingConfig('factorSave', body, '保存因子')
}

export async function deleteFactor(id: string): Promise<void> {
  if (!SYSTEM_API_ON) {
    const row = PRICING_CONFIG.factors.find((r) => r.id === id)
    if (!row) throw new Error('因子不存在或已删除')
    if (row.locked) throw new Error(SEED_LOCKED_MSG)
    if (PRICING_CONFIG.templates.some((t) => t.factorCodes.includes(row.code))) throw new Error('因子被组合模板引用，不可删除')
    PRICING_CONFIG.factors.splice(PRICING_CONFIG.factors.indexOf(row), 1)
    return
  }
  await postPricingConfig('factorDel', { id }, '删除因子')
}

interface ComboTemplateInput {
  id?: string
  name: string
  factorCodes: string[]
  sortNo?: number
}

/** 组合模板保存: 名 + 因子集必填; 被项目一级明细引用后因子集锁改由后端 PRJ-0049 拒 */
export async function saveComboTemplate(input: ComboTemplateInput): Promise<void> {
  const name = input.name.trim()
  if (!name) throw new Error('模板名称为必填')
  const factorCodes = input.factorCodes.filter((c) => c !== '')
  if (!factorCodes.length) throw new Error('模板因子至少选一个')
  const body: Record<string, unknown> = { name, factorCodes }
  if (input.id) body.id = input.id
  if (input.sortNo !== undefined) body.sortNo = input.sortNo
  if (!SYSTEM_API_ON) {
    const row = PRICING_CONFIG.templates.find((r) => r.id === input.id)
    if (row?.locked) throw new Error(SEED_LOCKED_MSG)
    if (PRICING_CONFIG.templates.some((r) => r.name === name && r.id !== input.id)) throw new Error('模板名称已存在')
    if (row) Object.assign(row, { name, factorCodes: [...factorCodes] })
    else PRICING_CONFIG.templates.push({ id: nextMockPricingId(), name, factorCodes: [...factorCodes], sortNo: input.sortNo ?? 0, locked: false })
    return
  }
  await postPricingConfig('templateSave', body, '保存组合模板')
}

export async function deleteComboTemplate(id: string): Promise<void> {
  if (!SYSTEM_API_ON) {
    const i = PRICING_CONFIG.templates.findIndex((r) => r.id === id)
    if (i < 0) throw new Error('组合模板不存在或已删除')
    if (PRICING_CONFIG.templates[i]?.locked) throw new Error(SEED_LOCKED_MSG)
    PRICING_CONFIG.templates.splice(i, 1)
    return
  }
  await postPricingConfig('templateDel', { id }, '删除组合模板')
}
