// 下拉与人员选择的搜索口径（0924-01 同步，借 SRC/web/src/biz/selectSearch.js 的纯函数层）。
//
// 只放纯函数：「输入这串字该留下哪几项」。MultiSelect 与后续要接的搜索下拉共用这一份，
// 免得同一个搜索框在两个控件里认不同的字。

export interface SearchOption {
  label: string
  value: string
}

/**
 * 归一化：大小写不敏感、全角转半角、去掉空白与常见分隔符。
 *
 * 去分隔符是必须的 —— 选项常显示成「TEST-CUS-甲公司（TEST-CUS-k01）」，
 * 按编号找时会直接打 "k01"，也可能打 "cusk01"；保留 "-（）" 会让后者匹配不上。
 */
export function normKey(s: unknown): string {
  return String(s == null ? '' : s)
    .replace(/[！-～]/g, (c) => String.fromCharCode(c.charCodeAt(0) - 0xfee0))
    .replace(/　/g, ' ')
    .toLowerCase()
    .replace(/[\s\-_/\\.,:;()[\]{}·、，。：；（）]/g, '')
}

/**
 * 单项是否命中。查询按空格拆成多个词，**每个词都要命中**（与关系）。
 *
 * 与关系而不是或关系：打 "甲 k01" 的意图是「同时满足」，
 * 用或关系会把整张表都留下来，等于没筛。
 */
export function matchOption(opt: SearchOption, query: string): boolean {
  const terms = String(query || '').trim().split(/\s+/).filter(Boolean)
  if (!terms.length) return true
  const hay = normKey(`${opt.label} ${opt.value}`)
  return terms.every((t) => {
    const k = normKey(t)
    return k === '' || hay.includes(k)
  })
}

/** 过滤选项。空查询原样返回；有查询时占位项（value 为空）一并参与匹配后被筛掉 —— 打了字还留着它只会占掉第一行高亮位。 */
export function filterOptions<T extends SearchOption>(opts: T[], query: string): T[] {
  const list = Array.isArray(opts) ? opts : []
  const q = String(query || '').trim()
  if (!q) return list.slice()
  return list.filter((o) => o.value !== '' && matchOption(o, q))
}
