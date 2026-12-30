// B 簇 · 卡片与栅格 (判据 = docs/归档/任务计划-样式全量审计-2026-11-16.md §3.1 B 簇, 1:1)
// 射程: 主站三目录 (portal/lab 射程外, 见 skeleton.mjs 头注)。

/** class 属性值串 (静态 class, 双引号/单引号; 值内无引号故跨行也收) */
export const classStrings = (text) => [...text.matchAll(/class=(["'])([^"']*)\1/g)].map((m) => m[2])

const mainFiles = (u) => [...u.viewFiles, ...u.componentFiles, ...u.layoutFiles]

export const rules = [
  {
    id: 'card.pad',
    tier: 'hard',
    // 卡片内距单档 card card-pad; .card 上禁裸 p-5/p-6/p-7/p-8
    // (card 词前后不许连字符 —— card-pad/card-header 等复合类不算卡片容器本身;
    //  p-N 词边界 —— gap-5/px-6 不算裸 p; portal 射程外 —— 切片 2 统一, 见 skeleton.mjs 头注)
    pick: mainFiles,
    detect: (text) =>
      classStrings(text).filter(
        (cls) => /(?<![\w-])card(?![\w-])/.test(cls) && /\bp-(?:5|6|7|8)\b/.test(cls),
      ).length,
    bite: {
      // 反例 (仓内实证): 卡片类上裸 p-6
      planted: '<template>\n  <div class="card flex min-h-0 flex-col p-6">存量卡片</div>\n</template>\n',
      // 正例: 内距单档 card card-pad
      compliant: '<template>\n  <div class="card card-pad">合规卡片</div>\n</template>\n',
    },
  },
  {
    id: 'card.pane-row',
    tier: 'hard',
    // 卡片编排用 PaneRow 三模板 (full/half/split); 禁一行 grid-cols-N 手写等分卡片行
    // (初筛: grid-cols-2..6 容器后 300 字窗口内出现 ≥2 个 card 子项 —— 详情页 2+1 栏布局
    //  (模板映射表钦定 base/detail 形态, 窗口内单卡) 与表单字段栅格 (子项非 card) 不咬)
    pick: mainFiles,
    detect: (text) =>
      [...text.matchAll(/class=(["'])[^"']*grid-cols-[2-6][^"']*\1/g)].filter(
        (m) => (text.slice(m.index, m.index + 300).match(/class=(["'])[^"']*\bcard\b[^"']*\1/g) || []).length >= 2,
      ).length,
    bite: {
      // 反例: 手写三卡栅格行
      planted: '<div class="grid grid-cols-3 gap-3">\n  <div class="card">A</div>\n  <div class="card">B</div>\n  <div class="card">C</div>\n</div>\n',
      // 正例: PaneRow 模板单源
      compliant: '<PaneRow template="split">\n  <template #a><div class="card card-pad">A</div></template>\n</PaneRow>\n',
    },
  },
  {
    id: 'card.kpi-strip',
    tier: 'hard',
    // KPI 数字卡只用 KpiStrip (两布局档 strip/chip, 四轮定案 18/19); 禁手写数字卡
    // (初筛: 文件无 KpiStrip 时, card 开标签 320 字窗口内出现「大数字字号 + 粗体」组合;
    //  数字档 17/21/22px —— 15px 档因与标题字号重合不取)
    pick: mainFiles,
    detect: (text) => {
      if (text.includes('<KpiStrip')) return 0
      return [...text.matchAll(/class=(["'])[^"']*\bcard\b[^"']*\1/g)].filter((m) =>
        /font-bold[^"'>]*text-\[(?:17|21|22)px\]|text-\[(?:17|21|22)px\][^"'>]*font-bold/.test(
          text.slice(m.index, m.index + 320),
        ),
      ).length
    },
    bite: {
      // 反例 (刀4 实删 statsummary 形态): 手写数字格
      planted: '<div class="card px-4 py-3">\n  <div class="text-[21px] font-bold text-ink">{{ total }}</div>\n  <div class="text-[12px] text-ink-3">在职</div>\n</div>\n',
      // 正例: KpiStrip 唯一指标件
      compliant: '<KpiStrip :items="[{ label: \'在职\', value: total }]" />\n',
    },
  },
  {
    id: 'card.chart-card',
    tier: 'hard',
    // 图表只用 ChartCard + 图表族 9 件; 禁手写 svg 图 (lucide 为组件非 svg 标签, 不误咬)
    // 内建豁免: orgchart 组织架构画布 (人判清单 6, 画布非数据图表); 图表族本体住 components/
    pick: (u) => [...u.viewFiles, ...u.layoutFiles].filter((f) => !f.includes('views/orgchart/')),
    detect: (text) => (text.match(/<svg/g) || []).length,
    bite: {
      // 反例: 手写 svg 柱状图
      planted: '<svg viewBox="0 0 100 40">\n  <rect v-for="b in bars" :x="b.x" :y="b.y" width="6" :height="b.h" />\n</svg>\n',
      // 正例: ChartCard + 图表族
      compliant: '<ChartCard title="月度趋势">\n  <LineChart :series="series" />\n</ChartCard>\n',
    },
  },
  {
    id: 'card.right-col-kv',
    tier: 'hard',
    // 信息卡只用 KvGrid (V2 分节); 禁手拼 kv-k/kv-v 网格 (KvGrid/KvSection 本体豁免)
    pick: (u) => mainFiles(u).filter((f) => !/(KvGrid|KvSection)\.vue$/.test(f)),
    detect: (text) => classStrings(text).filter((cls) => /(?<![\w-])kv-[kv](?![\w-])/.test(cls)).length,
    bite: {
      // 反例: 手拼键值网格
      planted: '<div class="grid grid-cols-2">\n  <div class="kv-k">合同额</div>\n  <div class="kv-v">{{ amt }}</div>\n</div>\n',
      // 正例: KvGrid 分节单源
      compliant: '<KvGrid :sections="[{ items: [{ k: \'合同额\', v: amt }] }]" />\n',
    },
  },
]
