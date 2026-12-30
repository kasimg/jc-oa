// 支出分类树 —— /exptree 页与报销定档弹窗、成本台账、流水一级分类的唯一事实源
// 侦察见 docs/sync/diff-R15-finance-menus.md §4；页面结构照 SRC web/src/pages/ExpTree.vue
// 数据形状照抄 SRC java-app/src/main/resources/seed-demo.json 的 expTree(26 节点, pid 层级)
//   与 expMap(M1–M10 备注映射)。L05 起接真后端: 读侧三键 expTree / expMap / costHook 随 fin 域
//   九读端点换水 (本文件出 applyExpTree / applyExpMap / applyCostHook 三个入口, 由 costledger 的
//   ensureFinBoot 一次调用 —— 依赖方向仍是 costledger → 本文件单向, 本文件不 import costledger 以免成环);
//   写侧六条动作打 POST /api/exp/*。开关关 ('mock' 或清单外域) 时逐字走文件中的本地 mutate, 一个请求都不发。
//
// 为什么要建这一份：原 REIM_EXP_TREE 是扁平 {code,name} 列表 (name 即全路径文本)，
// 只够报销定档下拉用。/exptree 页要无限层级 CRUD + 被引用计数 + 挂点 + 备注映射，
// 需要 pid 层级源。本文件把 EXP_TREE 立为源，报销下拉/成本台账/流水一级分类全部从它派生，
// 于是「树一改、看板口径跟着改」是真单源，不是两处各抄一份。
import { computed, reactive } from 'vue'
import { post } from '@/api/http'
import { seedRows, unwrapVoid, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { nowStr, todayText } from '@/utils/format'
import { EXP_MAP_SEED, EXP_TREE_SEED } from './exptree.seed'

/** 分类节点。sys=系统默认条目 (「其他」) 不可删不可改名；enabled=false 已停用 (被引用只能停用不能删) */
export interface ExpNode {
  id: string // = E 编码, 与报销 node / 流水 detailNode / 台账 code 同源
  pid: string // '' = 一级节点
  name: string // 末级短名 (成本看板 roll-up 与路径显示都从这里现算)
  sys?: boolean
  enabled?: boolean
}

/** 备注映射行：流水备注 (左匹配) → 映射到一个末级分类节点 */
export interface ExpMapRow {
  id: string
  note: string
  node: string // 映射到的 ExpNode.id
  at?: string
  by?: string
}

/** 单据分类挂点调整留痕 */
export interface ExpHookLog { what: string, at: string, who: string }

/** 分类树的引用面：删除判定与「被引用 N 次」都要看这两张表 (由调用方传数组, 保持本文件纯数据无环依赖) */
interface ExpRefs {
  /** 银行流水：本仓字段是 detailNode(细目) 与 flowL1(一级)，节点命中细目或一级都算引用 */
  bankFlows?: { detailNode: string, l1?: string }[]
  /** 报销单：node = 定档用途 */
  reimbursements?: { node: string }[]
  expMap?: ExpMapRow[]
}

/** 分类树源。E9「其他」为 sys 默认条目 */
export const EXP_TREE = reactive<ExpNode[]>(seedRows('fin', EXP_TREE_SEED))

/** 备注映射源 (照抄 SRC seed-demo expMap M1–M10；系统预置，映射只能指到末级由新增/编辑校验保证) */
export const EXP_MAP = reactive<ExpMapRow[]>(seedRows('fin', EXP_MAP_SEED))

/**
 * 单据分类挂点。结算与工资各挂一个默认节点，配置改的是它们、不是每张单。
 * 计入时点快照到台账，挂点调整只对新计入生效、不重算存量 (照 SRC biz/finance.js COST_HOOKS)。
 */
export const COST_HOOKS = [
  { k: 'settle', t: '结算挂点', def: 'E2-4', desc: '全部供应商结算支出的默认分类挂点；项目归属另由结算单表头的关联项目带出' },
  { k: 'salary', t: '工资挂点', def: 'E1-1', desc: '工资代付款计入的分类挂点；工资按月归集，不挂项目' },
] as const

/** 挂点当前值 (本仓无 DICT，挂点与留痕直接落本文件 mock 单源) */
export const COST_HOOK_STATE = reactive<{ settle: string, salary: string }>({ settle: 'E2-4', salary: 'E1-1' })
export const COST_HOOK_LOGS = reactive<ExpHookLog[]>([])

export function expNode(tree: ExpNode[], id: string): ExpNode | null {
  return tree.find((n) => n.id === id) ?? null
}
export function expChildren(tree: ExpNode[], pid: string): ExpNode[] {
  return tree.filter((n) => (n.pid || '') === (pid || ''))
}
export function expRoots(tree: ExpNode[]): ExpNode[] {
  return expChildren(tree, '')
}

/** 祖先链 (自顶向下含自身)；带 guard 防环卡死页面 */
export function expPath(tree: ExpNode[], id: string): ExpNode[] {
  const out: ExpNode[] = []
  let n = expNode(tree, id)
  let guard = 0
  while (n && guard++ < 20) {
    out.unshift(n)
    n = n.pid ? expNode(tree, n.pid) : null
  }
  return out
}
export function expPathText(tree: ExpNode[], id: string): string {
  return expPath(tree, id).map((n) => n.name).join(' / ') || '—'
}
export function expName(tree: ExpNode[], id: string): string {
  return (expNode(tree, id) ?? {}).name || '—'
}
/** 某节点及其全部后代 (roll-up 用) */
export function expDescendants(tree: ExpNode[], id: string): string[] {
  const out = [id]
  for (let i = 0; i < out.length; i++) {
    const cur = out[i]
    if (!cur) continue
    expChildren(tree, cur).forEach((c) => out.push(c.id))
  }
  return out
}
/** 映射只能指到末级：指到中间节点等于把它下面一整支的支出都归到它头上 */
export function expIsLeaf(tree: ExpNode[], id: string): boolean {
  return !tree.some((n) => n.pid === id)
}

/**
 * 能不能删这个节点。返回拦截原因，空串=可删。被引用过的节点只能停用不能删：
 * 删了之后流水/报销/映射的用途指向不存在的节点，看板会凭空多出「未知分类」。
 */
export function expDeleteBlock(tree: ExpNode[], id: string, refs: ExpRefs = {}): string {
  const n = expNode(tree, id)
  if (!n) return '节点不存在'
  if (n.sys) return `「${n.name}」是系统默认条目，不可删除、不可改名`
  if (expChildren(tree, id).length) return '该节点还有子节点，只有空叶子才能删除'
  if ((refs.expMap ?? EXP_MAP).some((m) => m.node === id)) return '已有备注映射指向该节点，先解除映射'
  if ((refs.bankFlows ?? []).some((f) => f.detailNode === id || f.l1 === id)) return '已有银行流水记录挂在该节点上'
  if ((refs.reimbursements ?? []).some((r) => r.node === id)) return '已有报销单以该节点为用途'
  return ''
}

/** 某节点被多少条流水/报销引用 (决定还能不能删) */
export function expUsedBy(id: string, refs: Pick<ExpRefs, 'bankFlows' | 'reimbursements'> = {}): number {
  return (refs.bankFlows ?? []).filter((f) => f.detailNode === id).length
    + (refs.reimbursements ?? []).filter((r) => r.node === id).length
}

/** 左匹配：多条前缀命中取最长的那条 —— 「技术服务费」必须赢过「服务费」 */
export function matchExpNote(expMap: ExpMapRow[], summary: string): ExpMapRow | null {
  const hay = String(summary || '')
  let best: ExpMapRow | null = null
  for (const m of expMap) {
    const note = String(m.note || '')
    if (!note || !hay.startsWith(note)) continue
    if (!best || note.length > String(best.note).length) best = m
  }
  return best
}

/** 校验一条映射，返回错误文案，空串=通过 */
export function checkExpMap(form: { note: string, node: string }, maps: ExpMapRow[], tree: ExpNode[], exist?: ExpMapRow | null): string {
  const note = String(form.note || '').trim()
  if (!note) return '银行流水备注必填（如「技术服务费」）'
  if (!form.node) return '映射到的节点必选'
  const node = tree.find((n) => n.id === form.node)
  if (!node) return '这个节点已经不在分类树里了'
  if (!expIsLeaf(tree, form.node)) {
    return `「${node.name}」下面还有子分类 —— 映射只能指到末级分类，指到中间节点等于把它下面一整支的支出都归到它头上`
  }
  const dup = maps.find((m) => String(m.note).trim() === note && (!exist || m.id !== exist.id))
  if (dup) return `已经有一条「${note}」了 —— 同一段备注配两条规则，谁生效要看谁更长，实际是谁也说不清`
  return ''
}

export function buildExpMap(form: { note: string, node: string }, exist: ExpMapRow | null, idSeed: string): ExpMapRow {
  const row: ExpMapRow = { ...(exist ?? {}) } as ExpMapRow
  if (!exist) { row.id = 'EM' + idSeed; row.at = ''; row.by = '' }
  row.note = String(form.note).trim()
  row.node = form.node
  return row
}

/** 这条映射会被别的映射盖住吗 —— 存之前把「谁会赢」说在前面 */
export function expMapShadow(maps: ExpMapRow[], note: string, exist?: ExpMapRow | null): string {
  const n = String(note || '').trim()
  if (!n) return ''
  const longer = maps.filter((m) => (!exist || m.id !== exist.id)
    && String(m.note || '').startsWith(n) && String(m.note).trim() !== n)
  if (longer.length) {
    return `以「${n}」开头的摘要里，另有 ${longer.length} 条更长的规则会优先命中（${longer.map((m) => m.note).join('、')}）—— 左匹配取最长的那条`
  }
  const shorter = maps.filter((m) => (!exist || m.id !== exist.id)
    && n.startsWith(String(m.note || '')) && String(m.note).trim() !== n)
  if (shorter.length) {
    return `这条比 ${shorter.map((m) => `「${m.note}」`).join('、')} 更长，同时命中时以这条为准`
  }
  return ''
}

export function costHooks(): { settle: string, salary: string } {
  return Object.fromEntries(COST_HOOKS.map((h) => [h.k, COST_HOOK_STATE[h.k] || h.def])) as { settle: string, salary: string }
}
export function hookNode(k: string): string {
  return COST_HOOK_STATE[k as 'settle' | 'salary'] || ''
}
/** 挂点调整的差异清单；没变化就不提交 (空留痕会被后人当成真口径变更去追) */
export function hookChanges(cur: { settle: string, salary: string }, next: { settle: string, salary: string }, pathText: (id: string) => string): string[] {
  return COST_HOOKS
    .filter((h) => (next[h.k] || '') !== (cur[h.k] || ''))
    .map((h) => `${h.t}：${pathText(cur[h.k])} → ${pathText(next[h.k])}`)
}
/** 挂点只能指向真实存在且启用的节点 */
export function checkHooks(next: { settle: string, salary: string }, tree: ExpNode[]): string {
  for (const h of COST_HOOKS) {
    const n = tree.find((x) => x.id === next[h.k])
    if (!n) return `${h.t}指向的节点不存在：${next[h.k] || '（空）'}`
    if (n.enabled === false) return `节点「${n.name}」已停用，不能作为${h.t}`
  }
  return ''
}

// ════════════════ 双轨接线件 (契约 docs/api-contracts/fin.md §2/§3) ════════════════
// 读: 三键换水入口由 costledger.ensureFinBoot 在 fin 域那一次读里调用 (九端点一次读，不另发请求)。
//   数组一律 splice 原地覆写 —— EXP_TREE 被 costledger / banks / 报销定档弹窗在模块初始化时捕获引用，
//   换引用会让它们停在旧树上看不到改动。
// 写: 六个动作 await 端点后吃「写后的整键」再走同一批 apply 入口；业务失败 (HTTP 200 + code≠OK)
//   与越权 (HTTP 403) 都折成 Error(message)，句子与后端 EXP-0001~0016 / 前端校验逐字同句。

/** 域开关: 与 banks / costledger 同一 domainOn('fin')，读写同档不拆 */
export const EXP_API_ON: boolean = domainOn('fin')

/** 读端点 / 写返回的行都按 unknown 收，逐键取值再落形状 (缺键出空串，不把 undefined 写进数组) */
interface ExpNodeDto {
  id?: unknown
  pid?: unknown
  name?: unknown
  sys?: unknown
  enabled?: unknown
}
interface ExpMapDto {
  id?: unknown
  note?: unknown
  node?: unknown
}
interface ExpHookLogDto {
  what?: unknown
  at?: unknown
  who?: unknown
}

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function recordOf(v: unknown): Record<string, unknown> {
  return v && typeof v === 'object' && !Array.isArray(v) ? v as Record<string, unknown> : {}
}

/** 后端节点行 → ExpNode: 层级仍按 E 编码 (id / pid)，sys 只在真为系统条目时为 true */
function toExpNode(r: ExpNodeDto): ExpNode {
  return {
    id: text(r.id),
    pid: text(r.pid),
    name: text(r.name),
    sys: r.sys === true,
    enabled: r.enabled !== false,
  }
}

/** expTree 整组覆盖 (键缺省 / 非数组 = 保持现值不清空，OPT-18 口径；[] 是合法真空态) */
export function applyExpTree(raw: unknown): void {
  const rows = listOf<ExpNodeDto>(raw)
  if (!rows) return
  EXP_TREE.splice(0, EXP_TREE.length, ...rows.map(toExpNode))
}

/** expMap 整组覆盖：后端只出 id/note/node，at/by 是前端展示位 (库里是 audit 列，本页不渲染) */
export function applyExpMap(raw: unknown): void {
  const rows = listOf<ExpMapDto>(raw)
  if (!rows) return
  EXP_MAP.splice(0, EXP_MAP.length, ...rows.map((r) => ({ id: text(r.id), note: text(r.note), node: text(r.node) })))
}

/** costHook 复合键: 两枚挂点 + 留痕 (库侧新在前，与 mock 的 unshift 同序)。
 *  挂点空值保留默认 (V18 灌了 settle/salary；库里缺行不把页面打成「节点不存在」，与 costHooks() 回落同口径) */
export function applyCostHook(raw: unknown): void {
  const t = recordOf(raw)
  const settle = text(t['settle'])
  const salary = text(t['salary'])
  if (settle) COST_HOOK_STATE.settle = settle
  if (salary) COST_HOOK_STATE.salary = salary
  const logs = listOf<ExpHookLogDto>(t['logs'])
  if (!logs) return
  COST_HOOK_LOGS.splice(0, COST_HOOK_LOGS.length,
    ...logs.map((l) => ({ what: text(l.what), at: text(l.at), who: text(l.who) })))
}

/** 六条写链共用的一次 POST: 判 code → 返回写后整键 */
async function postKey(path: string, body: Record<string, unknown>, action: string): Promise<unknown> {
  const env = await post<Envelope<unknown>>(path, body)
  unwrapVoid(env, action)
  return env.data
}

// ════════════════ 写动作 (双轨: API 轨打 POST /api/exp/*, 开关关走本地 mutate) ════════════════
// 六条写链一律 async + 失败抛 Error —— 抛出的句子与后端 EXP-0001~0016 逐字同句 (两轨同一句人话),
// 由页面落进既有行内 err / hookErr / merr 或 toast。成功路径上六条都吃「写后的整键」原地覆写
// (分类树与映射的任何改动都牵动派生视图 REIM_EXP_TREE / EXP_TOP_NODES 的全路径文本)。

function newExpId(): string {
  return 'EX' + Date.now().toString(36).toUpperCase() + Math.floor(Math.random() * 1e4).toString(36).toUpperCase()
}

/** 同层同名查重 */
function dupAt(tree: ExpNode[], pid: string, name: string, exceptId?: string): boolean {
  return expChildren(tree, pid).some((n) => n.name === name && n.id !== exceptId)
}

/** 新增节点 (pid='' 即一级)。返回服务端发好的 E 编码 (mock 轨自造 EX… 编号)；被拒时抛拦截句 */
export async function expAdd(pid: string, name: string): Promise<string> {
  const trimmed = name.trim()
  if (!EXP_API_ON) {
    if (!trimmed) throw new Error('名称不能为空')
    if (dupAt(EXP_TREE, pid, trimmed)) throw new Error('同一层下已有同名节点')
    const id = newExpId()
    EXP_TREE.push({ id, pid: pid || '', name: trimmed, enabled: true })
    return id
  }
  applyExpTree(await postKey('/exp/tree-add', { pid: pid || '', name: trimmed }, '新增分类'))
  return EXP_TREE.find((n) => (n.pid || '') === (pid || '') && n.name === trimmed)?.id ?? ''
}

/** 改名 (sys 条目不可改，同层不可重名)；被拒时抛拦截句 */
export async function expRename(id: string, name: string): Promise<void> {
  const trimmed = name.trim()
  if (!EXP_API_ON) {
    const n = expNode(EXP_TREE, id)
    if (!n) throw new Error('节点不存在')
    if (n.sys) throw new Error(`「${n.name}」是系统默认条目，不可删除、不可改名`)
    if (!trimmed) throw new Error('名称不能为空')
    if (dupAt(EXP_TREE, n.pid, trimmed, id)) throw new Error('同一层下已有同名节点')
    n.name = trimmed
    return
  }
  applyExpTree(await postKey('/exp/tree-rename', { id, name: trimmed }, '分类改名'))
}

/** 删除空叶。mock 轨调用点已被 expDeleteBlock 挡过，这里只摘行；API 轨的服务端闸门在库里
 *  (流水 / 报销引用只有后端数得准)，被拦时抛 EXP-0004~0008 的人话 */
export async function expRemove(id: string): Promise<void> {
  if (!EXP_API_ON) {
    const i = EXP_TREE.findIndex((n) => n.id === id)
    if (i >= 0) EXP_TREE.splice(i, 1)
    return
  }
  applyExpTree(await postKey('/exp/tree-remove', { id }, '删除分类'))
}

/** 保存挂点：写 COST_HOOK_STATE + 落留痕 (只对新计入生效，不动存量台账)。
 *  留痕形状两轨有差集 —— mock 把两枚并成一行「工资挂点：… ；结算挂点：…」，后端每改一枚落一行 (契约 §6) */
export async function expSaveHooks(next: { settle: string, salary: string }, who: string): Promise<string[]> {
  const changes = hookChanges(costHooks(), next, (id) => expPathText(EXP_TREE, id))
  if (!changes.length) return []
  if (!EXP_API_ON) {
    COST_HOOK_STATE.settle = next.settle
    COST_HOOK_STATE.salary = next.salary
    COST_HOOK_LOGS.unshift({ what: changes.join('；'), at: nowStr().slice(0, 16), who })
    return changes
  }
  applyCostHook(await postKey('/exp/hook-save', { settle: next.settle, salary: next.salary }, '保存挂点'))
  return changes
}

/** 映射写：新增/编辑 (exist 传原行)。校验句两轨同源于 checkExpMap，服务端再判一次兜并发 */
export async function expMapSave(form: { note: string, node: string }, exist: ExpMapRow | null): Promise<void> {
  const err = checkExpMap(form, EXP_MAP, EXP_TREE, exist)
  if (err) throw new Error(err)
  if (!EXP_API_ON) {
    const row = buildExpMap(form, exist, Date.now().toString(36).toUpperCase())
    const i = EXP_MAP.findIndex((m) => m.id === row.id)
    if (i >= 0) EXP_MAP.splice(i, 1, row)
    else EXP_MAP.push({ ...row, at: todayText(), by: '人工新增' })
    return
  }
  applyExpMap(await postKey('/exp/map-save',
    { id: exist?.id ?? '', note: String(form.note).trim(), node: form.node }, '保存备注映射'))
}

export async function expMapRemove(id: string): Promise<void> {
  if (!EXP_API_ON) {
    const i = EXP_MAP.findIndex((m) => m.id === id)
    if (i >= 0) EXP_MAP.splice(i, 1)
    return
  }
  applyExpMap(await postKey('/exp/map-remove', { id }, '删除备注映射'))
}

/**
 * 报销定档下拉与旧扁平 {code,name} 消费方 (成本台账、银行流水一级分类) 用的派生视图。
 * code=节点 id，name=全路径文本 —— 与旧 REIM_EXP_TREE 逐字同形状，切换数据源时视图零改动。
 */
export const REIM_EXP_TREE = computed(() => EXP_TREE.map((n) => ({ code: n.id, name: expPathText(EXP_TREE, n.id) })))

/** 分类树第一层节点 (流水「第一层」筛选值域) —— 从 EXP_TREE roots 现算 */
export const EXP_TOP_NODES = computed(() => expRoots(EXP_TREE).map((n) => ({ code: n.id, name: expName(EXP_TREE, n.id) })))
