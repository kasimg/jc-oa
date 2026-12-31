// A 簇 · 页骨架与义务件 (判据 = docs/归档/任务计划-样式全量审计-2026-11-16.md §3.1 A 簇;
// 2026-11-17 页面模板统一线反转旧口径「动作恒居 ToolRow」: 标题右 = 唯一合法页面级动作位)。
// page.header-has-action 于 2026-11-17 页面模板统一线退役：标题右 = 唯一合法动作位。
// page.toolrow-levels 于 2026-11-17 退役 (按钮不进筛选行的判定由 btn-in-filter 三锚窗口接棒)。
// bite = 规则自检夹具: planted 必命中 + compliant 必不命中 (tests/style-audit.test.ts ②),
// 内容照判据行正例/反例。
// 射程注: portal/ (甲方外发轻工程, 零钦定件可用) 与 lab 双目录同不进业务判据射程 —— 义务型判据
// 对 portal 不可能合规, 真违约存量 (5 处原生 select 等) 由主 agent 另刀裁决, 见计划档切片 2 报告。

/** 主站三目录 (views + components + layouts; portal/lab 皆射程外) */
const mainFiles = (u) => [...u.viewFiles, ...u.componentFiles, ...u.layoutFiles]

/** 主操作词表 (判据 page.btn-sunk 行: 新增/新建/添加/导入/导出/批量) */
export const ACTION_WORDS = /(新增|新建|添加|导入|导出|批量)/

/** 行号 (1 基): 字符位置 → 所在行 */
export const lineOf = (text, index) => text.slice(0, index).split('\n').length

/** 底部陈列卡命中行: 最后一个表格标签后 320 字窗口内的 card 类 (v-else 空态排除) */
const bottomCardLines = (text) => {
  const last = Math.max(text.lastIndexOf('<ListPane'), text.lastIndexOf('<OaTable'))
  if (last < 0) return []
  const tail = text.slice(last, last + 320)
  if (/v-else/.test(tail)) return []
  const m = tail.match(/class=(["'])[^"']*\bcard\b[^"']*\1/)
  return m ? [lineOf(text, last + m.index)] : []
}

export const rules = [
  {
    id: 'page.header-exists',
    tier: 'hard',
    // 每个路由页必须有 <PageHeader (或详情页头桥接 useDetailHeader); 容器子页(页头归 TabCenter 壳)/Placeholder/login/entry/lab 除外
    // (universe.skeletonPages 已完成容器子页与排除名单的射程裁剪)
    pick: (u) => u.skeletonPages,
    detect: (text) => (text.includes('<PageHeader') || text.includes('useDetailHeader(') ? 0 : 1),
    bite: {
      // 反例 (仓内实证形态): 路由页无 PageHeader (views/attendance 等存量)
      planted: '<template>\n  <div class="page-bounded">\n    <ListPane :filters="filters" />\n  </div>\n</template>\n',
      // 正例: 页头单源 PageHeader
      compliant: '<template>\n  <PageHeader title="客户管理" />\n</template>\n',
    },
  },
  {
    id: 'page.btn-sunk',
    tier: 'hard',
    // 路由页 import 了子组件 (按钮宿主全在子组件里) 而本页零 <button> = 按钮下沉
    // (HDR0 初筛)。2026-11-17 后正例 = 页面级动作挂 PageHeader 标题右;
    // 判据原以「本页有无 ToolRow」作桥, ToolRow 退役后该桥失效 (迁到 PageHeader 的页面被误咬),
    // 改按「本页是否自带按钮」直判 —— 动作宿主变, 页面自带按钮这一事实不变。
    pick: (u) => u.skeletonPages,
    detect: (text) =>
      /from '(@\/components\/|\.\/)/.test(text) && !/<button/.test(text) && !ACTION_WORDS.test(text) && !/useTopbarActions\(/.test(text) ? 1 : 0,
    bite: {
      // 反例 (判据表点名 payroll/reim 形态): 页面零动作词, 按钮全沉在子组件
      planted: '<script setup>\nimport PayrollTab from \'@/components/PayrollTab.vue\'\n</script>\n<template>\n  <div class="page-bounded">\n    <PageHeader title="工资" />\n    <PayrollTab />\n  </div>\n</template>\n',
      // 正例: 页面级动作挂 PageHeader 标题右 (标题右 = 唯一合法动作位)
      compliant: '<script setup>\nimport PayrollTab from \'@/components/PayrollTab.vue\'\n</script>\n<template>\n  <div class="page-bounded">\n    <PageHeader title="工资"><button class="btn primary">新建工资单</button></PageHeader>\n    <PayrollTab />\n  </div>\n</template>\n',
    },
  },
  {
    id: 'page.card-header-btn',
    tier: 'hard',
    // 卡头仍禁按钮 (判定不变): 禁「卡片头行 flex justify-between + 左标题右主按钮」手写动作行
    // (结构特征初筛: justify-between 行前后 250/400 字窗口内同现 card 类 + button + 主操作词)。
    // 动作一律 PageHeader 标题右 / 选中条 / 行内 (2026-11-17 页面模板统一线口径)
    pick: mainFiles,
    detect: (text) =>
      [...text.matchAll(/class=(["'])[^"']*justify-between[^"']*\1/g)].filter((m) => {
        const win = text.slice(Math.max(0, m.index - 250), m.index + 400)
        return /class=(["'])[^"']*\bcard\b[^"']*\1/.test(win) && /<button/.test(win) && ACTION_WORDS.test(win)
      }).length,
    bite: {
      // 反例 (仓内实证 ApprovalTemplateList.vue 旧形态): 卡片头行左标题右「新建流程」
      planted: '<div class="card">\n  <div class="flex items-center justify-between border-b border-line px-4 py-3">\n    <b>流程列表</b>\n    <button class="btn primary">新建流程</button>\n  </div>\n</div>\n',
      // 正例: 动作归 PageHeader 标题右
      compliant: '<PageHeader title="流程列表"><button class="btn primary">新建流程</button></PageHeader>\n',
    },
  },
  {
    id: 'page.toolrow-component',
    tier: 'base',
    // ToolRow 于 2026-11-17 页面模板统一线退役: 动作宿主五处 = 页面级 (PageHeader 标题右) / 签级
    // (标题右左侧) / 批量 (OaTable 选中条) / 行级 (行钮 + ⋯) / 横幅内 (Banner #actions);
    // 出现 <ToolRow 即违约 (存量 258 处冻结基线, 只减不增)
    pick: mainFiles,
    detect: (text) => (text.match(/<ToolRow[\s>/]/g) || []).length,
    bite: {
      // 反例: 已退役的 ToolRow 动作行
      planted: '<ToolRow><template #actions><button class="btn primary">新增</button></template></ToolRow>\n',
      // 正例: 页面级动作归 PageHeader 标题右
      compliant: '<PageHeader title="X"><button class="btn primary">新增</button></PageHeader>\n',
    },
  },
  {
    id: 'page.list-pane',
    tier: 'hard',
    // 列表签必须用 ListPane (filters 必填 ≥1): 路由页本文件有 OaTable 而无 ListPane
    // = 手拼「筛选行 + 表格」两段式 (签组件内的表格不在本页文本, 射程即列表页本页)
    pick: (u) => u.skeletonPages,
    detect: (text) =>
      text.includes('<OaTable') && !text.includes('<ListPane') && !text.includes('useDetailHeader(') ? 1 : 0,
    bite: {
      // 反例: 手拼 card + OaTable 当列表签
      planted: '<template>\n  <div class="page-bounded">\n    <PageHeader title="客户管理" />\n    <div class="card">\n      <OaTable :cols="cols" :rows="rows" />\n    </div>\n  </div>\n</template>\n',
      // 正例: ListPane 标准件 (筛选卡 + 表格卡 + 页脚一体)
      compliant: '<template>\n  <div class="page-bounded">\n    <PageHeader title="客户管理" />\n    <ListPane :filters="filters" />\n  </div>\n</template>\n',
    },
  },
  {
    id: 'page.banned-right-col',
    tier: 'hard',
    // 列表页禁右侧栏两栏布局 (刀4 清零, 回归闸): 主内容 1fr + 定宽右栏的自拼栅格即违约
    // (刀4 实删形态 = messages 的 grid-cols-[1fr_380px])
    pick: (u) => u.skeletonPages,
    detect: (text) => (text.match(/grid-cols-\[1fr[_ ]\d+px\]/g) || []).length,
    bite: {
      // 反例 (刀4 删陈权威形态): 右侧栏两栏
      planted: '<div class="grid grid-cols-[1fr_380px] items-start gap-4">\n  <ListPane :filters="filters" />\n  <aside class="card">最近消息</aside>\n</div>\n',
      // 正例: 单栏堆叠
      compliant: '<div class="flex flex-col gap-4">\n  <ListPane :filters="filters" />\n</div>\n',
    },
  },
  {
    id: 'page.banned-stat-top',
    tier: 'hard',
    // 列表签禁列表上方统计卡 (刀4 清零, 回归闸; 统计进 KpiStrip 的看板/概览签):
    // 无 PageTabs 的路由页本文件 KpiStrip 与 ListPane/OaTable 共现 = 统计压在列表上方
    // (带 PageTabs 的页签内容在子组件, 本页共现形态才可判)
    pick: (u) => u.skeletonPages,
    detect: (text) =>
      !text.includes('<PageTabs') && !text.includes('<OptionalPageTabs') && /<KpiStrip[\s/>]/.test(text) && (text.includes('<ListPane') || text.includes('<OaTable')) ? 1 : 0,
    bite: {
      // 反例 (刀4 实删形态): 列表上方手写统计带
      planted: '<template>\n  <div class="page-bounded">\n    <KpiStrip :items="kpis" />\n    <ListPane :filters="filters" />\n  </div>\n</template>\n',
      // 正例: 列表页无统计带 (统计归看板/概览签)
      compliant: '<template>\n  <div class="page-bounded">\n    <ListPane :filters="filters" />\n  </div>\n</template>\n',
    },
  },
  {
    id: 'page.banned-bottom-card',
    tier: 'hard',
    // 页面禁底部陈列卡 (刀4 清零, 回归闸): 页面最后一个表格 (ListPane/OaTable) 后紧贴出现的 card
    // = 底部陈列; v-else 空态与详情页多签边界为已知误报源, 走 line 级 ignore (只减不增)
    pick: (u) => u.skeletonPages,
    lines: bottomCardLines,
    detect: (text) => bottomCardLines(text).length,
    bite: {
      // 反例 (刀4 实删形态): 列表底下再陈列一张记录卡
      planted: '<template>\n  <div class="page-bounded">\n    <ListPane :filters="filters" />\n    <div class="card mt-4">\n      <b>最近核销记录</b>\n    </div>\n  </div>\n</template>\n',
      // 正例: 表格卡即页尾 (底距由 TablePager 承载)
      compliant: '<template>\n  <div class="page-bounded">\n    <ListPane :filters="filters" />\n  </div>\n</template>\n',
    },
  },
  {
    id: 'page.kanban-tab',
    tier: 'hard',
    // 看板签内禁 ListPane/OaTable/筛选卡: KpiStrip (看板/概览签标志件) 与表格壳同文件共现即初筛命中
    // (详情页「概览签 KpiStrip + 数据签表格」是合法形态, 复核后误报走 ignore)
    pick: mainFiles,
    // 组件标签须跟空白/> 才算: `computed<KpiStripItem[]>` 这类 TS 泛型实参不算 (2026-11-18 刀2a 实证误报)
    detect: (text) =>
      !/<template>\s*<Drawer\b/.test(text) &&
      /<KpiStrip[\s/>]/.test(text) &&
      (text.includes('<OaTable') || text.includes('<ListPane'))
        ? 1
        : 0,
    bite: {
      // 反例: 看板签里塞表格
      planted: '<template>\n  <div class="page-bounded">\n    <KpiStrip :items="kpis" />\n    <OaTable :cols="cols" :rows="rows" />\n  </div>\n</template>\n',
      // 正例: 看板签 = KpiStrip + PaneRow + ChartCard
      compliant: '<template>\n  <div class="page-bounded">\n    <KpiStrip :items="kpis" />\n    <PaneRow template="split"><ChartCard title="趋势" /></PaneRow>\n  </div>\n</template>\n',
    },
  },
  {
    id: 'page.tree-sign',
    tier: 'hard',
    // 树必须用 DeptTree, 禁手写树: 手写树共性签名 = 折叠切换函数 (function toggle*) + 折叠态
    // (collapsed) 共现 (org/orgworkplace/exptree 式手写树皆此形态; DeptTree 本体豁免。
    // 分组折叠面板 (FilterAside/SysPermPanel) 与组织画布 (orgchart) 同签名, 复核定夺；
    // 全局导航侧栏 (DualRailNav) 与可收折筛选栏 (FilterRail) 为外壳组件而非手写业务树)
    pick: (u) =>
      mainFiles(u).filter(
        (f) =>
          !f.endsWith('DeptTree.vue') &&
          !f.endsWith('DualRailNav.vue') &&
          !f.endsWith('FilterRail.vue') &&
          !f.endsWith('MainLayout.vue'),
      ),
    detect: (text) =>
      /function toggle\w*\(/.test(text) && /\bcollapsed\b/.test(text) ? 1 : 0,
    bite: {
      // 反例 (判据表点名 org 操作树形态): 手写折叠树
      planted: '<script setup>\nconst collapsed = ref<Record<string, boolean>>({})\nfunction toggle(id: string): void { collapsed.value[id] = !collapsed.value[id] }\n</script>\n<template>\n  <ul>\n    <li v-for="n in nodes" :key="n.id">\n      <button @click="toggle(n.id)">{{ n.name }}</button>\n    </li>\n  </ul>\n</template>\n',
      // 正例: DeptTree 唯一树
      compliant: '<template>\n  <DeptTree :tree="ORG_DEPT_TREE" v-model="picked" />\n</template>\n',
    },
  },
  {
    id: 'btn-in-filter',
    tier: 'base',
    // 按钮不进筛选行 (2026-11-17 页面模板统一线五宿主定案: 筛选条无业务按钮; 接棒退役的
    // page.toolrow-levels)。三锚窗口法: ① OaSearch 开标签后 500 字 ② placeholder 含「搜」的
    // input 后 500 字 ③ ListPane `#filter-<key>` 槽开标签后 400 字; 窗口内出现 <button 且
    // 命中主操作词 = 筛选行混动作。查询/清空是 ListPane 本体按钮, 不在页面文本, 不咬
    pick: mainFiles,
    detect: (text) => {
      const wins = [
        ...[...text.matchAll(/<OaSearch\b/g)].map((m) => text.slice(m.index, m.index + 500)),
        ...[...text.matchAll(/<input[^>]*placeholder="[^"]*搜[^"]*"/g)].map((m) => text.slice(m.index, m.index + 500)),
        ...[...text.matchAll(/<template\s+#filter-[\w-]+/g)].map((m) => text.slice(m.index, m.index + 400)),
      ]
      return wins.filter((w) => /<button/.test(w) && ACTION_WORDS.test(w)).length
    },
    bite: {
      // 反例: ListPane 筛选槽里塞「新增」按钮
      planted: '<ListPane :filters="filters">\n  <template #filter-status>\n    <OaSelect v-model="q.status" :options="opts" />\n    <button class="btn primary">新增</button>\n  </template>\n</ListPane>\n',
      // 正例: 筛选槽只有控件, 动作归 PageHeader 标题右
      compliant: '<PageHeader title="客户"><button class="btn primary">新增</button></PageHeader>\n<ListPane :filters="filters">\n  <template #filter-status>\n    <OaSelect v-model="q.status" :options="opts" />\n  </template>\n</ListPane>\n',
    },
  },
  {
    id: 'count-outside-pager',
    tier: 'hard',
    // 手写「共 N 条」计数禁出分页条 (2026-11-17 页面模板统一线: 计数归 TablePager; ListPane 的
    // #summary 合计条只承载金额等汇总, 不重复条数)。TablePager.vue 本体即合法宿主, 排除
    pick: (u) => mainFiles(u).filter((f) => !f.endsWith('TablePager.vue')),
    detect: (text) => (text.match(/共\s*\{\{[^}]*\}\}\s*条|共\s*<b[^>]*>\{\{[^}]*\}\}/g) || []).length,
    bite: {
      // 反例: 表格卡手写条数
      planted: '<div class="card flex min-h-0 flex-col">\n  <OaTable :cols="cols" :rows="rows" />\n  <span class="text-[12px] text-ink-3">共 {{ rows.length }} 条</span>\n</div>\n',
      // 正例: 计数归 TablePager (页面不手写)
      compliant: '<OaTable :cols="cols" :rows="rows" />\n',
    },
  },
]
