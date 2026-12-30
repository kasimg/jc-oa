// E 簇 · 表格与列表页 (判据 = 2026-11-17 页面模板统一线五宿主定案 + 「一卡两段」模板:
// 操作列固定表头「操作」/ 筛选归 ListPane / 计数归 TablePager / 表格卡无内距 / 名称不做链接改 rowClick)。
// 全部 base 档 (存量冻结基线, 只减不增), 域刀逐域迁移后基线只降。
// 射程: 主站三目录 (views + components + layouts; portal/lab 射程外, 见 skeleton.mjs 头注)。
// bite = 规则自检夹具: planted 必命中 + compliant 必不命中 (tests/style-audit.test.ts ②)。

const mainFiles = (u) => [...u.viewFiles, ...u.componentFiles, ...u.layoutFiles]

/** 表格卡内距词 (card 类串上带任一即命中: 表格段内衬由 ListPane/OaTable 模板承载, 卡本体不留内距) */
const CARD_PAD = /(?:^|\s)(?:p-4|p-3|p-\[18px\]|card-pad)(?:\s|$)/

/** 行号 (1 基) */
const lineOf = (text, index) => text.slice(0, index).split('\n').length

/** 最近外层 card 判内距: 每个表格壳开标签前 300 字内最后一个 card 类串带内距词即命中
 *  (最后一个 = 最近外层; 筛选卡 flex-wrap 类串排除 —— 其内距是筛选段自己的, 表格卡在内层) */
const paddingCardLines = (text) => {
  const out = []
  for (const m of text.matchAll(/<(?:OaTable|ListPane)\b/g)) {
    const head = text.slice(Math.max(0, m.index - 300), m.index)
    const cards = [...head.matchAll(/class=(["'])([^"']*)\1/g)]
      .map((c) => c[2])
      .filter((cls) => /(?<![\w-])card(?![\w-])/.test(cls))
    const last = cards[cards.length - 1]
    if (last && !/flex-wrap/.test(last) && CARD_PAD.test(last)) out.push(lineOf(text, m.index))
  }
  return out
}

export const rules = [
  {
    id: 'ops-title-empty',
    tier: 'base',
    // 操作列空表头: type: 'actions' 列同时写 title: '' 的列配置 (= 「操作」标题已由组件兜底, 手写空串残留);
    // 两形态同咬 (同行对象内 title 在前 / type 在前, 允许中间夹 width/cellStyle 等属性)
    pick: mainFiles,
    detect: (text) =>
      (text.match(/title:\s*(['"])\1\s*,[^}]*type:\s*(['"])actions\2/g) || []).length +
      (text.match(/type:\s*(['"])actions\1[^}]*title:\s*(['"])\2\s*(?:[,}])/g) || []).length,
    bite: {
      // 反例: 操作列 title 空串 + type actions 共现
      planted: "{ key: 'op', title: '', width: 'w-[130px]', type: 'actions', acts: () => [] }\n",
      // 正例: 标题写「操作」
      compliant: "{ key: 'op', title: '操作', type: 'actions' }\n",
    },
  },
  {
    id: 'table-card-padding',
    tier: 'base',
    // 表格卡不留内距: OaTable/ListPane 最近外层 card 带 p-4 / p-3 / p-[18px] / card-pad 即命中
    // (一卡两段: 筛选条与表格段的内衬由 ListPane 模板承载; 筛选卡 flex-wrap 类串不计)
    pick: mainFiles,
    lines: paddingCardLines,
    detect: (text) => paddingCardLines(text).length,
    bite: {
      // 反例: 表格外套带内距的卡
      planted: '<div class="card p-4"><OaTable :cols="c" :rows="r" /></div>\n',
      // 正例: 卡本体无内距 (收缩链档)
      compliant: '<div class="card flex min-h-0 flex-col"><OaTable :cols="c" :rows="r" /></div>\n',
    },
  },
  {
    id: 'handwritten-search',
    tier: 'base',
    // 手拼「筛选 + 表格」两段式: 本文件有筛选控件 (OaSearch / 搜索 input / OaSelect) + <OaTable>
    // 而无 <ListPane (列表签必须 ListPane 一卡两段; 签组件内表格不在本页文本, 射程即本页)
    pick: mainFiles,
    detect: (text) =>
      !text.includes('<ListPane') &&
      text.includes('<OaTable') &&
      /<OaSearch|<input[^>]*placeholder="[^"]*搜|<OaSelect/.test(text)
        ? 1
        : 0,
    bite: {
      // 反例: 手拼筛选行 + 裸 OaTable
      planted: '<div class="flex flex-wrap items-center gap-2">\n  <input class="inp h-9 pl-9" placeholder="搜索…">\n  <OaSelect v-model="q" :options="opts" />\n</div>\n<OaTable :cols="cols" :rows="rows" />\n',
      // 正例: ListPane 唯一列表壳
      compliant: '<ListPane :filters="filters" />\n',
    },
  },
  {
    id: 'rowclick-policy',
    tier: 'base',
    // 名称列不做单独链接: #cell-<key> 槽内 800 字窗口出现 <RouterLink 或 <a (有详情目标必 rowClick 整行)
    pick: mainFiles,
    detect: (text) =>
      (text.match(/<template\s+#cell-[\w-]+[\s\S]{0,800}?(<RouterLink|<a\s)/g) || []).length,
    bite: {
      // 反例: 名称列挂 RouterLink
      planted: '<template #cell-name><RouterLink :to="/c/1">{{ row.name }}</RouterLink></template>\n',
      // 正例: 整行 rowClick
      compliant: '<OaTable :cols="c" :rows="r" :row-click="go" />\n',
    },
  },
]
