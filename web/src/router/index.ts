import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { HIDDEN_PAGES, MENU_GROUPS, flattenMenuGroups, groupOf, homePath, menuVisible, type MenuKeyList } from '@/menus'
import { CENTER_CHILDREN, CENTER_TABS } from './centers'
import { AUTH_API_ON } from '@/data/auth'
import { resolvePayslipRedirect } from '@/data/payrollNav'
import { toast } from '@/stores/toast'
import { loginRoute } from '@/utils/redirect'
import MainLayout from '@/layouts/MainLayout.vue'
import TabCenter from '@/views/center/TabCenter.vue'

// 路由实测为 history 模式 (原站菜单点击 URL 为 /messages, 服务器 fallback 回 index.html),
// oa-test sites/oa.yaml 的 spa-hash 标注已过时。路由 path/中文名以原站侧边栏为准。
// 已实现页面列出组件; 其余菜单先挂占位, 后续批次替换。

const IMPLEMENTED = new Set(['messages', 'mine', 'workreport', 'base-daily', 'sysadmin', 'suppliers', 'customers', 'inquiry', 'pricinghistory', 'contracts', 'bank', 'projects', 'settle', 'ap', 'reim', 'ar', 'board', 'boardfin', 'assets', 'cost', 'finboard', 'invoices', 'timeline', 'reconcile', 'reconcileexceptions', 'operating', 'exptree', 'coacct', 'acctsubject', 'kbfiles', 'kbfiletree', 'org', 'orgchart', 'orgworkplace', 'orglabels', 'orgsettings', 'orgpositions', 'personnel', 'personnelintent', 'personnelcontract', 'approval', 'attendance', 'attendanceconfig', 'attendanceleave', 'recruitment', 'payroll', 'payroll-confidential', 'report', 'econtract', 'social', 'adminasset', 'personnelprobation', 'personneldeparture', 'personneldynamic', 'personnelcare', 'personneltransfer', 'statsummary', 'statdistribution', 'stattrend', 'statannual', 'statreport', 'stats', 'task', 'demand', 'base', 'base-operating', 'lab'])

function viewFor(name: string) {
  return () => import(`@/views/${name}/index.vue`)
}

function placeholder(name: string, path: string, title: string): RouteRecordRaw {
  const implemented = IMPLEMENTED.has(name)
  // 保密区薪酬管理 (V333): 复用薪酬管理页组件 (zone prop 区分区), 与普通页同构、不跨 views 目录 import
  const record: RouteRecordRaw = {
    path,
    name,
    component: implemented ? viewFor(name) : () => import('@/views/Placeholder.vue'),
    meta: { title, group: groupOf(name), placeholder: !implemented },
  }
  if (name === 'payroll-confidential') {
    record.component = () => import('@/views/payroll/index.vue')
    record.props = { zone: 'confidential' }
  }
  return record
}

/**
 * 页签容器 (hros 并入重组, 2026-10-26; 参照薪酬管理页签形态):
 * 侧栏一项进来, 页内页签切子页 —— 子页是路由级子路由 (URL 可深链, 页签壳逐子页开签)。
 * 子路由 name 沿用原顶级路由名 (orgchart/personnelintent/... 页签存档与面包屑口径不变);
 * org 族子路径即原顶级路径 (零重定向), 其余旧顶级路径经 REDIRECTS 进对应子页。
 * perm 吃容器菜单键 (personneldetail 先例), 手打子页 URL 与菜单同闸。
 * 三张注册表 (CENTER_TABS/CENTER_CHILDREN/CENTER_META) 单源住 ./centers, 守卫测试三表对账。
 */


function centerRoute(name: string, title: string, group: string): RouteRecordRaw {
  const kids = CENTER_CHILDREN[name]
  if (!kids) {
    throw new Error(`centerRoute: ${name} 缺 CENTER_CHILDREN 注册`)
  }
  const route: RouteRecordRaw = {
    path: `/${name}`,
    component: TabCenter,
    props: { tabs: CENTER_TABS[name] ?? [], center: name },
    meta: { title, group, menu: name, perm: name },
    children: kids.map((c) => ({
      path: c.suffix,
      name: c.name,
      component: viewFor(c.name),
      meta: {
        title: c.title,
        group,
        menu: name,
        perm: name,
        // 中心子页补齐三级面包屑 (分组 / 中心名 / 子页名)，同名自动去重为两级
        ...(c.title !== title ? { crumb: title, crumbTo: `/${name}` } : {}),
      },
    })),
  }
  // 无 '' 首子页的中心兜底默认签 (员工关系先例): 侧栏项/根路径一律落第一签,
  // 「点侧栏回默认签」的语义由此天然成立, 不加同中心特判。
  const firstKid = kids[0]
  if (firstKid && !kids.some((c) => c.suffix === '')) {
    route.redirect = `/${name}/${firstKid.suffix}`
  }
  return route
}

/** 旧顶级路径 → 中心子页 (org 族原位成子路径不在此列) */
const CENTER_REDIRECTS: { path: string; redirect: string }[] = [
  { path: '/board', redirect: '/projects/progress' },
  { path: '/boardfin', redirect: '/projects/finance' },
  { path: '/personnelintent', redirect: '/personnel/intent' },
  { path: '/personnelcontract', redirect: '/personnel/contract' },
  // 员工关系容器并组 (2026-11-05): 5 页签并进员工管理, 旧页签容器路径与重组前的顶级路径都重定向保书签
  { path: '/personnelrel/probation', redirect: '/personnel/probation' },
  { path: '/personnelrel/departure', redirect: '/personnel/departure' },
  { path: '/personnelrel/transfer', redirect: '/personnel/transfer' },
  { path: '/personnelrel/dynamic', redirect: '/personnel/dynamic' },
  { path: '/personnelrel', redirect: '/personnel/probation' },
  { path: '/personnelprobation', redirect: '/personnel/probation' },
  { path: '/personneldeparture', redirect: '/personnel/departure' },
  { path: '/personneltransfer', redirect: '/personnel/transfer' },
  { path: '/personneldynamic', redirect: '/personnel/dynamic' },
  { path: '/personnelcare', redirect: '/personnel/care' },
  { path: '/attendanceconfig', redirect: '/attendance/config' },
  { path: '/attendanceleave', redirect: '/attendance/leave' },
  { path: '/statsummary', redirect: '/stats/summary' },
  { path: '/statdistribution', redirect: '/stats/distribution' },
  { path: '/stattrend', redirect: '/stats/trend' },
  { path: '/statannual', redirect: '/stats/annual' },
  { path: '/statreport', redirect: '/stats/report' },
  { path: '/report', redirect: '/stats' },
]

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/login/index.vue'),
      meta: { title: '登录', public: true },
    },
    {
      // 入职登记匿名页 (2026-11-05 员工门户并入刀, 自仓根 portal/ 平移): token 即凭证, 无会话;
      // 与 /login 同级的顶层公开路由, 不进主布局 (匿名无侧栏)。
      path: '/entry/:token',
      name: 'entry-form',
      component: () => import('@/views/entry/index.vue'),
      meta: { title: '入职登记', public: true },
    },
    {
      path: '/',
      component: MainLayout,
      children: [
        ...flattenMenuGroups(MENU_GROUPS).map(({ group: g, item: i }) => {
          const record = CENTER_CHILDREN[i.name]
            ? centerRoute(i.name, i.title, g.title)
            : placeholder(i.name, i.path, i.title)
          // 员工中心 (mine) 与消息中心 (messages) 登录即可达 (2026-11-05 员工门户并入刀):
          // 员工自助三页签住 mine, V190 员工站内信要能开收件箱 (顶栏铃铛 + BellPop 全员可见);
          // 两页内容本就会话自闸 (自助端点身份服务端反查, 消息收件箱按 receiver 投递),
          // 不再吃菜单键 —— approval_staff 才能在无任何侧栏键时落进来 (登录落点见 views/login)。
          if ((i.name === 'mine' || i.name === 'messages') && record.meta) record.meta.perm = ''
          return record
        }),
        // hros 旧顶级路径 → 中心子页 (重组前的书签/页签存档仍可达)
        ...CENTER_REDIRECTS,
        // 2026-11-04 菜单重组退役页 → 新落点: /flowrec 并入审批中心「审批记录」签;
        // /assetboard 独立页与 /assets 台账「看板」页签同挂 AssetBoardPanel;
        // 2026-11-05 /apps 独立入口退役, 应用目录并入系统管理第 8 签
        { path: '/flowrec', redirect: '/approval' },
        { path: '/assetboard', redirect: '/assets' },
        { path: '/apps', redirect: '/sysadmin' },
        // 薪酬菜单重组 (2026-11-14 切片2): 「电子工资条」独立菜单项撤掉, 三签并入 /payroll 的
        // 「电子工资条」一级签。旧地址按 ?tab= 折成新二级签, 映射规则是纯函数 (data/payrollNav
        // 的 resolvePayslipRedirect, 逐行钉在 tests/payslip-redirect.test.ts)。
        { path: '/payslip', redirect: (to) => resolvePayslipRedirect(to.query) },
        // 不进侧边栏的实页 (审批记录「查看」改跳 /approval),
        // 摘掉菜单不等于摘掉页面, 详见 src/menus.ts 的 HIDDEN_PAGES
        ...HIDDEN_PAGES.map((h) => placeholder(h.item.name, h.item.path, h.item.title)),
        // 组件工作台 (样式审计线 切片 0 活基准, 见 docs/任务计划-样式全量审计-2026-11-16.md §五):
        // 非菜单路由, 手打 /lab 直达; IMPLEMENTED 登记只为文件宇宙推导 (无菜单项不走 placeholder);
        // perm 空串 = 登录即可达 (同 mine/messages 口径), 不吃菜单键。
        {
          path: '/lab',
          name: 'lab',
          component: () => import('@/views/lab/index.vue'),
          meta: { title: '组件工作台', perm: '' },
        },
        // 供应商详情: 非菜单路由, 从列表行链接进入 (crumb=面包屑中间级, 原站为「供应商管理 / 供应商详情」三级)
        // perm: 详情路由的权限键吃后端的 page: 代号 (supplier/customer/project), U10 守卫用;
        //       不给这三条就是漏闸 —— 菜单藏了但 URL 手打 /supplier/S0001 照样进得去。
        {
          path: '/supplier/:id',
          name: 'supplier-detail',
          component: () => import('@/views/supplier/index.vue'),
          meta: { title: '供应商详情', group: groupOf('suppliers'), crumb: '供应商管理', crumbTo: '/suppliers', perm: 'supplier' },
        },
        // 客户详情: 非菜单路由(原站 /customer/:id 独立页, 非弹层)
        {
          path: '/customer/:id',
          name: 'customer-detail',
          component: () => import('@/views/customer/index.vue'),
          meta: { title: '客户详情', group: groupOf('customers'), crumb: '客户管理', crumbTo: '/customers', perm: 'customer' },
        },
        // 基地详情: 非菜单路由 (列表行点击进入; perm 吃容器键 page:base)
        {
          path: '/bases/:id',
          name: 'base-detail',
          component: () => import('@/views/base/detail.vue'),
          meta: { title: '基地详情', group: groupOf('base'), crumb: '基地管理', crumbTo: '/bases', perm: 'base', menu: 'base' },
        },
        // 基地任务详情: 非菜单路由 (基地详情/项目详情任务清单行点击进入; perm 吃容器键 page:base)
        {
          path: '/base-task/:id',
          name: 'base-task-detail',
          component: () => import('@/views/base-task/index.vue'),
          meta: { title: '基地任务详情', group: groupOf('base'), crumb: '基地管理', crumbTo: '/bases', perm: 'base', menu: 'base' },
        },
        // 需求详情: 非菜单路由 (需求列表行与站内信 jump_url /demand/:id 进入; perm 吃列表菜单键 demand,
        // 数据面再由服务端当事人闸裁行)
        {
          path: '/demand/:id',
          name: 'demand-detail',
          component: () => import('@/views/demand/DemandDetail.vue'),
          meta: { title: '需求详情', group: groupOf('demand'), crumb: '需求管理', crumbTo: '/demand', perm: 'demand' },
        },
        // 填报总览: 非菜单路由 (刀A-2 负责人视图; 基地管理入口/薪资月表预警条进入, :taskId 预选任务
        // 筛选可省; perm 吃容器键 page:base, 数据面再过服务端 leader 闸)
        {
          path: '/base-fill/:taskId?',
          name: 'base-fill-overview',
          component: () => import('@/views/base-fill/index.vue'),
          meta: { title: '填报总览', group: groupOf('base'), crumb: '基地管理', crumbTo: '/bases', perm: 'base', menu: 'base' },
        },
        // 项目详情: 非菜单路由(原站 /project/:id 独立页)
        {
          path: '/project/:id',
          name: 'project-detail',
          component: () => import('@/views/project/index.vue'),
          meta: { title: '项目详情', group: groupOf('projects'), crumb: '项目管理', crumbTo: '/projects', perm: 'project', menu: 'projects' },
        },
        // 员工详情: 非菜单路由 (企微人事整页形态, 花名册行「详情」进入); perm 吃花名册菜单键
        {
          path: '/personnel/detail/:id',
          name: 'personnel-detail',
          component: () => import('@/views/personneldetail/index.vue'),
          meta: { title: '员工详情', group: groupOf('personnel'), crumb: '员工花名册', crumbTo: '/personnel', perm: 'personnel' },
        },
        // 员工自助三页 → 员工中心 (2026-11-15 员工中心优化刀1: 员工中心统一门户, 三个薄壳页退役;
        // 路由名沿用 —— V190 站内信 jump_url /my-attendance、/my-payslip 零改动; 三个 ?tab= 落点
        // 与原页主体一一对应, 原「我的单据」= 我发起的审批 → 审批签 mine 二级签)。
        { path: '/my-attendance', name: 'my-attendance', redirect: '/mine?tab=attendance' },
        { path: '/my-requests', name: 'my-requests', redirect: '/mine?tab=approval&sub=mine' },
        { path: '/my-payslip', name: 'my-payslip', redirect: '/mine?tab=payslip' },
        // 工作汇报 2026-12-24 升个人中心一级菜单: /reports 恢复独立页 (菜单项 path 生成路由),
// 旧员工中心工作汇报签地址 /mine?tab=workreport(&sub=) 折到 /reports?sub= 保书签不失效。
        // 工作台全退役 (2026-11-15 员工中心优化 切片3): 页面+菜单+数据层+后端 workbench 端点一并撤掉,
        // 全员落员工中心。/ 父路由仍保留承载全部 children, 只把空路径子路由改指 /mine;
        // /dashboard 原为工作台别名 (原站菜单 to), 旧书签显式折到同一落点。
        { path: '/dashboard', redirect: '/mine' },
        { path: '', redirect: '/mine' },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

/**
 * 会话里的可见菜单键 (U10 / L3)。路由闸口历来只读 localStorage 这一扇门 (不引 pinia;
 * L25 起引 AUTH_API_ON 这枚编译期常量判轨, 数据层模块无环依赖), 解析不出来就是
 * 拿不到权限上下文 → mock 轨交 menuVisible 放行, 真轨在 beforeEach 里作废会话。
 * 刀2 起页签恢复 (stores/tabsRestore) 同吃这一格, 故导出。
 */
function sessionMenus(): MenuKeyList {
  try {
    const raw = localStorage.getItem('oa-copy.session')
    if (!raw) return undefined // 无会话直判, 不靠 "null"→parse→属性访问抛错的碰巧路径
    const s = JSON.parse(raw) as { menus?: unknown }
    return Array.isArray(s.menus) ? s.menus.map((m) => String(m)) : undefined
  } catch {
    return undefined
  }
}

// 未登录被拦 → 登录页并带回跳 (2026-11-07 B6b 登录回跳): 要去的站内地址进 ?redirect=, 登录成功回到原页
// (复制资料链接发给同事 → 同事登录后直达); 校验与拼装单源 utils/redirect, 首页 / 不带。
router.beforeEach((to) => {
  // 员工中心旧工作汇报签地址 → 独立页 (保留二级签 sub 参数)
  if (to.path === '/mine' && String(to.query.tab ?? '') === 'workreport') {
    const sub = String(to.query.sub ?? '')
    return { path: '/reports', query: sub ? { sub } : {} }
  }
  if (to.meta.public) return true
  if (!localStorage.getItem('oa-copy.session')) return loginRoute(to.fullPath)
  const menus = sessionMenus()
  // L25 兜底收紧: 真轨下解析不出 menus 的会话 (老格式 localStorage 会话, 无 can/menus 键)
  // 视为未授权 —— 清掉回登录页, 内页一个字节都不渲染; mock 轨维持恒放行 (测试依赖, 零变化)。
  if (AUTH_API_ON && !Array.isArray(menus)) {
    localStorage.removeItem('oa-copy.session')
    return loginRoute(to.fullPath)
  }
  // 菜单不渲染之外, 手打 URL 也进不去: 重定向回该角色第一个可见页 + 一句人话 toast, 不新建 403 页。
  // 要去的正是那个落地页时放行 —— pa(项目助理) 这类角色可见菜单只有几个, 否则重定向自环。
  const key = String(to.meta.perm ?? to.name ?? '')
  if (key && !menuVisible(menus, key)) {
    // 无基地管理权限的员工点击旧点结站内信 /base-task/:id 时，引导至「任务量填报」消除死链 (ADR-0017)
    // 不携带老任务 id，避免在新入口（仅含基地经营任务）查无此单而误弹报错
    if (to.name === 'base-task-detail' && menuVisible(menus, 'base-daily')) {
      return { path: '/base-daily' }
    }
    const home = homePath(menus)
    if (to.path === home) return true
    toast(`没有「${String(to.meta.title ?? to.path)}」的访问权限，已回到首页`, 'err')
    return { path: home }
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title
  document.title = title ? `${title} · 嘉创科技 OA` : '嘉创科技 OA'
})

// RouteMeta 模块增强: meta.title 由路由表统一写入 (string, 可缺省), 删掉消费侧的 as 断言;
// crumb/crumbTo = 顶栏面包屑中间级词面与点击落点 (2026-11-07 面包屑可点刀, crumbTo 缺省不渲染点击态)
declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    crumb?: string
    crumbTo?: string
  }
}
