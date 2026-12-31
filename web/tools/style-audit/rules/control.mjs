// C 簇 · 控件与档位 (判据 = docs/归档/任务计划-样式全量审计-2026-11-16.md §3.1 C 簇
// + 本刀增量 ctrl.deep-override, 见 docs/任务计划-组件判定与样式审计-2026-11-16.md §3.1)
// 射程: 主站三目录 (portal/lab 射程外, 见 skeleton.mjs 头注); 钦定件本体 (OaSearch/Drawer 等)
// 逐条内建豁免 —— 它们就是档位定义处。
// lines = 命中行号数组 (可选; 有 lines 的规则由 style-audit.mjs 做 line 级 ignore 过滤后计数)。

const mainFiles = (u) => [...u.viewFiles, ...u.componentFiles, ...u.layoutFiles]

/** 字号档位表 (tokens.md §1: 档外禁) */
const FONT_SCALE = new Set(['10.5', '11', '11.5', '12', '12.5', '13', '13.5', '15', '17', '21', '22'])

/** 行号 (1 基) */
const lineOf = (text, index) => text.slice(0, index).split('\n').length

/** 搜索框 input (class 有 .inp 形态 + placeholder 含「搜」) 的命中判定 —— 返回行号数组 */
function searchBoxLines(text, { bad }) {
  const out = []
  for (const m of text.matchAll(/<input[^>]*>/g)) {
    const tag = m[0]
    if (!/placeholder="[^"]*搜/.test(tag) || !/class="[^"]*\binp\b/.test(tag)) continue
    if (bad(tag)) out.push(lineOf(text, m.index))
  }
  return out
}

export const rules = [
  {
    id: 'ctrl.deep-override',
    tier: 'hard',
    // 禁 :deep 覆写通用组件内部样式 (预设不够 → 改组件预设走组件演进, 消费方只许 props/布局档)
    // 射程: views+layouts —— components/** (排除 lab) = 组件自身目录白名单
    // (组件 scoped style 穿透自己模板是实现细节; 违约形态是消费方 :deep 咬通用件内部类;
    //  portal 切片 2 起移出射程 —— 轻工程零钦定件, 与 lab 同待遇)
    pick: (u) => [...u.viewFiles, ...u.layoutFiles],
    detect: (text) =>
      [...text.matchAll(/<style[^>]*>([\s\S]*?)<\/style>/g)].reduce(
        (n, m) => n + (m[1].match(/:deep\(/g) || []).length,
        0,
      ),
    bite: {
      // 反例 (判据表原文): :deep 覆写选择件内部样式
      planted: '<style scoped>\n:deep(.oa-select-trigger) { border-radius: 0; }\n</style>\n',
      // 正例: 组件 props / 布局档 (不碰内部样式)
      compliant: '<template>\n  <OaSelect v-model="q" size="md" />\n</template>\n',
    },
  },
  {
    id: 'ctrl.btn-tier',
    tier: 'hard',
    // 按钮 class 必须含 .btn (或 .oa-row-act/.icon-btn); 禁自拼 bg-* 彩底操作钮 —— 初筛只咬
    // 「无 btn 词 + 语义色实底」形态; 文字链 (hover:underline, 定案 11 合法形态) 与中性底
    // (bg-bg 分段签/排序头) 不咬, .btn 档上的 bg- 覆盖同咬
    // (无 btn 词 + 语义色实底; 日期选择器底层日历格/确认原语本体豁免)
    pick: (u) => mainFiles(u).filter((f) => !/(OaDateCalendarGrid|OaDateField|OaRangeField)\.vue$/.test(f)),
    detect: (text) =>
      [...text.matchAll(/<button[^>]*class="([^"]*)"/g)]
        .map((m) => m[1])
        .filter(
          (cls) =>
            !/(^|\s)(btn|oa-row-act|icon-btn)(\s|$)/.test(cls) &&
            /(?<![\w-])bg-(?:accent|up|down|warn|info)(?![\w-])/.test(cls),
        ).length,
    bite: {
      // 反例 (判据行原文): 自拼 bg-* text-white rounded
      planted: '<button class="bg-accent rounded-[7px] px-3 py-1.5 text-white">保存</button>\n',
      // 正例: .btn 档位单源
      compliant: '<button class="btn primary">保存</button>\n',
    },
  },
  {
    id: 'ctrl.textarea-unique',
    tier: 'hard',
    // textarea 唯一档三件套 (min-h-72 + auto-grow, 样式统一刀6); 禁 rows 属性
    pick: mainFiles,
    detect: (text) => (text.match(/<textarea[^>]*\brows=/g) || []).length,
    bite: {
      // 反例: rows 定高
      planted: '<textarea v-model="v" rows="6" class="inp"></textarea>\n',
      // 正例: 唯一档 (高度由组件档位承载)
      compliant: '<textarea v-model="v" class="inp min-h-[72px]"></textarea>\n',
    },
  },
  {
    id: 'ctrl.checkbox-16',
    tier: 'hard',
    // 勾选/单选 16px + accent-accent (样式统一刀6); 初筛咬缺 accent-accent 的原生 checkbox/radio
    // (整标签判定, 属性序无关 —— class 写在 type 前的形态不漏; OaChoiceField 本体合规无需豁免)
    pick: mainFiles,
    detect: (text) =>
      [...text.matchAll(/<input[^>]*>/g)].filter(
        (m) => /type=(["'])(?:checkbox|radio)\1/.test(m[0]) && !/accent-accent/.test(m[0]),
      ).length,
    bite: {
      // 反例: 原生勾选无主题色
      planted: '<input v-model="ok" type="checkbox" class="h-4 w-4">\n',
      // 正例: 16px + accent-accent
      compliant: '<input v-model="ok" type="checkbox" class="h-4 w-4 accent-accent">\n',
    },
  },
  {
    id: 'ctrl.search-pl9',
    tier: 'hard',
    // 搜索框 = .inp + pl-9 + Search 图标 (样式统一刀6; OaSearch 为唯一件)。初筛: .inp 形态 +
    // placeholder 含「搜」而 class 缺 pl-9 = 裸搜索框; 嵌入式迷你过滤 (border-0 bg-transparent
    // 非 .inp 形态) 不咬。四处真违约存量走 line 级 ignore (待 OaSearch 换装刀)
    pick: (u) => mainFiles(u).filter((f) => !f.endsWith('OaSearch.vue')),
    lines: (text) => searchBoxLines(text, { bad: (tag) => !/pl-9/.test(tag) }),
    detect: (text) => searchBoxLines(text, { bad: (tag) => !/pl-9/.test(tag) }).length,
    bite: {
      // 反例: 裸搜索框 (无图标位)
      planted: '<input v-model="kw" class="inp h-9 w-full text-[13px]" placeholder="搜索…">\n',
      // 正例: pl-9 图标位 (或直接 OaSearch)
      compliant: '<input v-model="kw" class="inp h-9 w-full pl-9 text-[13px]" placeholder="搜索…">\n',
    },
  },
  {
    id: 'ctrl.filter-36',
    tier: 'hard',
    // 筛选条 36px 一档 (E6: 搜索框 h-9 同规); 初筛: .inp 搜索框 h-8 (32px 档外) 即违约。
    // org 树签左栏 1 处存量走 line 级 ignore (紧凑位, 待裁决)
    pick: (u) => mainFiles(u).filter((f) => !f.endsWith('OaSearch.vue')),
    lines: (text) => searchBoxLines(text, { bad: (tag) => /\bh-8\b/.test(tag) }),
    detect: (text) => searchBoxLines(text, { bad: (tag) => /\bh-8\b/.test(tag) }).length,
    bite: {
      // 反例: 筛选搜索框 32px 矮档
      planted: '<input v-model="kw" class="inp h-8 w-full pl-9" placeholder="搜索…">\n',
      // 正例: h-9 = 36px 一档
      compliant: '<input v-model="kw" class="inp h-9 w-full pl-9" placeholder="搜索…">\n',
    },
  },
  {
    id: 'ctrl.tooltip-voatip',
    tier: 'hard',
    // 禁原生 title= 当 tooltip (悬浮信息走 v-oa-tip; OaTable/EllipsisText 内部实现豁免)。
    // 初筛只咬原生小写标签上的静态 title= —— 组件 prop (PageHeader title 等) 与 :title 动态绑定不咬
    pick: (u) => mainFiles(u).filter((f) => !/(OaTable|EllipsisText)\.vue$/.test(f)),
    detect: (text) =>
      (
        text.match(
          /<(?:div|span|a|button|td|th|tr|li|p|i|b|label|section|nav|img|svg|ul|ol)\b[^>]*\stitle=(["'])/g,
        ) || []
      ).length,
    bite: {
      // 反例: 原生 title 当悬浮
      planted: '<span title="客户全称与税号">{{ cust.name }}</span>\n',
      // 正例: v-oa-tip 指令
      compliant: '<span v-oa-tip="cust.name">{{ cust.name }}</span>\n',
    },
  },
  {
    id: 'ctrl.float-solid',
    tier: 'hard',
    // 浮层底用实色 token, 禁 *-soft (E4: soft = 内嵌 badge/chip/横幅专用); 初筛: 同 class 串
    // z-两位数 (浮层) + bg-*-soft 共现
    pick: mainFiles,
    detect: (text) => (text.match(/z-\d{2}[^"']*bg-\w+-soft|bg-\w+-soft[^"']*z-\d{2}/g) || []).length,
    bite: {
      // 反例: 浮层吃 soft 底 (页面文字透出)
      planted: '<div class="absolute z-50 rounded-[9px] bg-info-soft px-3 py-2 text-[12.5px]">提示</div>\n',
      // 正例: 浮层实底 token (--color-toast-* 系)
      compliant: '<div class="absolute z-50 rounded-[9px] bg-toast-info px-3 py-2 text-[12.5px] text-on-accent">提示</div>\n',
    },
  },
  {
    id: 'ctrl.drawer-width',
    tier: 'hard',
    // Drawer 只用 size="sm|md|lg" 三档, 消费方禁写 px (Drawer 本体豁免)
    pick: (u) => mainFiles(u).filter((f) => !f.endsWith('Drawer.vue')),
    detect: (text) => (text.match(/<Drawer[^>]*(?:w-\[\d+px\]|:width)/g) || []).length,
    bite: {
      // 反例: 消费方写像素宽
      planted: '<Drawer :open="open" :width="700" title="编辑">\n  <div>表单</div>\n</Drawer>\n',
      // 正例: size 档位
      compliant: '<Drawer :open="open" size="md" title="编辑">\n  <div>表单</div>\n</Drawer>\n',
    },
  },
  {
    id: 'ctrl.font-scale',
    tier: 'hard',
    // 字号只许档位 (tokens.md §1: 10.5/11/11.5/12/12.5/13/13.5/15/17/21/22; 判据表漏 21 以
    // tokens.md 四轮修订为准 —— KpiStrip strip 档数字); text-[Npx] 档外即违约
    pick: mainFiles,
    detect: (text) =>
      [...text.matchAll(/text-\[(\d+(?:\.\d+)?)px\]/g)].filter((m) => !FONT_SCALE.has(m[1])).length,
    bite: {
      // 反例: 14px 档外字号
      planted: '<div class="text-[14px] font-semibold">标题</div>\n',
      // 正例: 13.5px 档位
      compliant: '<div class="text-[13.5px] font-semibold">标题</div>\n',
    },
  },
  {
    id: 'ctrl.space-scale',
    tier: 'base',
    // 页面骨架用 .page-bounded 单源; 禁 space-y-4/6 自拼页级间距 (签内 gap 归组件档, 不咬)
    pick: (u) => u.skeletonPages,
    detect: (text) => (text.includes('page-bounded') ? 0 : (text.match(/space-y-[46]\b/g) || []).length),
    bite: {
      // 反例: 根容器手拼页级间距
      planted: '<template>\n  <div class="space-y-4">\n    <PageHeader title="客户" />\n    <ListPane :filters="filters" />\n  </div>\n</template>\n',
      // 正例: page-bounded 页骨架单源
      compliant: '<template>\n  <div class="page-bounded">\n    <PageHeader title="客户" />\n    <ListPane :filters="filters" />\n  </div>\n</template>\n',
    },
  },
  {
    id: 'ctrl.scroll-minh',
    tier: 'base',
    // .page-bounded 收缩链上卡片必须 flex min-h-0 flex-col (防滚动链断); 初筛: page-bounded 页
    // 中 card 类串缺 min-h-0 (静态陈列卡误报由复核定夺, base 基线承载)
    pick: (u) => u.skeletonPages,
    detect: (text) => {
      if (!text.includes('page-bounded')) return 0
      return [...text.matchAll(/class="([^"]*\bcard\b[^"]*)"/g)].filter((m) => !m[1].includes('min-h-0')).length
    },
    bite: {
      // 反例: page-bounded 页里无收缩链头的卡
      planted: '<template>\n  <div class="page-bounded">\n    <div class="card p-4">内容</div>\n  </div>\n</template>\n',
      // 正例: flex min-h-0 flex-col 收缩链
      compliant: '<template>\n  <div class="page-bounded">\n    <div class="card flex min-h-0 flex-col">内容</div>\n  </div>\n</template>\n',
    },
  },
  {
    id: 'ctrl.z-index',
    tier: 'hard',
    // 禁裸 z-两位数/任意值, 只用 ADR 0029 的 6 档语义令牌 z-[var(--z-...)] 或壳件默认档位
    pick: mainFiles,
    // 剥注释再数 (注释提及 z-50 等不违约; HTML 注释 + 块注释 + 行注释; http:// 与引号内紧贴的不剥)
    // 显式放行 z-[var(--z-*)] 语义令牌写法
    detect: (text) => {
      const code = text
        .replace(/<!--[\s\S]*?-->/g, '')
        .replace(/\/\*[\s\S]*?\*\//g, '')
        .replace(/(^|[^:\w"'\\])\/\/[^\n]*/g, '$1')
        .replace(/z-\[var\(--z-[a-z-]+\)\]/g, '')
      return (code.match(/(?<![\w[-])z-\d{2,}\b|z-\[\d+\]/g) || []).length
    },
    bite: {
      // 反例: 消费方裸写层级
      planted: '<div class="absolute z-[70]">自绘浮层</div>\n',
      // 正例: 使用语义令牌或壳件默认档位
      compliant: '<div class="absolute z-[var(--z-modal-popover)]"><ConfirmBox :open="open" title="确认" /></div>\n',
    },
  },
  {
    id: 'ctrl.icon-vocab',
    tier: 'hard',
    // 图标只用 lucide 词汇表; 禁 emoji/字符图标 (含字符箭头 ▸▾‹› →←↑↓, 二轮定案 12 升 base;
    // ⋯ 为 ActionMenu 溢出菜单钦定词面不咬)。初筛三形态: CSS content 字符 / 标签独立字符文本
    // 节点 / emoji 码位; 文案内箭头 (汉字邻接) 不咬。注释 (script/HTML) 不在射程
    pick: mainFiles,
    lines: (text) => {
      const out = []
      const t0 = text.indexOf('<template')
      const t1 = text.lastIndexOf('</template>')
      if (t0 < 0 || t1 <= t0) return out
      const tpl = text.slice(t0, t1)
      const commentSpans = [...tpl.matchAll(/<!--[\s\S]*?-->/g)].map((m) => [m.index, m.index + m[0].length])
      const patterns = [
        /content=\['[▸▾‹›•→←↑↓]'\]/g,
        />\s*[▸▾‹›•→←↑↓]+\s*</g,
        /[\u{1F000}-\u{1FAFF}\u{2700}-\u{27BF}]/gu,
      ]
      for (const re of patterns) {
        for (const m of tpl.matchAll(re)) {
          if (commentSpans.some(([a, b]) => m.index >= a && m.index < b)) continue
          out.push(lineOf(text, t0 + m.index))
        }
      }
      return [...new Set(out)].sort((a, b) => a - b)
    },
    detect: (text) => {
      const t0 = text.indexOf('<template')
      const t1 = text.lastIndexOf('</template>')
      if (t0 < 0 || t1 <= t0) return 0
      const tpl = text.slice(t0, t1).replace(/<!--[\s\S]*?-->/g, '')
      return (
        (tpl.match(/content=\['[▸▾‹›•→←↑↓]'\]/g) || []).length +
        (tpl.match(/>\s*[▸▾‹›•→←↑↓]+\s*</g) || []).length +
        (tpl.match(/[\u{1F000}-\u{1FAFF}\u{2700}-\u{27BF}]/gu) || []).length
      )
    },
    bite: {
      // 反例: 字符箭头当图标 (DeptTree/FilterAside 旧形态)
      planted: '<template>\n  <span class="text-ink-3">→</span>\n</template>\n',
      // 正例: lucide 组件
      compliant: '<template>\n  <ChevronRight class="h-4 w-4 text-ink-3" />\n</template>\n',
    },
  },
  {
    id: 'ctrl.no-native-date-input',
    tier: 'hard',
    // 禁止业务代码新增原生 <input type="date|month|datetime-local|time"> (ADR 0028 §6: 统一走 OaDateField/OaDateTimeField/OaTimeField/OaRangeField)
    // 存量 7 个未迁移弹窗/面板暂入 baseline 冻结，只减不增
    pick: mainFiles,
    detect: (text) => {
      const code = text.replace(/<!--[\s\S]*?-->/g, '').replace(/\/\*[\s\S]*?\*\//g, '').replace(/(^|[^:\w"'\\])\/\/[^\n]*/g, '$1')
      return [...code.matchAll(/<input\b[^>]*>/g)].filter((m) =>
        /\btype=(["'])(?:date|month|datetime-local|time)\1/.test(m[0]),
      ).length
    },
    bite: {
      planted: '<template>\n  <input v-model="d" type="date" class="inp" />\n</template>\n',
      compliant: '<template>\n  <OaDateField v-model="d" placeholder="选择日期" />\n</template>\n',
    },
  },
]
