// 自定义流程数据层 (V169 刀B 起只读历史) — flow 引擎写链已退役 (资产五单迁 approval, V168),
// 本文件只余 /flowrec「历史审批记录」入口的读轨: flowTypes/flowInsts 两键换水 + steps 展开成留痕行。
// 双轨: 缺省(未设置 VITE_API_DOMAINS)实 API; 'mock' 显式全 mock (回归用) 保留最小种子档。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { seedRows, makeBoot, withArrayKeys, unwrap, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { csvTable, type CsvCol } from '@/utils/csv'
import { approverText } from '@/utils/format'
import { FLOW_INSTS_SEED, FLOW_TYPE_SEED } from './flows.seed'

/** 字段类型词 (历史档 fields JSON 的 type 键值域; 只作类型标注, 不再出编辑下拉) */
export const FIELD_TYPES = {
  text: '文本', multiLine: '多行', num: '数字', money: '金额', date: '日期', range: '日期区间',
  radio: '单选', check: '多选', file: '附件',
  time: '时间', goods: '物品', resource: '资源', seal: '印章', dept: '部门', post: '岗位',
  asset: '资产',
} as const
type FieldType = (typeof FIELD_TYPES)[keyof typeof FIELD_TYPES]

interface FlowField { key: string; label: string; type: FieldType; req: boolean; opts?: string }

interface FlowWho { kind: 'role' | 'user' | 'leader'; val?: string }

interface FlowCond { field: string; op: string; val: string }

export interface FlowNodeDef {
  n: string
  who: FlowWho
  mode: 'single' | 'all' | 'any'
  act: string
  when?: FlowCond
  sla?: number
  notify: string
}

/** 业务钩子 (HK1): flow_def.hooks JSONB 历史档形状 (只读直出, 不再配置) */
interface FlowHookDef { event: 'approved' | 'rejected'; bean: string }

export interface FlowTypeDef {
  code: string // FM-*
  defId: string // FD-*
  name: string
  desc: string
  ico: string // lucide 图标名, 视图层映射
  enabled: boolean
  /** 表单业务分类 (AB5 七值); 存量 NULL server 读侧归「其他」 */
  cat: string
  fields: FlowField[]
  nodes: FlowNodeDef[]
  hooks?: FlowHookDef[]
  ver: number
}

/** reactive 包一层: 换水原地 mutate, 视图的 computed 自然重算 (suppliers.ts 同款)。
 *  种子先落纯常量再包 reactive: 种子实例要快照类型种子 nodes, 不能引用 reactive 数组 */
export const FLOW_TYPES = reactive<FlowTypeDef[]>(seedRows('flow', FLOW_TYPE_SEED))

interface FlowStep {
  node: string
  ok: boolean
  who: string
  /** 「点这一格的那个会话」的登录名 (U09b / 甲方 0924-2#4「审批账号而不只是角色」)：
   *  API 轨由后端把 flow_record.operator_id 反查 sys_user.username 下发。
   *  空串 = 这一格没记到账号，由展示层显「—」。自动跳过那一格没有这个键。 */
  acct?: string
  role: string
  at: string
  note: string
  skip?: boolean // 条件不满足自动跳过
}

/** 审批实例附件 (L10): path = /file/upload 落盘相对路径, 空串 = 只有元数据无实体件 */
interface FlowFileMeta {
  name: string
  size: number
  type: string
  path: string
}

export interface FlowInst {
  id: string // FA-{类型码后缀}-{8位数字}
  formId: string
  defId: string
  defVer: number // 发起那一刻的流程版本
  formName: string
  by: string
  byName: string
  dept: string
  at: string
  data: Record<string, string | number>
  files: FlowFileMeta[]
  nodes: FlowNodeDef[] // 发起时快照
  cur: number // 当前节点下标; -1 = 尚未推进
  state: string // 审批中/已通过/已驳回/已撤回 (终态只读历史)
  steps: FlowStep[]
  note: string
  ver: number // 驳回重提 +1
  urges?: { at: string; by: string }[] // 催办留痕 (F111, 历史档 action=4 现算下发)
}

export const FLOW_INSTS = reactive<FlowInst[]>(seedRows('flow', FLOW_INSTS_SEED))

/** 审批记录行: 实例 steps 展开 (flowrec 与固定流程留痕合并展示用) */
export interface FlowInstLog {
  at: string
  flow: string
  doc: string
  node: string
  act: string
  by: string
  /** 「点这一格的那个会话」的登录名;「跳过」那一格恒空 —— 系统不是审批人 */
  acct?: string
  note: string
}

export function instLogs(inst: FlowInst): FlowInstLog[] {
  return inst.steps.map((s) => ({
    at: s.at,
    flow: inst.formName,
    doc: `${inst.id} · ${inst.byName}`,
    node: s.node,
    act: s.node === '发起' ? '提交' : s.skip ? '跳过' : s.ok ? '通过' : s.node === '撤回' ? '撤回' : '驳回',
    by: s.who,
    acct: s.skip ? '' : s.acct ?? '',
    note: s.note || '—',
  }))
}

/** 「姓名（账号）」列: 「跳过」那一格是引擎自己走的, 系统不是审批人, 不给它挂账号 (U09b); 页面与导出同源 */
export function flowRecOperator(r: FlowInstLog): string {
  return r.act === '跳过' ? r.by : approverText(r.by, r.acct ?? '')
}

/** 审批记录导出列 = 页面表格七列 (「查看」是跳转钮不出); 本表无字段权限登记列 */
const FLOW_REC_COLS: CsvCol<FlowInstLog>[] = [
  { head: '时间', cell: (r) => r.at },
  { head: '流程', cell: (r) => r.flow },
  { head: '单据', cell: (r) => r.doc },
  { head: '节点', cell: (r) => r.node },
  { head: '操作', cell: (r) => r.act },
  { head: '操作人', cell: flowRecOperator },
  { head: '意见', cell: (r) => r.note },
]
export function flowRecCsv(rows: FlowInstLog[]): string {
  return csvTable(FLOW_REC_COLS, rows)
}

// ════════════════════════════════════════════════════════════════════════════
// API 轨基建 (suppliers.ts/projects.ts 同款): 域开关 + 两键读端点换水 (V169 写端点已退役)
// ════════════════════════════════════════════════════════════════════════════

/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
const FLOW_API_ON = domainOn('flow')

/** files 元素归一 (L10): 后端下发对象数组 {name,size,type,path}; 旧档纯文件名升格为只有元数据的形状 */
function filesOf(raw: unknown): FlowFileMeta[] {
  if (!Array.isArray(raw)) return []
  return raw.map((x) => (typeof x === 'string' || x === null || typeof x !== 'object'
    ? { name: typeof x === 'string' ? x : '', size: 0, type: '', path: '' }
    : { name: String(x.name ?? ''), size: Number(x.size ?? 0) || 0, type: String(x.type ?? ''), path: String(x.path ?? '') }))
}

/** 行缺省键保守补齐 (后端直出应恒有, 防旧后端少键崩视图) */
function normalizeInst(raw: Omit<FlowInst, 'note'> & { note?: string }): FlowInst {
  return { ...withArrayKeys(raw, ['nodes', 'steps', 'urges']), files: filesOf(raw.files), note: raw.note ?? '' }
}

/**
 * 触发一次换水 (已开启域开关才有意义)。
 * 模块 import 时自动跑一次; /flowrec onMounted 再兜一次 —— 首屏未登录导致的失败在这里重试。
 */
export const { boot: ensureFlowBoot } = makeBoot(FLOW_API_ON, async () => {
  // 两读键各走 GET /api/<键> (rows=null 保持现值, [] 合法真空态照常清空); 写端点/flowHooks 已随 V169 退役
  const types = unwrap(await get<Envelope<{ rows?: (Omit<FlowTypeDef, 'desc' | 'cat'> & { desc?: string; cat?: string })[] | null }>>('/flowTypes'), '读取流程模板')
  if (types.rows) {
    FLOW_TYPES.splice(0, FLOW_TYPES.length, ...types.rows.map((x) => ({ ...withArrayKeys(x, ['fields', 'nodes']), desc: x.desc ?? '', cat: x.cat ?? '其他' })))
  }
  const insts = unwrap(await get<Envelope<{ rows?: (Omit<FlowInst, 'note'> & { note?: string })[] | null }>>('/flowInsts'), '读取审批实例')
  if (insts.rows) FLOW_INSTS.splice(0, FLOW_INSTS.length, ...insts.rows.map(normalizeInst))
}, 'flows')

void ensureFlowBoot()
