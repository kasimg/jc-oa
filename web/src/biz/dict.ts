// 系统字典维护口径 — 照 SRC biz/dict.js 对应段转写 (F116, diff-R16 §7)
// 三态: 普通字典(标识+名称,自由增删) / 只改叫法型(payWay,编码在代码里认) / keyed(资产域两本 assetOrg/assetCat:
// 英文标识嵌资产编号=生成时快照, 业务引用走行 id —— keyed 先行刀 2026-10-19 定稿)
// 回字符串 = 拒绝的理由; 回数组/对象 = 可以写 —— 与 SRC 同一约定。
// 职责表锚点(docs/归档/任务计划-字典管理-2026-10-19.md 附录): dict_label=显示名恒可改 /
// dict_code=英文标识全系统唯一口径(可补填可改不可清空, 资产编码拼接吃它=快照) /
// dict_value=内部值(coded=代码绑定字面量·keyed=两位码保留轨待自然消亡·其余=label);
// 前端消费只走本文件语义方法(dictEntries/dictLabels/dictChipText), 直查直摸平行数组=破封装。
import type { DictRow } from '@/data/system'

/** 字典行一条出口: label=显示名, code=英文标识(''=未设,不占位) */
interface DictEntry { label: string; code: string }

/** 字典读出口单源 (T1): 外部不摸 values/keys 平行数组 —— 下标对齐产 entries,
 *  keys[i] 缺失/undefined → code=''(trim 过), row undefined → []。
 *  签名是「行注入」而非「类型码注入」—— biz→data 值依赖被 A1 红线拦死(豁免只减不增),
 *  只剩 import type 这条豁免路; 翻案留痕见 docs/归档/任务计划-字典管理-2026-10-19.md (T4 补注)。 */
export function dictEntries(row: Pick<DictRow, 'values' | 'keys'> | undefined): DictEntry[] {
  if (!row) return []
  return row.values.map((label, i) => ({ label, code: (row.keys?.[i] ?? '').trim() }))
}

/** keyed 行出口 (W2 换 id 面): id=行主键(业务引用锚点, S1 起 DICT 单元格回灌 / 保存响应回行),
 *  code=英文标识(idents 回落 keys —— mock 轨种子 keys 即标识, hydrate/保存回行后才住 idents), label=显示名 */
export function keyedEntries(row: Pick<DictRow, 'values' | 'keys' | 'ids' | 'idents'> | undefined): { id: string; code: string; label: string }[] {
  if (!row) return []
  return row.values.map((label, i) => ({
    id: row.ids?.[i] ?? '',
    code: (row.idents?.[i] ?? row.keys?.[i] ?? '').trim(),
    label,
  }))
}

/** 下拉糖衣 = entries 只取 label —— `findDictRow('x')?.values ?? []` 的零行为替换品 */
export function dictLabels(row: Pick<DictRow, 'values' | 'keys'> | undefined): string[] {
  return dictEntries(row).map((e) => e.label)
}

/** 展示规则唯一实现点: 有标识 `名称（标识）`(全角括号, 与 SysDictTab 现写法同文); 无标识(空串/纯空白)纯名称。
 *  序号占位不在这条规则里 —— 缺标识就是纯名称, 绝不再造「(1)(2)」序号 (CT4 序号占位已退役)。 */
export function dictChipText(e: DictEntry): string {
  const code = e.code.trim()
  return code ? `${e.label}（${code}）` : e.label
}

/** 不在「字典管理」列表维护的那几本,每条写清楚归谁管 ——
 *  「这本比较特殊」不是理由: 那种含糊会让下一个人把它当成遗漏又加回来 (SRC DICT_ELSEWHERE 逐字)。 */
export const DICT_ELSEWHERE: Record<string, string> = {
  payerInfo: '打款公司信息（抬头/地址/电话），在本页下方「打款公司」维护',
  payer: '付款主体 = 打款公司的简称列表，随下方「打款公司」保存同步，不单独维护',
  materialTerm: '材料有效期，在「供应商管理」的材料时效设置里维护',
  costHooks: '成本挂点，在「成本管理」里配',
  costHookLogs: '成本挂点的变更日志，只读',
  tagVals: '标签值：每个标签分类在上表单独一行（如「项目标签」），标识符 + 名称',
  sysParams: '系统参数，见本页「参数配置」',
  flowParams: '流程参数，见本页「参数配置」',
  matchParams: '流水匹配参数，在「银行流水」的规则里配',
  settleParams: '结算参数，在「结算管理」里配',
  boardYears: '看板年份跨度，跟着看板走',
  base_expense_category: '基地支出分类，在「基地经营 → 基地支出」分类字典中维护（不含自营工资）',
}

/** 只改叫法型: 编码是代码里认的 (MONTHLY_MID…), 增一项代码不认识, 只能改显示名 */
export const CODE_BOUND_DICTS: Record<string, string> = { payWay: '付款周期' }
export const isCodeBound = (key: string): boolean => Object.hasOwn(CODE_BOUND_DICTS, key)

/** keyed 型 (资产域两本): 英文标识嵌资产编号=生成时快照 (改标识不影响已发编号与存量引用), 业务引用走行 id;
 *  可以新增、不能删除 */
export const KEYED_DICTS: Record<string, string> = { assetOrg: '使用部门', assetCat: '资产类别' } // assetOrg 显示名 2026-11-02 改 (V195 同步库行)
export const isKeyedDict = (key: string): boolean => Object.hasOwn(KEYED_DICTS, key)

/** 执行环节字典值禁用加号（复合环节如「标+检」不能再新建，必须拆成原子环节） */
export const STAGE_PLUS_MSG = '执行环节不能带 + 或 ＋ —— 执行环节必须是原子环节，不能写成「标+检」这种组合'
export const hasStagePlus = (v: string): boolean => /[+＋]/.test(v)

/** 标识/标识符统一规则: 英文字母、数字、- 和 _,最长 32 位 */
export const DICT_CODE_RE = /^[A-Za-z0-9_-]{1,32}$/

/** 字典类型编码 (CT1② 新建类型, bootstrap DICT 键名): 字母开头, 存量 payWay/customer_industry 同式 (后端同式拦截) */
export const DICT_TYPE_RE = /^[A-Za-z][A-Za-z0-9_]{0,31}$/

/** 编辑行统一形状: v=标识/编码, t=名称, was=原名称(新增行留空), wasV=原标识(空=还没保存过,可补填);
 *  id=行主键 JSON 串 (keyed S2b 行级 diff 透传, 新增行与普通字典不设='') */
export interface DictEditRow {
  v: string
  t: string
  was: string
  wasV: string
  id?: string
}

/** 字典数组 → 编辑行 (普通字典): 历史项没标识的 wasV 空, 可补填; 有标识的 wasV 留档 (CT2 锁解除: 已存可改, 唯不能清空) */
export function plainDictRows(values: string[], keys: string[] = []): DictEditRow[] {
  return values.map((t, i) => {
    const v = (keys[i] ?? '').trim()
    return { v, t: t.trim(), was: t.trim(), wasV: v }
  })
}

/** 校验并产出普通字典要写回的样子 (SRC plainDictNext 逐字; CT4 翻案 :101 定案 ——
 *  标识不必填, 不填落空串: 后端 dict_code 存 NULL、单据认名称, 界面按序号占位, 事后可在抽屉补填)。 */
export function plainDictNext(rows: DictEditRow[]): { names: string[]; keys: string[] } | string {
  const next = rows.map((r) => ({
    v: String(r.v).trim(),
    t: String(r.t).trim(),
    was: r.was || '',
    wasV: r.wasV || '',
  }))
  if (!next.length) return '至少保留 1 个枚举值'
  const codes = new Set<string>()
  const names = new Set<string>()
  for (const r of next) {
    if (!r.t) return `标识 ${r.v || '（空）'} 那一行还没填名称`
    // CT2 锁解除: 已存标识可改 (标识走 codes 轨, 后端来者不拒); 唯独不能清空 ——
    // 后端对空码按同名称保留原标识 (DictService.saveValues), 放行 = 界面与库静默不一致
    if (r.wasV && !r.v)
      return `「${r.t}」的标识不能清空 —— 已存的标识只能改，不能删`
    if (r.v && !DICT_CODE_RE.test(r.v))
      return `标识「${r.v}」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位`
    if (r.v) {
      const k = r.v.toLowerCase()
      if (codes.has(k)) return `标识 ${r.v} 重复了`
      codes.add(k)
    }
    if (names.has(r.t)) return `名称「${r.t}」重复了`
    names.add(r.t)
  }
  return { names: next.map((r) => r.t), keys: next.map((r) => r.v) }
}

/** 自动取号撞满两位的统一文案 (biz/data 两轨共用, CT5 二期 T2) */
export const DICT_CODE_EXHAUSTED = '两位数标识已用满 (01~99)，请手填一个英文标识'

/** 两位数字最小未占用 (T2 快捷入口自动取号, 原站口径 01 起逐个试): 占用判忽略大小写 (与查重同律);
 *  01~99 全占 → undefined (两位封顶是原站语义, 不外溢成三位), 调用方报 DICT_CODE_EXHAUSTED */
export function nextFreeDictCode(keys: string[] | undefined): string | undefined {
  const taken = new Set((keys ?? []).map((k) => k.trim().toLowerCase()).filter(Boolean))
  for (let n = 1; n <= 99; n++) {
    const c = String(n).padStart(2, '0')
    if (!taken.has(c)) return c
  }
  return undefined
}

/** 就地追加一条 (CT4 统一快捷入口; T2 起标识留空自动取号): 名称必填且不与现有重名;
 *  标识留空 → nextFreeDictCode 自动补号 (01 起最小未占用), 填了过 DICT_CODE_RE。
 *  回整表形状交 saveDictValues 全量覆写 —— keys 与 values 下标对齐, 既有行的标识原样保留;
 *  回字符串 = 拒绝理由。只服务普通字典 (keyed 编码嵌资产编号=标识必填不取号、coded 不可增删, 都不走这里)。 */
export function dictAppend(
  values: string[],
  keys: string[] | undefined,
  name: string,
  key: string,
): { values: string[]; keys: string[] } | string {
  const t = name.trim()
  if (!t) return '名称不能为空'
  if (values.includes(t)) return `名称「${t}」已经存在`
  const k = key.trim() || nextFreeDictCode(keys)
  if (!k) return DICT_CODE_EXHAUSTED
  if (!DICT_CODE_RE.test(k))
    return `标识「${k}」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位`
  return { values: [...values, t], keys: [...(keys ?? values.map(() => '')), k] }
}

/** 校验并产出 keyed 字典要写回的样子 (keyed 先行刀 W1 与 plain 并构; S2b 行级 diff 另送 ids):
 *  行结构 (plainDictRows 构造, 抽屉对已存行附 id) 与校验链全同 plainDictNext —— 标识可改不可清空、
 *  名称随时改、查重忽略大小写; 差异 = 新增行英文标识必填 (资产编号拼接要用, S3 发号取码)。
 *  ids = 行 id 透传 (新增行 '' 占位), 后端按行 id 对账: 命中 UPDATE 保 id / 无 id INSERT / 缺行 DELETE
 *  —— 改名不再换行 id, id 引用 (业务引用走 sys_dict_data.id) 的稳定性前提。
 *  已存行不可删由抽屉无删除钮保证 (全量 diff 语义, 校验层无行账可对)。 */
export function keyedDictNext(rows: DictEditRow[]): { names: string[]; keys: string[]; ids: string[] } | string {
  const i = rows.findIndex((r) => !r.was && !String(r.v).trim())
  if (i >= 0) return `第 ${i + 1} 项还没填英文标识 —— 资产编号要用`
  const next = plainDictNext(rows)
  if (typeof next === 'string') return next
  return { ...next, ids: rows.map((r) => r.id || '') }
}

/** 校验只改叫法型 (SRC dictNext): 数量必须与原来一致, 只换显示名 */
export function codedDictNext(oldCount: number, vals: string[]): string[] | string {
  if (vals.length !== oldCount)
    return `这本字典的枚举值带编码，只能改叫法、不能增删（原有 ${oldCount} 项，现在 ${vals.length} 项）`
      + ' —— 增删要连代码里认的那个编码一起改'
  return vals.map((v) => String(v).trim())
}

/** 哪些行 id 已被资产档案的对应列占住 (「已被资产引用」badge 判据, W2 换 id 面 2026-10-19):
 *  asset_item.org/cat 现值 = sys_dict_data 行 id 文本 (S3 V62 刷轨, 写侧归一三认落 id),
 *  直接集合比对; V62 未命中存量 (中文名/空串留原值) 自然不命中 —— 删行已由「已存不可删」拦,
 *  badge 只是把「动了会断引用」的行标出来。 */
export function usedDictIds(items: { org?: string; cat?: string }[], which: 'org' | 'cat'): Set<string> {
  const out = new Set<string>()
  for (const a of items) {
    const v = String(a[which] || '').trim()
    if (v) out.add(v)
  }
  return out
}

// —— 打款公司新增/编辑 (F118 · SRC biz/dict.js payerNext 同文) ——

/** 打款公司一行 (简称=标识符) 的最小形状, data/system 的 PayCompany 结构兼容 */
interface PayerRow { short: string; full: string; addr: string; tel: string }

/** 新增 / 编辑一家打款公司，返回整张新表或拒绝理由。`was` 是编辑前的简称（新增时留空）。 */
export function payerNext(list: PayerRow[], f: PayerRow & { was?: string }, used: Set<string> = new Set()): PayerRow[] | string {
  const old = Array.isArray(list) ? list : []
  const row = { short: String(f.short || '').trim(), full: String(f.full || '').trim(),
    addr: String(f.addr || '').trim(), tel: String(f.tel || '').trim() }
  if (!row.short) return '简称必填 —— 结算申请上选的就是它'
  if (!row.full) return '全称必填 —— 结算单抬头印的是全称'
  if (old.some(p => p.short === row.short && p.short !== f.was)) return `简称「${row.short}」已经存在`
  // 简称就是打款公司的标识符：结算申请 / 结算单存的是它，一经保存就不改（全称、地址、电话随时改）
  if (f.was && f.was !== row.short)
    return `简称是标识符，不能改（原来是「${f.was}」）${used.has(f.was) ? '，它已经被结算单据引用' : ''} —— 全称、地址、电话可以改`
  if (!f.was) return [...old, row]
  return old.map(p => (p.short === f.was ? { ...p, ...row } : p))
}

// —— 付款时机 (F118 · SRC biz/dict.js settleParamsNext 同文) ——

/**
 * 付款时机：只剩「期望完成日」一个参数（早 / 晚阈值已下线，付款日由付款月份 + 付款方式决定）。
 * 必须是 1~31 的整数 —— 结算催促记录按它判"本月该完成了没有"。
 * 回字符串 = 拒绝的理由；回对象 = 要写回的 settleParams。
 */
export function settleParamsNext(dueDay: unknown): { dueDay: number } | string {
  const s = String(dueDay ?? '').trim()
  if (!/^\d+$/.test(s) || +s < 1 || +s > 31) return '期望完成日须为 1~31 的整数'
  return { dueDay: +s }
}
