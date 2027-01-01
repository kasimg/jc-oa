<script setup lang="ts">
// 薪酬管理 /payroll — 一级 5 签 / 二级 10 签的壳 (薪酬菜单重组 刀3 切片1; 分组表单源 data/payrollNav.ts)
// 本刀只重组导航, 面板内容逻辑零改动: 「薪资项目/计薪模板」两签整体搬进 components/PayrollConfigPanel.vue
// (它自持「薪资配置」的四个二级签), 其余面板只换挂载位置 (PayrollMonthlyPanel / PayrollPayPanel /
// PayrollArchivePanel / PayrollReportPanel / PayrollOpLogPanel)。薪资组签随合组刀退役。
// 两级签都进地址栏 (?tab=&sub=), 刷新停在原处、链接可分享: 读 query 的合法化走 data/payrollNav 的
// resolveNav 纯函数 (逐行钉在 tests/payroll-nav-url.test.ts), 写回走 router.replace (不污染历史栈)。
// 切片 4: 两级签按权限点显隐 (一级 payroll.nav.<tab> / 二级 payroll.nav.<tab>.<sub>), 地址落点走
// resolveVisibleNav (逐行钉在 tests/payroll-nav-permission.test.ts); 一级点一个都没有 → 内容区出无权限空态。
// KeepAlive 键只取路由 name (utils/route-key.ts:9-11), 切签写 query 不会重建本页实例 —— 面板状态照旧。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast (本轮写点在 PayrollConfigPanel 内);
// 按钮不做前端权限显隐 (红线 G 划界, 照 org/personnel/approval/attendance)。
import { computed, onMounted, ref, shallowRef, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  BarChart3, Calculator, Check, CreditCard, Download, FileSpreadsheet,
  History, List, Lock, Mail, MessageSquare, MoreHorizontal, Plus,
  Settings, SlidersHorizontal, UserCheck, UserMinus,
} from 'lucide-vue-next'
import ActionMenu from '@/components/ActionMenu.vue'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import PayrollConfigPanel from '@/components/PayrollConfigPanel.vue'
import PayrollMonthlyPanel from '@/components/PayrollMonthlyPanel.vue'
import type { PayrollMonthlyHandle } from '@/components/PayrollMonthlyPanel.vue'
import PayrollPayPanel from '@/components/PayrollPayPanel.vue'
import type { PayrollPayHandle } from '@/components/PayrollPayPanel.vue'
import PayrollArchivePanel from '@/components/PayrollArchivePanel.vue'
import type { PayrollArchiveHandle } from '@/components/PayrollArchivePanel.vue'
import PayrollReportPanel from '@/components/PayrollReportPanel.vue'
import type { PayrollReportHandle } from '@/components/PayrollReportPanel.vue'
import PayrollOpLogPanel from '@/components/PayrollOpLogPanel.vue'
import PayrollSlipPanel from '@/components/PayrollSlipPanel.vue'
import type { PayrollSlipHandle } from '@/components/PayrollSlipPanel.vue'
import { ensurePayrollBoot, preparePayrollZone } from '@/data/payroll'
import { DEFAULT_NAV, resolveVisibleNav, subsOf, visibleSubs, visibleTabs, type PayrollTabKey } from '@/data/payrollNav'
import { useAuthStore } from '@/stores/auth'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'

/** 薪酬区 (V333): 保密区页由薄壳 views/payroll-confidential 传 confidential; 缺省 normal = 原 /payroll 行为 */
const props = withDefaults(defineProps<{ zone?: 'normal' | 'confidential' }>(), { zone: 'normal' })

// 子面板挂载前先切区清台账 (两页共用模块级 reactive 状态; V333 保密区同构复用)
preparePayrollZone()

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

/** 本页路由名: 写回地址栏/跟随地址只在停在本页时做 (被 KeepAlive 缓存期间别往别页 query 上写 tab) */
const ROUTE_NAME = props.zone === 'confidential' ? 'payroll-confidential' : 'payroll'

/** 导航点判定 (切片 4): 保密区页映射到专属页签点 payrollConf.nav.*; 管理员由 auth.hasPoint 恒放行 */
const hasPoint = (point: string): boolean => {
  if (props.zone !== 'confidential') return auth.hasPoint(point)
  const mapped = point.startsWith('payroll.nav.') ? `payrollConf.nav.${point.slice('payroll.nav.'.length)}` : point
  return auth.hasPoint(mapped)
}

/** 一级签行 = 有 payroll.nav.<tab> 点的签 (一级只看一级点; 二级点全无的一级签照显, 内容区出空态) */
const TABS = computed(() => visibleTabs(hasPoint).map(({ key, label }) => ({ key, label })))

/** 一个一级点都没有: 签行整块不渲染, 内容区出无权限空态 (也不拿地址里的 tab 写回 URL) */
const denied = computed(() => TABS.value.length === 0)

/** 有二级签的两个一级签的签行 (报表分析/操作记录无二级签, 点进去直接出面板) */
const MONTHLY_SUBS = computed(() => visibleSubs('monthly', hasPoint))
const SLIP_SUBS = computed(() => visibleSubs('slip', hasPoint))
/** 薪资配置的四个二级签 (过滤后传给面板渲染签行, 面板不自判权限) */
const CONFIG_SUBS = computed(() => visibleSubs('config', hasPoint))

/** 启动落点 = 地址 ?tab=&sub= 先合法化再按权限修正 (无任何一级点 → 落默认键, 内容区由 denied 出空态) */
const boot = resolveVisibleNav(route.query, hasPoint)
const tab = shallowRef<PayrollTabKey>(boot.tab ?? DEFAULT_NAV.tab)
const sub = shallowRef<string>(boot.sub)

/** 当前一级签下有没有可渲染内容: 定义里本就有二级签却全被权限点滤光 → 内容区出空态 (一级签照显) */
const panelReady = computed(() => subsOf(tab.value).length === 0 || visibleSubs(tab.value, hasPoint).length > 0)

/** 首挂前不写地址栏: 免得把用户手打/分享进来的地址抹平 (只归一化切换后的键) */
let navSynced = false

/** 生效签写回地址栏 (显式写值: 分享出去直接可读; 无二级签的 tab 抹掉遗留 sub); 别的 query 参数照留 */
watch([tab, sub], ([t, s]) => {
  if (!navSynced || denied.value || route.name !== ROUTE_NAME) return
  const curTab = String(route.query.tab ?? '')
  const curSub = String(route.query.sub ?? '')
  if (curTab === t && curSub === s) return
  const query: Record<string, string | string[]> = {}
  for (const [k, v] of Object.entries(route.query)) {
    if (k === 'tab' || k === 'sub' || v == null) continue
    query[k] = Array.isArray(v) ? v.filter((x): x is string => x !== null) : v
  }
  query.tab = t
  if (s) query.sub = s
  void router.replace({ query })
})

/** 站内再跳进 /payroll?tab=… 时跟着地址走 (KeepAlive 不重建实例, 只靠 onMounted 会停在旧签);
 *  同样过权限过滤 —— 分享进来无权的 ?tab= 落该用户第一个可看签; 一个可看签都没有时落点为空,
 *  签行由 denied 整块收掉 (tab 保留上次值, 免得类型上出现「未定义当前签」状态) */
useSelfQueryWatch(ROUTE_NAME, () => route.query, (q) => {
  const next = resolveVisibleNav(q, hasPoint)
  if (next.tab === null) return
  if (next.tab === tab.value && next.sub === sub.value) return
  tab.value = next.tab
  sub.value = next.sub
})

onMounted(() => {
  navSynced = true
  if (denied.value) return // 一个薪酬签都不可见: 不拉该域数据 (面板也不渲染, 拉了只白吃 403)
  preparePayrollZone()
  void ensurePayrollBoot()
})

/** 权限快照变了 (切页软刷新/重新登录取回点) 就修正当前签: 现签已无权时按地址重新落到可看签,
 *  免得把「已收回权限的签」连面板内容一起留在屏上 (TABS 只随 auth.account 重算, 不随切签变) */
watch(TABS, () => {
  if (denied.value) return
  const next = resolveVisibleNav(route.query, hasPoint)
  if (next.tab === null || (next.tab === tab.value && next.sub === sub.value)) return
  tab.value = next.tab
  sub.value = next.sub
})

/** 一级签切换: 二级签不属于新签 (或该签可见二级签为空) 时落该签第一个**可见**二级签 */
function selectTab(key: PayrollTabKey): void {
  tab.value = key
  const next = visibleSubs(key, hasPoint)
  sub.value = next.some((s) => s.key === sub.value) ? sub.value : (next[0]?.key ?? '')
}

/** 面板页签重挂键: 露面刷新时翻一位, 面板随 :key 重挂 → onMounted 现拉 (考勤月报 epoch 同款) */
const panelEpoch = shallowRef(0)

/** 「薪资配置」面板把手: reloadActive = 露面按现筛选重查 (不重挂以免丢筛选/页码);
 *  openCreate = 页头「新建」钮按二级签分流开各 Modal (刀4: 钮从面板签行迁页头, 开窗逻辑留面板);
 *  openArchiveFix = 页头「办理定薪」钮转发档案面板开窗 (档案签级动作) */
interface PayrollConfigHandle { reloadActive: () => void, openCreate: () => void, openArchiveFix: () => void }
const configPanel = ref<PayrollConfigHandle | null>(null)

/** 工资发放面板把手: 页头「创建发放批」钮按签渲染 (开窗逻辑留面板) */
const payPanel = ref<PayrollPayHandle | null>(null)
/** 离职结算包装件 (PayrollArchivePanel view=settlements) 把手: 转发子面板的「登记结算」 */
const settlementArchivePanel = ref<PayrollArchiveHandle | null>(null)
/** 电子工资条面板把手: 页头「创建工资条批」钮按签渲染 (开窗逻辑留面板) */
const slipPanel = ref<PayrollSlipHandle | null>(null)

/** 月度计薪单面板把手 (刀3 切片2c; V292 起「生成」下线): 批操作钮从面板工具卡上提页头 #tab-actions;
 *  文案/disabled 判据/确认框 target 逐字照原面板, 开窗与确认逻辑留面板 */
const monthlyPanel = ref<PayrollMonthlyHandle | null>(null)

/** 报表分析面板把手 (样式漏网清剿刀A): 三卡「导出 CSV」钮上提页头 #tab-actions (报表签),
 *  年度筛选状态与导出逻辑留面板 (handler/文案照原面板) */
const reportPanel = ref<PayrollReportHandle | null>(null)

/** 页头「更多」菜单: 导出 Excel / 取消确认 (取消确认翻整批锁定态, 标 danger);
 *  禁用判据照原面板: 导出 = 组已选, 取消确认 = 组×年月齐且无批操作在飞 */
const monthlyMoreItems = computed(() => [
  { key: 'export', label: '导出 Excel', disabled: !monthlyPanel.value?.groupId || Boolean(monthlyPanel.value?.exportBusy) },
  { key: 'unlock', label: '取消确认', danger: true, disabled: !monthlyPanel.value?.periodReady || Boolean(monthlyPanel.value?.batchBusy) },
])
function onMonthlyMore(key: string): void {
  if (key === 'export') void monthlyPanel.value?.exportExcel()
  else if (key === 'unlock') monthlyPanel.value?.openConfirmUnlock()
}

/** 页头「新建」钮词面按二级签映射 (刀4: 面板签行 ToolRow 退役; 档案签无新建 → 映射为空即无钮) */
const CREATE_LABEL: Partial<Record<string, string>> = { items: '新建项目', templates: '新建模板' }
const createLabel = computed(() => CREATE_LABEL[sub.value] ?? '')

/** 生效切签 (直达一级+二级; 二级不在可见清单时回落首个可见二级) */
function selectNav(nextTab: PayrollTabKey, nextSub: string): void {
  tab.value = nextTab
  const next = visibleSubs(nextTab, hasPoint)
  sub.value = next.some((s) => s.key === nextSub) ? nextSub : (next[0]?.key ?? '')
}

const RAIL_META: Record<string, { short: string; icon: Component }> = {
  'config.items': { short: '项目', icon: List },
  'config.templates': { short: '模板', icon: FileSpreadsheet },
  'config.settings': { short: '设置', icon: Settings },
  'config.archives': { short: '档案', icon: UserCheck },
  'monthly.monthly': { short: '月度', icon: Calculator },
  'monthly.pay': { short: '发放', icon: CreditCard },
  'monthly.settlements': { short: '离职', icon: UserMinus },
  'slip.batches': { short: '工资条', icon: Mail },
  'slip.feedbacks': { short: '反馈', icon: MessageSquare },
  'slip.stats': { short: '统计', icon: BarChart3 },
  report: { short: '报表', icon: BarChart3 },
  oplog: { short: '日志', icon: History },
}

const railSubTabs = computed<RailSubTab[]>(() => {
  if (denied.value) return []
  const out: RailSubTab[] = []
  for (const t of visibleTabs(hasPoint)) {
    const subs = visibleSubs(t.key, hasPoint)
    if (subsOf(t.key).length === 0) {
      const meta = RAIL_META[t.key] ?? { short: t.label.slice(0, 2), icon: SlidersHorizontal }
      out.push({
        name: `${ROUTE_NAME}:${t.key}`,
        title: t.label,
        shortLabel: meta.short,
        icon: meta.icon,
        active: tab.value === t.key,
        onSelect: () => selectNav(t.key, ''),
      })
    } else {
      for (const s of subs) {
        const meta = RAIL_META[`${t.key}.${s.key}`] ?? { short: s.label.slice(0, 2), icon: SlidersHorizontal }
        out.push({
          name: `${ROUTE_NAME}:${t.key}.${s.key}`,
          title: s.label,
          shortLabel: meta.short,
          icon: meta.icon,
          active: tab.value === t.key && sub.value === s.key,
          onSelect: () => selectNav(t.key, s.key),
        })
      }
    }
  }
  return out
})

const subTabsInRail = useSubTabs(railSubTabs)

const topbarActions = computed<TopbarActionItem[]>(() => {
  if (denied.value) return []
  if (tab.value === 'config' && sub.value === 'archives') {
    return [{
      id: 'payroll-archive-fix',
      label: '办理定薪',
      icon: Plus,
      primary: true,
      onClick: () => configPanel.value?.openArchiveFix(),
    }]
  }
  if (tab.value === 'config' && createLabel.value) {
    return [{
      id: 'payroll-config-create',
      label: createLabel.value,
      icon: Plus,
      primary: true,
      onClick: () => configPanel.value?.openCreate(),
    }]
  }
  if (tab.value === 'monthly' && sub.value === 'monthly') {
    return [
      {
        id: 'payroll-monthly-calc',
        label: '整批计算',
        icon: Check,
        disabled: !monthlyPanel.value?.periodReady || Boolean(monthlyPanel.value?.batchBusy),
        onClick: () => monthlyPanel.value?.calculate(),
      },
      {
        id: 'payroll-monthly-lock',
        label: '整批确认锁定',
        icon: Lock,
        disabled: !monthlyPanel.value?.periodReady || Boolean(monthlyPanel.value?.batchBusy),
        onClick: () => monthlyPanel.value?.openConfirmLock(),
      },
      {
        id: 'payroll-monthly-export',
        label: '导出 Excel',
        icon: Download,
        secondary: true,
        disabled: !monthlyPanel.value?.groupId || Boolean(monthlyPanel.value?.exportBusy),
        onClick: () => { void monthlyPanel.value?.exportExcel() },
      },
      {
        id: 'payroll-monthly-unlock',
        label: '取消确认',
        secondary: true,
        disabled: !monthlyPanel.value?.periodReady || Boolean(monthlyPanel.value?.batchBusy),
        onClick: () => monthlyPanel.value?.openConfirmUnlock(),
      },
    ]
  }
  if (tab.value === 'monthly' && sub.value === 'pay') {
    return [{
      id: 'payroll-pay-create',
      label: '创建发放批',
      icon: Plus,
      primary: true,
      onClick: () => payPanel.value?.openCreate(),
    }]
  }
  if (tab.value === 'monthly' && sub.value === 'settlements') {
    return [{
      id: 'payroll-settlement-create',
      label: '登记结算',
      icon: Plus,
      primary: true,
      onClick: () => settlementArchivePanel.value?.openCreateSettlement(),
    }]
  }
  if (tab.value === 'slip' && sub.value === 'batches') {
    return [{
      id: 'payroll-slip-create',
      label: '创建工资条批',
      icon: Plus,
      primary: true,
      onClick: () => slipPanel.value?.openCreateBatch(),
    }]
  }
  if (tab.value === 'report') {
    return [
      {
        id: 'payroll-report-monthly',
        label: '导出月度汇总',
        icon: Download,
        onClick: () => { void reportPanel.value?.exportMonthly() },
      },
      {
        id: 'payroll-report-tax',
        label: '导出年度个税',
        icon: Download,
        onClick: () => { void reportPanel.value?.exportTax() },
      },
      {
        id: 'payroll-report-dept',
        label: '导出部门成本',
        icon: Download,
        secondary: true,
        onClick: () => { void reportPanel.value?.exportDept() },
      },
    ]
  }
  return []
})

useTopbarActions(topbarActions)

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 项目+模板首页+组首页+员工下拉+部门树一把灌), 这里跳过首挂; 再露面按当前签最小化重拉 ——
// 薪资配置的三个列表签交给面板按现筛选重查, 其余面板签翻 epoch 重挂自拉 (面板自管数据口径不变)
let payrollSeen = false
useKeepAliveRefresh(() => {
  if (!payrollSeen) {
    payrollSeen = true
    return
  }
  if (denied.value) return // 无任何薪酬签可见: 不拉该域数据 (同 onMounted 口径)
  preparePayrollZone()
  void ensurePayrollBoot()
  const listSub = tab.value === 'config' && ['items', 'templates'].includes(sub.value)
  if (listSub) configPanel.value?.reloadActive()
  else panelEpoch.value++
})
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!subTabsInRail"
      :title="props.zone === 'confidential' ? '保密区薪酬管理' : '薪酬配置'"
    >
      <!-- 签级动作 (刀4: 薪资配置两列表签的「新建」从面板签行迁页头): 词面按二级签映射 (档案签无新建),
           点击经面板 defineExpose 把手分流开各 Modal (开窗逻辑留面板);
           档案签的业务动作「办理定薪」同住此槽 (动作宿主五处之一) -->
      <template #tab-actions>
        <button
          v-if="!subTabsInRail && !denied && tab === 'config' && sub === 'archives'"
          class="btn primary"
          @click="configPanel?.openArchiveFix()"
        >
          <Plus class="h-4 w-4" /> 办理定薪
        </button>
        <button
          v-if="!subTabsInRail && !denied && tab === 'config' && createLabel"
          class="btn primary"
          @click="configPanel?.openCreate()"
        >
          <Plus class="h-4 w-4" /> {{ createLabel }}
        </button>
        <!-- 月度计薪单签级动作 (刀3 切片2c: 从面板工具卡上提; V292 生成钮下线): 可见钮 ≤3,
             导出/取消确认收「更多」; 文案与 disabled 判据逐字照原面板, 点击经 defineExpose 把手回落面板逻辑 -->
        <button
          v-if="!subTabsInRail && !denied && tab === 'monthly' && sub === 'monthly'"
          class="btn"
          :disabled="!monthlyPanel?.periodReady || monthlyPanel?.batchBusy"
          @click="monthlyPanel?.calculate()"
        >
          <Check class="mr-1 h-3.5 w-3.5" />整批计算
        </button>
        <button
          v-if="!subTabsInRail && !denied && tab === 'monthly' && sub === 'monthly'"
          class="btn"
          :disabled="!monthlyPanel?.periodReady || monthlyPanel?.batchBusy"
          @click="monthlyPanel?.openConfirmLock()"
        >
          <Lock class="mr-1 h-3.5 w-3.5" />整批确认锁定
        </button>
        <ActionMenu
          v-if="!subTabsInRail && !denied && tab === 'monthly' && sub === 'monthly'"
          :items="monthlyMoreItems"
          @select="onMonthlyMore"
        >
          <template #trigger="{ toggle }">
            <button
              type="button"
              class="btn"
              @click="toggle"
            >
              <MoreHorizontal class="mr-1 h-4 w-4" />更多
            </button>
          </template>
        </ActionMenu>
        <!-- 计薪与发放 / 电子工资条签级动作 (刀3 切片2b: 从面板筛选行上提, 开窗逻辑留面板) -->
        <button
          v-if="!subTabsInRail && !denied && tab === 'monthly' && sub === 'pay'"
          class="btn primary"
          @click="payPanel?.openCreate()"
        >
          <Plus class="h-4 w-4" /> 创建发放批
        </button>
        <button
          v-if="!subTabsInRail && !denied && tab === 'monthly' && sub === 'settlements'"
          class="btn primary"
          @click="settlementArchivePanel?.openCreateSettlement()"
        >
          <Plus class="h-4 w-4" /> 登记结算
        </button>
        <button
          v-if="!subTabsInRail && !denied && tab === 'slip' && sub === 'batches'"
          class="btn primary"
          @click="slipPanel?.openCreateBatch()"
        >
          <Plus class="h-4 w-4" /> 创建工资条批
        </button>
        <!-- 报表分析签级动作 (样式漏网清剿刀A: 三卡「导出 CSV」从卡头上提): 文案/handler 照原面板,
             年度筛选状态住面板, 点击经 defineExpose 把手直调 -->
        <button
          v-if="!subTabsInRail && !denied && tab === 'report'"
          class="btn"
          @click="reportPanel?.exportMonthly()"
        >
          <Download class="mr-1 h-3.5 w-3.5" />导出 CSV
        </button>
        <button
          v-if="!subTabsInRail && !denied && tab === 'report'"
          class="btn"
          @click="reportPanel?.exportTax()"
        >
          <Download class="mr-1 h-3.5 w-3.5" />导出 CSV
        </button>
        <button
          v-if="!subTabsInRail && !denied && tab === 'report'"
          class="btn"
          @click="reportPanel?.exportDept()"
        >
          <Download class="mr-1 h-3.5 w-3.5" />导出 CSV
        </button>
      </template>
    </PageHeader>

    <DataLoadBanner
      tag="payroll"
      :retry="ensurePayrollBoot"
    />

    <!-- 一级签 + 面板槽 (分段签视觉单源 Tabs.vue; 弹窗/抽屉是页级浮层, 住在各自面板里) -->
    <OptionalPageTabs
      v-if="!denied"
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="selectTab"
    >
      <!-- 空态 (红线 E5 事实陈述): 一级点有但该签二级点全无 → 一级签照显, 内容区无可见页签 -->
      <div
        v-if="!panelReady"
        class="rounded-[10px] border border-dashed border-line px-6 py-16 text-center text-[13px] text-ink-3"
      >
        暂无可见的页签
      </div>

      <!-- ============ 一级签: 薪资配置 (四个二级签的签行在 PayrollConfigPanel 内, 清单按点过滤后传入) ============
           v-show 而非 v-if: 三个列表二级签的筛选词/页码原本住在页壳 setup (切签不销毁), 搬进面板后
           若随一级签销毁就会静默丢筛选 —— 常驻挂载等价于原行为, 首屏仍只有本面板在 DOM 里 -->
      <PayrollConfigPanel
        v-show="panelReady && tab === 'config'"
        ref="configPanel"
        :zone="props.zone"
        :active="sub"
        :subs="CONFIG_SUBS"
        :epoch="panelEpoch"
        :hide-sub-tabs="subTabsInRail"
        @select="sub = $event"
      />

      <!-- ============ 一级签: 计薪与发放 (三签 = 原月度计薪单/工资发放/员工薪资里的离职结算) ============ -->
      <OptionalPageTabs
        v-if="panelReady && tab === 'monthly'"
        :enabled="!subTabsInRail"
        wrapper-class="flex min-h-0 flex-1 flex-col"
        :tabs="MONTHLY_SUBS"
        :active="sub"
        bounded
        flush
        @select="sub = $event"
      >
        <!-- 月度计薪单 (组×年月批操作 + 分页列表 + 单人详情抽屉; 面板自管数据) -->
        <PayrollMonthlyPanel
          v-if="sub === 'monthly'"
          ref="monthlyPanel"
          :key="panelEpoch"
        />
        <!-- 工资发放 (批次状态机 + 银行代发 CSV; 面板自管数据, V155) -->
        <PayrollPayPanel
          v-else-if="sub === 'pay'"
          ref="payPanel"
          :key="panelEpoch"
        />
        <!-- 离职结算 (PayrollArchivePanel 的 settlements 视图, 三签行归本页) -->
        <PayrollArchivePanel
          v-else-if="sub === 'settlements'"
          ref="settlementArchivePanel"
          :key="panelEpoch"
          view="settlements"
        />
      </OptionalPageTabs>

      <!-- ============ 一级签: 电子工资条 (三块内容住 PayrollSlipPanel, 签行归本页; 面板由切片 2 从原 /payslip 搬入) ============ -->
      <OptionalPageTabs
        v-else-if="panelReady && tab === 'slip'"
        :enabled="!subTabsInRail"
        wrapper-class="flex min-h-0 flex-1 flex-col"
        :tabs="SLIP_SUBS"
        :active="sub"
        bounded
        flush
        @select="sub = $event"
      >
        <PayrollSlipPanel
          :key="panelEpoch"
          ref="slipPanel"
          :active="sub"
        />
      </OptionalPageTabs>

      <!-- ============ 一级签: 报表分析 (无二级签) ============ -->
      <PayrollReportPanel
        v-else-if="panelReady && tab === 'report'"
        ref="reportPanel"
        :key="panelEpoch"
      />

      <!-- ============ 一级签: 操作记录 (无二级签; 模块筛选 + 分页只读台账, V150) ============ -->
      <PayrollOpLogPanel
        v-else-if="panelReady && tab === 'oplog'"
        :key="panelEpoch"
      />
    </OptionalPageTabs>

    <!-- 无权限空态: 一个一级点的都没有 (红线 E5 事实陈述, 不写「请申请权限」族) -->
    <div
      v-else
      class="rounded-[10px] border border-dashed border-line px-6 py-16 text-center text-[13px] text-ink-3"
    >
      当前账号没有薪酬页面的访问权限
    </div>
  </div>
</template>
