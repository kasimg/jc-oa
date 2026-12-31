// 会计科目表与「支出细目 → 科目」映射 —— /acctsubject 页的唯一事实源
// 侦察见 docs/sync/diff-R15-finance-menus.md §6；页面结构照 SRC web/src/pages/AcctSubjects.vue
// 种子逐字照 SRC java-app/src/main/resources/acct-subjects.json(63 条科目) 与 acct-map-default.json 的 expTree(26 条映射)。
// 双轨接线 (上线线 L19): 读 = 专用 GET /acct/subjects (回 {subjects, expMaps}, 照 SRC 端点形状; events 分录模板
//   无消费方照 F98 裁决不搬) —— 照 sysadmin 专用读变体模式, 非 bootstrap 键, 域开关 domainOn('acct')。
//   真轨模块自挂单飞预取, 换水整组覆写 reactive 数组 (不换引用, 页面 computed 原地跟着变);
//   空组不清空 (键缺省保留现值, OPT-18 口径); L23 起真轨数组初始空 (seedRows), 换水失败挂 BOOT_ERRORS
//   显式警示 (DataLoadBanner), 不回落种子。mock 轨 ('mock' 显式) 零网络、种子照旧。
// 后端 V35 acct_subject/acct_map 只落 node/debit/credit/note 批准列: leaf 服务端按编码树推导下发
//   (与 acctLeafCodes 同判据), warn 未落列 —— E5-1 的 ⚠ 由 SEED_WARNS 种子快照按 node 合并回显。
//
// 为什么 leaf 要从编码树现算、不信种子里的值：SRC AcctPolicy.deriveLeaf 明确弃用手工声明的 leaf，
// 判据只有一条「没有以 本编码. 开头的下级」。种子里有 8 条声明与推导不一致（如 1002 银行存款
// 声明汇总、实际无下级 = 明细；带辅助核算不等于有下级），照抄声明值会让期初录不进这些科目。
import { reactive } from 'vue'
import { get as apiGet } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, logHydrate, seedRows, unwrap, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { csvRow } from '@/utils/csv'
import { ACCT_EXP_MAP_SEED, ACCT_SUBJECTS_SEED } from './acct.seed'

/** 科目行。seed 里的 leaf 是「原站配置文件手工声明值」（不可信，仅留档比对），渲染一律用 acctSubjectRows 推导值 */
export interface AcctSubjectSeed {
  code: string
  name: string
  cat: string // 资产 / 负债 / 权益 / 成本 / 损益
  dir: '借' | '贷' // dir=借 表示借方增加；dir=贷 表示贷方增加
  leaf: boolean // 种子声明值，不参与渲染
  aux?: string[] // 辅助核算维度（账户 / 客户 / 项目 / 供应商 / 部门 / 员工）
  note?: string
}

/** 一条细目映射：借方科目 + 贷方科目（贷方可空 = 汇总节点，由事件模板补） */
export interface AcctExpMapSeed {
  node: string // 支出细目编码，与 exptree.ts 的 EXP_TREE.id 同源
  debit: string
  credit?: string
  note?: string
  warn?: string
}

/** reactive: 页面 computed 与导出 CSV 读同一份, API 轨换水整组原地覆写不换引用 (sysadmin 同款) */
export const ACCT_SUBJECTS = reactive<AcctSubjectSeed[]>(seedRows('acct', ACCT_SUBJECTS_SEED))

/** 细目映射源。顺序 = 表序（SRC 用 Object.entries 的插入序），E5-1 是唯一带 warn 的高危条目。
 *  reactive 同 ACCT_SUBJECTS: API 轨换水整组原地覆写。
 *  种子先落纯常量: SEED_WARNS 在模块加载时固化, 不能吃 reactive 数组 (L23 真轨初始空后为空) */
export const ACCT_EXP_MAPS = reactive<AcctExpMapSeed[]>(seedRows('acct', ACCT_EXP_MAP_SEED))

/** 明细科目集合：没有以「本编码.」开头的下级即为明细（SRC AcctPolicy.deriveLeaf 同判据） */
export function acctLeafCodes(seed: AcctSubjectSeed[] = ACCT_SUBJECTS): Set<string> {
  const hasChild = new Set<string>()
  for (const s of seed) {
    const dot = s.code.lastIndexOf('.')
    if (dot > 0) hasChild.add(s.code.slice(0, dot))
  }
  return new Set(seed.filter((s) => !hasChild.has(s.code)).map((s) => s.code))
}

/** 渲染用科目行：leaf 取推导值（种子声明值不参与判定） */
export function acctSubjectRows(seed: AcctSubjectSeed[] = ACCT_SUBJECTS): (Omit<AcctSubjectSeed, 'leaf'> & { leaf: boolean, declared: boolean })[] {
  const leaves = acctLeafCodes(seed)
  return seed.map((s) => ({ ...s, leaf: leaves.has(s.code), declared: s.leaf }))
}

/** 编码 → 名称（映射页签的「科目编码 名称」单元格用；SRC nameOf 同语义） */
export function acctSubjectNames(rows = acctSubjectRows()): Record<string, string> {
  return Object.fromEntries(rows.map((s) => [s.code, s.name]))
}

/**
 * 覆盖缺口与映射引用完整性由测试直接对 EXP_TREE / ACCT_EXP_MAPS 断言（SRC 是启动期校验，
 * 本页只读、页内不显示），故此处不导出额外查询函数。
 */

/** 导出科目表 CSV：列与 SRC exportSubjects 一致（明细列取推导值，名称不带缩进） */
export function acctSubjectsCsv(rows = acctSubjectRows()): string {
  const header = csvRow(['编码', '名称', '类别', '方向', '明细', '辅助核算'])
  const lines = rows.map((s) => csvRow([
    s.code, s.name, s.cat, s.dir, s.leaf ? '是' : '否', (s.aux || []).join('/'),
  ]))
  return [header, ...lines].join('\r\n')
}

// ════════════════ 双轨接线 (上线线 L19, 照 sysadmin 专用读变体模式) ════════════════
// 读 = 专用 GET /acct/subjects (sysadmin 同款「模块自挂单飞预取 + 页面 onMounted await 同一 Promise」,
// 非 bootstrap 键, 域开关 domainOn('acct')); 本域只读无写动作, 换水 = 两数组整组原地覆写。

/** 域开关: 缺省(未设置)实 API / 'mock' 全 mock / 域清单只开清单内域 (apiDomains.ts) */
export const ACCT_API_ON = domainOn('acct')

/** 后端响应行 (宽容 unknown, normalize 兜底; 照 exptree Dto 形状) */
interface SubjectDto {
  code?: unknown
  name?: unknown
  cat?: unknown
  dir?: unknown
  leaf?: unknown
  aux?: unknown
  note?: unknown
}
interface ExpMapDto {
  node?: unknown
  debit?: unknown
  credit?: unknown
  note?: unknown
}

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

/** 种子 ⚠ 快照: warn 未落库列 (批3·1 只批 node/debit/credit/note), 换水行按 node 合并回显 ——
 *  模块加载时固化, 后续换水覆写数组不影响这份快照 */
const SEED_WARNS = new Map<string, string | undefined>([
  ['E5-1', '增值税缴纳是**清偿负债**，不是费用 —— 借的是应交税费不是损益科目。这一条最容易映射错'],
])

/** 后端科目行 → AcctSubjectSeed: leaf 吃服务端推导值 (渲染仍由 acctSubjectRows 二次推导, 两端同判据);
 *  dir 只认「贷」其余归「借」; aux/note 空回落 undefined 与种子缺省形态一致 */
function toSubject(r: SubjectDto): AcctSubjectSeed {
  const aux = listOf<string>(r.aux)
  return {
    code: text(r.code),
    name: text(r.name),
    cat: text(r.cat),
    dir: r.dir === '贷' ? '贷' : '借',
    leaf: r.leaf === true,
    aux: aux && aux.length ? aux : undefined,
    note: text(r.note) || undefined,
  }
}

/** 后端映射行 → AcctExpMapSeed: warn 从种子快照按 node 合并 (E5-1 的 ⚠ 真轨仍显示) */
function toExpMap(r: ExpMapDto): AcctExpMapSeed {
  const credit = r.credit == null ? '' : text(r.credit)
  const note = text(r.note)
  return {
    node: text(r.node),
    debit: text(r.debit),
    credit: credit || undefined,
    note: note || undefined,
    warn: SEED_WARNS.get(text(r.node)),
  }
}

/** 科目表整组覆写 (非数组 = 保持现值不清空, OPT-18 口径; [] 视为没灌 seed 保留种子照 sysadmin) */
export function applyAcctSubjects(raw: unknown): void {
  const rows = listOf<SubjectDto>(raw)
  if (!rows || rows.length === 0) return
  ACCT_SUBJECTS.splice(0, ACCT_SUBJECTS.length, ...rows.map(toSubject))
}

/** 细目映射整组覆写 (同上) */
export function applyAcctExpMaps(raw: unknown): void {
  const rows = listOf<ExpMapDto>(raw)
  if (!rows || rows.length === 0) return
  ACCT_EXP_MAPS.splice(0, ACCT_EXP_MAPS.length, ...rows.map(toExpMap))
}

async function hydrateAcct(): Promise<void> {
  const env = await apiGet<Envelope<{ subjects?: SubjectDto[], expMaps?: ExpMapDto[] }>>('/acct/subjects')
  const d = unwrap(env, '读取会计科目')
  applyAcctSubjects(d.subjects)
  applyAcctExpMaps(d.expMaps)
}

let prefetch: Promise<void> | null = null

/**
 * 专用读预取 (单飞): 并发调用共用同一请求; 失败清槽, 下一处调用可重试。
 * 返回 rejected promise 让页面 onMounted 能把错误落成行内文案, 内部另挂 catch 兜住「模块自挂」那一路。
 * L23 换水失败显式化: 失败另挂 BOOT_ERRORS['acct'] (真轨初始空 + 警示条), 重试落位即清除。
 */
export function ensureAcct(): Promise<void> {
  if (!ACCT_API_ON) return Promise.resolve()
  const p = prefetch ?? (prefetch = hydrateAcct())
  p.then(() => {
    delete BOOT_ERRORS['acct']
  }, () => { /* 失败由下方 catch 统一挂 */ })
  p.catch((err: unknown) => {
    prefetch = null
    BOOT_ERRORS['acct'] = bootErrorText(err)
    logHydrate('acct', err)
  })
  return p
}

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 清单飞槽让下次 ensure 真发 GET, 失败静默走 BOOT_ERRORS */
export function refreshAcct(): Promise<void> {
  prefetch = null
  return ensureAcct()
}

// 模块作用域自挂第一枪 (main.ts / router 属禁改清单); 页面另有 onMounted await 同一 Promise。
if (ACCT_API_ON) void ensureAcct()
