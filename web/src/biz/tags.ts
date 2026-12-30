// 标签值规则单源 — 照 SRC biz/dict.js 标签段 (207-290) 逐字对齐 (F117, diff-R16 §7)
// 每个标签 = 标识符 + 名称: 标识符一经保存不能改、名称随时能改; 项目/供应商身上挂的是名称,
// 改名要连带把挂着旧名字的行一起换过来 (tagRenames 算清单, 调用方回写); 已挂上的标签不能删。

/** 标签值: v=标识符, t=名称。缺标识 (裸字符串历史数据 / {v:''}) = 空串 (还没保存过标识),
 *  出口层不造序号占位; 展示规则在 biz/dict 的 dictChipText (缺标识纯名称) */
export interface TagVal {
  v: string
  t: string
}

/** 标签编辑行: was/wasV 是这一行原来的名称/标识符 (新增行留空); wasV 非空 = 标识已固定, 不能再改 */
export interface TagEditRow extends TagVal {
  was: string
  wasV: string
}

/** 标签值统一成 {v,t}。缺标识 (裸字符串历史数据 / {v:''}) 一律落空串, 不再造「(1)(2)」序号占位 (T2); 空名称的项丢弃 */
export function tagItems(list: unknown): TagVal[] {
  const arr = Array.isArray(list) ? list : []
  return arr
    .map((x) =>
      x && typeof x === 'object'
        ? { v: String((x as { v?: unknown }).v ?? '').trim(), t: String((x as { t?: unknown }).t ?? '').trim() }
        : { v: '', t: String(x ?? '').trim() })
    .filter((x) => x.t)
}

/** 只要名称 (项目 / 供应商身上存的就是它) */
export function tagNames(list: unknown): string[] {
  return tagItems(list).map((x) => x.t)
}

/**
 * 编辑行。tagItems 已不造序号占位 (T2), 判据随之死掉: v 空 = 还没保存过标识, 可补填; v 非空 = 已存, 锁死。
 * 行为差 (修正不是回归): 真存过纯数字标识 (如 "3", TAG_CODE_RE 允许) 旧判据「v===序号」误判为占位可改, 新逻辑按已存锁死。
 */
export function tagEditRows(list: unknown): TagEditRow[] {
  return tagItems(list).map((x) => ({ ...x, was: x.t, wasV: x.v }))
}

/** 每个标签名被多少个项目 / 供应商挂着 */
export function tagUsage(projects: { tags?: unknown }[], suppliers: { tags?: unknown }[]): Map<string, number> {
  const m = new Map<string, number>()
  const add = (t: string): void => {
    const k = String(t || '').trim()
    if (k) m.set(k, (m.get(k) || 0) + 1)
  }
  for (const p of projects) for (const t of Array.isArray(p.tags) ? (p.tags as string[]) : []) add(t)
  for (const s of suppliers) for (const t of Array.isArray(s.tags) ? (s.tags as string[]) : []) add(t)
  return m
}

export const TAG_CODE_RE = /^[A-Za-z0-9_-]{1,32}$/

/**
 * 校验并产出要写回的标签值。回字符串 = 拒绝的理由 (短路首命中); 回数组 = 可以写。
 * 校验序照 SRC tagsNext: 名称必填 → 标识符必填 → 标识符合规 → 标识符不重复 (大小写不敏感) → 名称不重复 → 已固定标识不得改。
 */
export function tagsNext(rows: TagEditRow[]): TagVal[] | string {
  const next = rows.map((r) => ({
    v: String(r.v).trim(),
    t: String(r.t).trim(),
    was: r.was || '',
    wasV: r.wasV || '',
  }))
  const codes = new Set<string>()
  const names = new Set<string>()
  for (const r of next) {
    if (!r.t) return `标识符 ${r.v || '（空）'} 那一行还没填名称`
    if (!r.v) return `「${r.t}」还没填标识符 —— 标识符必填`
    if (!TAG_CODE_RE.test(r.v)) return `「${r.t}」的标识符「${r.v}」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位`
    const ck = r.v.toLowerCase()
    if (codes.has(ck)) return `标识符「${r.v}」重复了 —— 标识符要能唯一认出一个标签`
    codes.add(ck)
    if (names.has(r.t)) return `名称「${r.t}」重复了`
    names.add(r.t)
  }
  for (const r of next)
    if (r.wasV && r.wasV !== r.v) return `「${r.t}」的标识符不能改（原来是 ${r.wasV}）—— 标识符一经保存就固定，名称可以改`
  return next.map((r) => ({ v: r.v, t: r.t }))
}

/** 这次保存里改了名的标签: [{from, to}]。调用方据此把项目 / 供应商身上的旧名字换成新名字 */
export function tagRenames(rows: TagEditRow[]): { from: string, to: string }[] {
  return rows
    .filter((r) => r.was && String(r.t || '').trim() && r.was !== String(r.t).trim())
    .map((r) => ({ from: r.was, to: String(r.t).trim() }))
}

/** 一行 (项目 / 供应商) 的 tags 按改名清单换过之后的样子; 没变返回 null (不用回写) */
export function renameTagsOn(row: { tags?: unknown }, renames: { from: string, to: string }[]): string[] | null {
  const tags = Array.isArray(row.tags) ? (row.tags as string[]) : []
  const map = new Map(renames.map((r) => [r.from, r.to]))
  if (!tags.some((t) => map.has(t))) return null
  return [...new Set(tags.map((t) => map.get(t) || t))]
}

/** 删除一个已有标签前先问: 挂着的不能删 */
export function tagRemoveWhy(name: string, usage: Map<string, number>): string {
  return usage.get(name)
    ? `「${name}」已经挂在 ${usage.get(name)} 个项目 / 供应商上，不能删除` : ''
}
