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
    tier: 'hard',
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
    tier: 'hard',
    // 手拼「筛选 + 表格」两段式: 本文件有筛选控件 (OaSearch / 搜索 input / OaSelect) + <OaTable>
    // 而无 <ListPane (列表签必须 ListPane 一卡两段; 签组件内表格不在本页文本, 射程即本页)
    pick: mainFiles,
    lines: (text) => {
      if (text.includes('<ListPane') || !text.includes('<OaTable')) return []
      // 裸手写搜索 input + OaTable 任何场景都拦截（弹窗/抽屉内也必须换用 OaSearch）
      const rawSearch = text.match(/<input[^>]*placeholder="[^"]*搜/)
      if (rawSearch) return [lineOf(text, rawSearch.index ?? 0)]
      // 根元素为 Drawer 的抽屉允许使用标准 OaSearch / 表单 OaSelect（不接管主页面 FilterRail）
      if (/<template>\s*<Drawer\b/.test(text)) return []
      // 剥离嵌套 Drawer、表单字段 OaFormField 与表格单元格 #cell-* 槽后再判定是否手拼筛选条
      const stripped = text
        .replace(/<Drawer\b[\s\S]*?<\/Drawer>/g, '')
        .replace(/<OaFormField\b[\s\S]*?<\/OaFormField>/g, '')
        .replace(/<template\s+#cell-[\w-]+[\s\S]*?<\/template>/g, '')
      const m = stripped.match(/<OaSearch|<OaSelect/)
      if (!m) return []
      const orig = text.match(m[0] === '<OaSearch' ? /<OaSearch/ : /<OaSelect/)
      return [lineOf(text, orig?.index ?? 0)]
    },
    detect: (text) => {
      if (text.includes('<ListPane') || !text.includes('<OaTable')) return 0
      if (/<input[^>]*placeholder="[^"]*搜/.test(text)) return 1
      if (/<template>\s*<Drawer\b/.test(text)) return 0
      const stripped = text
        .replace(/<Drawer\b[\s\S]*?<\/Drawer>/g, '')
        .replace(/<OaFormField\b[\s\S]*?<\/OaFormField>/g, '')
        .replace(/<template\s+#cell-[\w-]+[\s\S]*?<\/template>/g, '')
      return /<OaSearch|<OaSelect/.test(stripped) ? 1 : 0
    },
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
  {
    id: 'page.no-max-height-460',
    tier: 'hard',
    // 业务列表禁硬编码 max-height: 460px / max-h-[460px] (ADR 0028 §8: 列表高度全站自适应; 注释与命令面板 min(60vh,460px) 不咬)
    pick: mainFiles,
    detect: (text) => {
      const code = text
        .replace(/<!--[\s\S]*?-->/g, '')
        .replace(/\/\*[\s\S]*?\*\//g, '')
        .replace(/(^|[^:\w"'\\])\/\/[^\n]*/g, '$1')
      return (code.match(/max-height\s*:\s*460px|max-h-\[460px\]/g) || []).length
    },
    bite: {
      planted: '<div class="oa-scroll" style="max-height: 460px"><OaTable :cols="c" :rows="r" /></div>\n',
      compliant: '<div class="oa-scroll"><OaTable :cols="c" :rows="r" /></div>\n',
    },
  },
  {
    id: 'page.no-pager-mt-auto',
    tier: 'hard',
    // 页脚 TablePager 禁 mt-auto (ADR 0028 §8: 页脚紧跟最后一行，消除悬空留白)
    pick: mainFiles,
    detect: (text) =>
      (text.match(/<TablePager\b[^>]*\bmt-auto\b/g) || []).length +
      (/table-pager[\s\S]{0,120}\bmt-auto\b/.test(text) ? 1 : 0),
    bite: {
      planted: '<TablePager class="mt-auto" :total="total" />\n',
      compliant: '<TablePager :total="total" />\n',
    },
  },
  {
    id: 'page.no-board-filter-panel',
    tier: 'hard',
    // 全站看板禁使用内容区顶部独立筛选条 BoardFilterPanel (ADR 0028 §2: 统一迁入左侧 FilterRail)
    pick: mainFiles,
    detect: (text) => (text.match(/<BoardFilterPanel[\s>/]/g) || []).length,
    bite: {
      planted: '<template>\n  <BoardFilterPanel :filters="filters" />\n</template>\n',
      compliant: '<template>\n  <KpiStrip :items="kpis" />\n</template>\n',
    },
  },
]
