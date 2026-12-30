// 页签容器注册表 (路由级子页中心) — 结构与中心级页头文案的单源。
// router/index.ts 吃 CENTER_TABS/CENTER_CHILDREN 生成容器子路由, TabCenter.vue 吃
// CENTER_META 渲染壳页头; tests/page-skeleton.test.ts 三表对账 —— 中心键必须三表一致,
// 漏登记即红 (2026-11-05 projects 漏 CENTER_META, 壳页头兜底成「人力资源管理中心」
// 与子页页头叠成双页头的事故先例)。

/** 中心页签 (签行文案; centerRoute 经 props 注入 TabCenter) */
export const CENTER_TABS: Record<string, { name: string; label: string }[]> = {
  projects: [
    { name: 'projects', label: '项目列表' },
    { name: 'board', label: '进度看板' },
    { name: 'boardfin', label: '收支看板' },
  ],
  org: [
    { name: 'org', label: '架构树' },
    { name: 'orgchart', label: '组织架构图' },
    { name: 'orgworkplace', label: '工作地点' },
    { name: 'orglabels', label: '员工标签' },
    { name: 'orgpositions', label: '职位管理' },
    { name: 'orgsettings', label: '组织设置' },
  ],
  personnel: [
    { name: 'personnel', label: '花名册' },
    { name: 'personnelintent', label: '入职管理' },
    { name: 'personnelcontract', label: '合同管理' },
    { name: 'personnelprobation', label: '转正管理' },
    { name: 'personneldeparture', label: '离职管理' },
    { name: 'personneltransfer', label: '异动记录' },
    { name: 'personneldynamic', label: '人事动态' },
    { name: 'personnelcare', label: '关怀通知' },
  ],
  attendance: [
    { name: 'attendance', label: '考勤统计' },
    { name: 'attendanceconfig', label: '考勤管理' },
    { name: 'attendanceleave', label: '假期管理' },
  ],
  stats: [
    { name: 'report', label: '人事仪表盘' },
    { name: 'statsummary', label: '统计总览' },
    { name: 'statdistribution', label: '人员构成' },
    { name: 'stattrend', label: '入离趋势' },
    { name: 'statannual', label: '年度分析' },
    { name: 'statreport', label: '人事报表' },
  ],
}

/** 页签子路由: path 后缀拼在容器 path 下 (org 族后缀即原路径, 零重定向); title 照原页 */
export const CENTER_CHILDREN: Record<string, { suffix: string; name: string; title: string }[]> = {
  projects: [
    { suffix: '', name: 'projects', title: '项目管理' },
    { suffix: 'progress', name: 'board', title: '项目进度看板' },
    { suffix: 'finance', name: 'boardfin', title: '项目收支看板' },
  ],
  org: [
    { suffix: '', name: 'org', title: '组织架构' },
    { suffix: 'chart', name: 'orgchart', title: '组织架构图' },
    { suffix: 'workplace', name: 'orgworkplace', title: '工作地点' },
    { suffix: 'labels', name: 'orglabels', title: '员工标签' },
    { suffix: 'positions', name: 'orgpositions', title: '职位' },
    { suffix: 'settings', name: 'orgsettings', title: '组织设置' },
  ],
  personnel: [
    { suffix: '', name: 'personnel', title: '员工花名册' },
    { suffix: 'intent', name: 'personnelintent', title: '入职管理' },
    { suffix: 'contract', name: 'personnelcontract', title: '合同管理' },
    { suffix: 'probation', name: 'personnelprobation', title: '转正管理' },
    { suffix: 'departure', name: 'personneldeparture', title: '离职管理' },
    { suffix: 'transfer', name: 'personneltransfer', title: '异动记录' },
    { suffix: 'dynamic', name: 'personneldynamic', title: '人事动态' },
    { suffix: 'care', name: 'personnelcare', title: '员工关怀' },
  ],
  attendance: [
    { suffix: '', name: 'attendance', title: '考勤统计' },
    { suffix: 'config', name: 'attendanceconfig', title: '考勤管理' },
    { suffix: 'leave', name: 'attendanceleave', title: '假期管理' },
  ],
  stats: [
    { suffix: '', name: 'report', title: '人事仪表盘' },
    { suffix: 'summary', name: 'statsummary', title: '统计总览' },
    { suffix: 'distribution', name: 'statdistribution', title: '人员构成' },
    { suffix: 'trend', name: 'stattrend', title: '入离趋势' },
    { suffix: 'annual', name: 'statannual', title: '年度分析' },
    { suffix: 'report', name: 'statreport', title: '人事报表' },
  ],
}

/** 中心级页头文案 + 壳退役开关 (每中心一份; 容器键漏登记时 TabCenter 兜底文案即双页头事故)。
 * selfDrawn (2026-11-18 页面模板统一刀2b 起): true = 该中心子页自绘 PageHeader + CenterTabs,
 * TabCenter 只透传 router-view (逐中心退役; 其余中心待各自域刀迁完再翻 true)。 */
export const CENTER_META: Record<string, { title: string, selfDrawn?: boolean }> = {
  projects: {
    title: '项目管理',
    selfDrawn: true,
  },
  org: {
    title: '组织架构',
    selfDrawn: true,
  },
  personnel: {
    title: '员工管理',
    selfDrawn: true,
  },
  attendance: {
    title: '考勤',
    selfDrawn: true,
  },
  stats: {
    title: '统计分析',
    selfDrawn: true,
  },
}
