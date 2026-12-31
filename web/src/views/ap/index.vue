<script setup lang="ts">
// 付款管理 AP — 对照 docs/dom/payments.md 与 ref-ap-*.png
// unit④b: 付款台账(待办/排期/资金计划/报销) + 进项发票; 「标记支付成功」= 现金口径终态, 落项目已付
import { computed, ref, shallowRef } from 'vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { AlertTriangle, Check, Download, FileDown, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import KvGrid from '@/components/KvGrid.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import type { KvRow } from '@/components/KvGrid.vue'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ApBaseExpenseTodoPanel from '@/components/ApBaseExpenseTodoPanel.vue'
import ApPayDetailDrawer from '@/components/ApPayDetailDrawer.vue'
import ApFundPlan from '@/components/ApFundPlan.vue'
import ApInvoiceTab from '@/components/ApInvoiceTab.vue'
import ApReimList from '@/components/ApReimList.vue'
import ApSchedule from '@/components/ApSchedule.vue'
import { useRouter } from 'vue-router'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import Tabs from '@/components/Tabs.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import { useFormDirty } from '@/composables/useFormDirty'
import { BASE_EXPENSE_AP_TOTALS, loadBaseExpenseApTodo } from '@/data/baseOperatingExpense'
import { PAY_KIND_LIST, PAY_KINDS, apScheduleRows, inputInvoiceRows, markPaid, payGroupOf, payMarkSummary, payTodoBlock, payTodoRows, refreshSettles, reimDetailKv } from '@/data/settles'
import type { PayTodoRow } from '@/data/settles'
import { apScheduleCsv, payTodoCsv } from '@/data/settleExport'
import { refreshReims } from '@/data/reimbursements'
import { centsSum } from '@/biz/money'
import { domainOn } from '@/utils/apiDomains'
import { downloadCsv } from '@/utils/csv'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import {
  apStateTone,
  PAYROLL_STATES,
} from '@/biz/settle';
import { BILL_KEYS } from '@/biz/state-texts.gen';
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F3): 「标记付款结果」族走 markPaid 域路由两端点 —— 结算行 /settle/mark-paid =
// settle.pay、报销行 /api/reim/mark-paid = reim.pay, 多点 any-of (工资行本地置态无端点随行); 导出两枚
// (前端拼 CSV, 列与页面表格同源 data/settleExport) 与票面预览/下载纯前端不闸。seed 树点 act:settle.pay/act:reim.pay 同名对齐。
const auth = useAuthStore()
const router = useRouter()
const canMarkPay = auth.hasAnyPoint([PT['settle.pay'], PT['reim.pay']])
const canAccessBaseExpenseAp = computed(() => auth.hasAnyPoint([
  PT['baseoperating.payment'],
  PT['baseoperating.view'],
  PT['baseoperating.expense'],
]))
const baseOperatingApiOn = domainOn('baseOperating')

const PAGE_TABS = [
  { key: 'payledger', label: '付款台账' },
  { key: 'invoices', label: '进项发票' },
] as const
type MainTabKey = typeof PAGE_TABS[number]['key']
const mainTab = shallowRef<MainTabKey>('payledger')
const subTab = ref(0)
const todoMode = shallowRef<'general' | 'baseExpense'>('general')
const tick = ref(0)
function bump(): void { tick.value += 1 }

function refreshBaseExpenseApIfAllowed(): Promise<void> {
  if (!baseOperatingApiOn || !canAccessBaseExpenseAp.value) return Promise.resolve()
  return loadBaseExpenseApTodo().catch(() => {})
}

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 原回调只跑已备忘 boot 形同缓存
// (invoices 同款假接线) —— 改 refreshSettles+refreshReims 作废备忘真发 GET, 付款台账 settle 侧
// 与报销一览 reim 侧露面见最新, 落表后 bump 踢非响应依赖重算; 失败静默走 BOOT_ERRORS 警示条
useKeepAliveRefresh(() => {
  void Promise.all([refreshSettles(), refreshReims(), refreshBaseExpenseApIfAllowed()]).then(() => bump())
})

// 状态三档: 支付失败不能和待付款同色 —— 一件是「还没办」, 一件是「办砸了要重打」(SRC Ap.vue:200-202)
// 状态列色与分组判据照 SRC Ap.vue stateTone / biz/finance.js payGroupOf (F135):
// 三类各用各的原生状态词, 只有分组时才跨类型映射 —— 打款成功=工资行终态、待打款=工资行待付态
const STATE_ORDER: Record<string, number> = { 待付款: 0, 支付中: 0, 待打款: 0, 支付成功: 1, 已付款: 1, 打款成功: 1 }
function stateRank(s: string): number {
  return STATE_ORDER[s] ?? 2
}
// 状态列色点: 待付款·支付中·待打款橙 / 支付成功·已付款·打款成功绿 / 支付失败·打款失败·已驳回红 / 其余灰
function stateDot(s: string): string {
  const tone = apStateTone(s)
  if (tone === 'up') return 'bg-up'
  if (tone === 'down') return 'bg-down'
  if (s === BILL_KEYS.pay || s === BILL_KEYS.paying || s === PAYROLL_STATES.pending) return 'bg-warn'
  return 'bg-ink-3/50'
}

// —— ① 付款待办 ——
const todoAll = computed(() => {
  void tick.value
  return payTodoRows()
})
// 页签名照原站「付款待办（三类）」, 待付笔数走页签 badge 不拼进标题 —— 拼进去按文字找页签的脚本
// 每加一笔单子就断一次(SRC Ap.vue:88-93); badge 数值口径 = 「待付款」+「支付中」状态行数
const SUB_TABS = ['付款待办（三类）', '打款汇总表', '每月资金计划', '报销']
const subBadges = computed<(number | undefined)[]>(() => [
  todoAll.value.filter((r) => r.state === BILL_KEYS.pay || r.state === BILL_KEYS.paying).length, undefined, undefined, undefined,
])

const todoKw = ref('')
const todoGroup = ref('') // 快捷状态组开关: '' = 全部 / 待付款 / 已付款 (与表头状态列联动收窄)
const BIZ_OPTIONS: string[] = PAY_KIND_LIST

const todoBaseRows = computed(() => {
  let rows = [...todoAll.value]
  if (todoKw.value.trim()) {
    const q = todoKw.value.trim()
    rows = rows.filter((r) => r.id.includes(q) || r.payee.includes(q) || r.summary.includes(q))
  }
  if (todoGroup.value) rows = rows.filter((r) => payGroupOf(r.state) === todoGroup.value)
  return rows
})

const todoCols = computed<OaCol<PayTodoRow>[]>(() => [
  { key: 'kind', title: '业务类型', width: 'w-[70px]', filterType: 'enum', tdClass: 'text-ink-2' },
  { key: 'id', title: '单号', width: 'w-[90px]', strong: true, filterType: 'text' },
  { key: 'payee', title: '收款方', width: 'w-[100px]', filterType: 'enum' },
  { key: 'summary', title: '摘要', width: 'w-[176px]', filterType: 'text', tdClass: 'leading-[1.6]' },
  { key: 'amount', title: '金额（元）', width: 'w-[80px]', num: true, strong: true, filterType: 'num', text: (r) => money(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'state', title: '状态', width: 'w-[80px]', filterType: 'enum', sortValue: (r) => stateRank(r.state) },
  { key: 'mid', title: '拆批（月中 / 月末）', width: 'w-[104px]', num: true, filterType: 'num', filterValue: (r) => (r.kind === PAY_KINDS.settle ? r.mid : null), sortValue: (r) => (r.kind === PAY_KINDS.settle ? r.mid : null) },
  { key: 'mat', title: '材料', width: 'w-[74px]', filterType: 'text', filterValue: (r) => (r.kind === PAY_KINDS.settle ? `盖章 ${r.stampCount} 发票 ${r.invCount}` : '') },
  {
    key: 'op',
    title: '操作',
    width: 'w-[128px]',
    type: 'actions',
    acts: (r) => [
      { k: 'detail', t: '详情', icon: 'eye' },
      ...(r.canMark && canMarkPay ? ([{ k: 'mark', t: '标记付款', icon: 'banknote', primary: true }] as OaRowAct[]) : []),
    ],
  },
])

const {
  colFilters: todoColFilters,
  sort: todoSortState,
  filteredRows: todoFiltered,
  conflictCols: todoConflictCols,
  facetLoader: todoFacetLoader,
  filterEpoch: todoFilterEpoch,
  clearColFilters: clearTodoColFilters,
} = useTableHeaderFilter(() => todoBaseRows.value, () => todoCols.value, {
  defaultCompare: (a, b) => Number(b.canMark) - Number(a.canMark) || b.id.localeCompare(a.id),
  topFilterKey: () => [todoKw.value, todoGroup.value, tick.value],
})

const todoPage = shallowRef(1)
const todoPageSize = shallowRef(20)

function clearTodoFilters(): void {
  todoKw.value = ''
  todoGroup.value = ''
  clearTodoColFilters()
}

// —— 表底合计行: 分类小计 + 总额(按当前筛选行集, 全状态, 定点精度) ——
const todoTotals = computed(() => {
  const rows = todoFiltered.value
  const byKind = BIZ_OPTIONS.map((k) => {
    const g = rows.filter((r) => r.kind === k)
    return { kind: k, count: g.length, amount: centsSum(g.map((r) => r.amount)) }
  }).filter((x) => x.count > 0)
  return { count: rows.length, total: centsSum(rows.map((r) => r.amount)), byKind }
})

const selected = ref<string[]>([])
function onTodoAct(r: PayTodoRow, k: string): void {
  if (k === 'detail') openDetail(r)
  else openMark([r.id])
}
/** 导出所选: 勾中的行 (筛选变化时已自动清空 selected, 确保仅导出可见勾选行) */
function exportSelected(): void {
  const rows = todoFiltered.value.filter((r) => selected.value.includes(r.id))
  if (!rows.length) return
  downloadCsv('付款待办.csv', payTodoCsv(rows))
  toast('已导出 付款待办.csv')
}
/** 页头「导出打款汇总表」= 打款汇总表页签那张按结算单汇总的应付排期 (与表内「导出」同一份列) */
function exportPaySummary(): void {
  downloadCsv('打款汇总表.csv', apScheduleCsv(apScheduleRows()))
  toast('已导出 打款汇总表.csv')
}
// 付款待办行详情抽屉(结算/报销/工资三类共用)
const detailRow = ref<PayTodoRow | null>(null)
function openDetail(r: PayTodoRow): void {
  detailRow.value = r
}
function markFromDetail(r: PayTodoRow): void {
  detailRow.value = null
  openMark([r.id])
}

// —— 标记付款结果弹窗(单行/批量共用; saving 忙态防重 + 行内错误条, err 来自数据层 throw 双轨同源) ——
const markIds = ref<string[]>([])
const markFrom = ref<'bulk' | 'one'>('one') // 标题随入口切(SRC :569): 批量勾选=「批量标记支付成功」/ 行钮与详情=「标记付款结果」
const markNote = ref('')
const markSaving = ref(false)
const markErr = ref('')
const markOpen = computed(() => markIds.value.length > 0)
const { isDirty: markDirty } = useFormDirty(() => ({ note: markNote.value }), markOpen)
const markRows = computed(() => todoAll.value.filter((r) => markIds.value.includes(r.id)))
// 批量标记计划(SRC biz/finance.js bulkMarkPlan 同式): 能标的和不能标的分开列, 不能标的要说得出卡在哪
const markPlan = computed(() => {
  const ok = markRows.value.filter((r) => !payTodoBlock(r))
  const bad = markRows.value.filter((r) => payTodoBlock(r)).map((r) => ({ row: r, why: payTodoBlock(r) }))
  return { ok, bad, total: ok.reduce((s, r) => s + r.amount, 0), byKind: payMarkSummary(ok) }
})
function openMark(ids: string[], from: 'bulk' | 'one' = 'one'): void {
  markIds.value = ids
  markFrom.value = from
  markNote.value = ''
  markErr.value = ''
}
async function confirmMark(): Promise<void> {
  if (markSaving.value) return
  const ids = markPlan.value.ok.map((r) => r.id)
  if (!ids.length) {
    markErr.value = '选中的这些都不满足付款前置，没有可标记的'
    return
  }
  const n = ids.length
  markSaving.value = true
  markErr.value = ''
  try {
    await markPaid(ids, markNote.value.trim())
    selected.value = selected.value.filter((id) => !ids.includes(id))
    markIds.value = []
    bump()
    toast(`已标记 ${n} 笔为已付`)
  } catch (e) {
    markErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    markSaving.value = false
  }
}

// 单行报销: 网银备注必须含报销单号, 弹窗里直接给出可复制的备注串
const markSingleReim = computed<PayTodoRow | null>(() => {
  const one = markRows.value.length === 1 ? markRows.value[0] : undefined
  return one && one.kind === PAY_KINDS.reim ? one : null
})
/** 单条报销标记弹窗前置明细 8 项(SRC Ap.vue:591 前置 KvList 复用 detailKv, F137): 与详情抽屉报销支同一份 reimDetailKv */
const markSingleKv = computed<KvRow[]>(() => (markSingleReim.value
  ? reimDetailKv(markSingleReim.value).map(([k, v]) => ({ k, v }))
  : []))
async function copyPayNote(note: string): Promise<void> {
  try {
    await navigator.clipboard.writeText(note)
    toast('打款备注已复制')
  } catch {
    toast('浏览器不允许自动复制，请手动选中复制', 'err')
  }
}

// —— 主 Tab 2: 进项发票 (抽出为 ApInvoiceTab, invRows 留父经 props 传水保 tick 换水联动) ——
const invRows = computed(() => {
  void tick.value
  return inputInvoiceRows()
})

useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (mainTab.value !== 'payledger') return []
  return [
    {
      id: 'ap-export-summary',
      label: '导出打款汇总表',
      icon: Download,
      onClick: exportPaySummary,
    },
    {
      id: 'ap-go-settle',
      label: '前往结算管理',
      icon: FileDown,
      primary: true,
      onClick: () => { void router.push('/settle') },
    },
  ]
}))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => PAGE_TABS.map((t) => ({
  name: `ap:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: mainTab.value === t.key,
  onSelect: () => { mainTab.value = t.key },
}))))

useFilterRail(computed(() => {
  if (mainTab.value !== 'payledger' || subTab.value !== 0 || todoMode.value !== 'general') return null
  return {
    scopes: [
      { key: '', label: '全部状态', shortLabel: '全部' },
      { key: '待付款', label: '待付款', shortLabel: '待付' },
      { key: '已付款', label: '已付款', shortLabel: '已付' },
    ],
    activeScope: todoGroup.value,
    onSelectScope: (g: string) => { todoGroup.value = g },
    searchEnabled: true,
    search: todoKw.value,
    searchPlaceholder: '搜索单号 / 收款方 / 摘要…',
    onUpdateSearch: (v: string) => { todoKw.value = v },
    cols: todoCols.value,
    priorityCols: ['kind', 'state', 'payee', 'amount', 'id', 'summary'],
    colFilters: todoColFilters.value,
    conflictCols: todoConflictCols.value,
    facetLoader: todoFacetLoader,
    onUpdateColFilters: (next) => { todoColFilters.value = next },
    onClearAll: clearTodoFilters,
  }
}))
</script>

<template>
  <!-- 刀3批4 视口帽: 页根 page-bounded 收缩链, 主表卡 flex-1 内滚, 上方筛选/操作钮钉住 -->
  <div class="page-bounded">
    <!-- 页头在上 (2026-11-05 修序): 标题固定不随签换字, 页签挪标题下方与全站骨架对齐 -->
    <PageHeader title="付款管理 AP" />

    <DataLoadBanner
      tag="settles"
      :retry="() => void refreshSettles()"
    />

    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="PAGE_TABS"
      :active="mainTab"
      bounded
      @select="mainTab = $event"
    >
      <!-- ═══ 主 Tab 1: 付款台账 ═══ -->
      <template v-if="mainTab === 'payledger'">
        <div>
          <Tabs
            v-model="subTab"
            :tabs="SUB_TABS"
            :badges="subBadges"
          />
        </div>

        <!-- ① 付款待办: 签级动作已迁页头 #tab-actions (刀6), 列表签 ListPane；支持切换基地支出付款待办 -->
        <template v-if="subTab === 0">
          <div
            v-if="canAccessBaseExpenseAp"
            class="flex flex-wrap items-center gap-2"
          >
            <button
              class="btn sm"
              :class="todoMode === 'general' ? 'primary' : ''"
              @click="todoMode = 'general'"
            >
              常规付款待办（结算 / 报销 / 工资）
            </button>
            <button
              class="btn sm"
              :class="todoMode === 'baseExpense' ? 'primary' : ''"
              @click="todoMode = 'baseExpense'"
            >
              基地支出付款待办
              <span
                v-if="BASE_EXPENSE_AP_TOTALS.activeTodoCount > 0"
                class="ml-1 rounded-full bg-warn-soft px-1.5 py-0.5 text-[11px] font-bold text-warn"
              >{{ BASE_EXPENSE_AP_TOTALS.activeTodoCount }}</span>
            </button>
          </div>

          <ApBaseExpenseTodoPanel
            v-if="todoMode === 'baseExpense' && canAccessBaseExpenseAp"
            @changed="bump"
          />

          <div
            v-else
            class="flex min-h-0 flex-col"
          >
            <!-- 10 列表 (ADR 0018 表头合并排序筛选): 筛选变动自动清空已勾选, 仅排序保留勾选 -->
            <ListPane
              v-model:search="todoKw"
              v-model:col-filters="todoColFilters"
              v-model:sort="todoSortState"
              v-model:page="todoPage"
              v-model:page-size="todoPageSize"
              v-model:selected="selected"
              selectable
              header-filter
              hide-top-bar
              :has-extra-active="Boolean(todoGroup)"
              :cols="todoCols"
              :rows="todoFiltered"
              :facet-loader="todoFacetLoader"
              :conflict-cols="todoConflictCols"
              :filter-epoch="todoFilterEpoch"
              :row-key="(r: PayTodoRow) => r.id"
              empty-text="没有符合条件的付款待办"
              @reset="clearTodoFilters"
              @act="onTodoAct"
            >
              <template #batch-actions>
                <button
                  v-if="canMarkPay"
                  class="btn primary sm"
                  :disabled="!selected.length"
                  :title="selected.length ? '' : '未勾选要标记的行'"
                  @click="openMark([...selected], 'bulk')"
                >
                  批量标记支付成功<template v-if="selected.length">
                    · {{ selected.length }}
                  </template>
                </button>
                <button
                  class="btn sm"
                  :disabled="!selected.length"
                  :title="selected.length ? '' : '未勾选要导出的行'"
                  @click="exportSelected"
                >
                  导出所选
                </button>
              </template>
              <template #cell-state="{ row }">
                <span class="flex items-center gap-1.5">
                  <span
                    class="inline-block h-[7px] w-[7px] rounded-full"
                    :class="stateDot(row.state)"
                  />
                  <span class="text-[13px] text-ink-2">{{ row.state }}</span>
                </span>
              </template>
              <template #cell-mid="{ row }">
                <span v-if="row.kind === PAY_KINDS.settle">{{ money(row.mid) }} / {{ money(row.end) }}</span>
                <span
                  v-else
                  class="text-ink-3"
                >—</span>
              </template>
              <template #cell-mat="{ row }">
                <span
                  v-if="row.kind === PAY_KINDS.settle"
                  class="text-[12.5px] leading-[1.6] text-ink-2"
                >盖章 {{ row.stampCount }} 发票 {{ row.invCount }}</span>
                <span
                  v-else
                  class="text-ink-3"
                >—</span>
              </template>
              <template #foot>
                <tr class="border-t-2 border-line font-bold text-ink">
                  <td
                    colspan="2"
                    class="whitespace-nowrap"
                  >
                    合计 {{ todoTotals.count }} 笔
                  </td>
                  <td colspan="3">
                    <span
                      v-for="x in todoTotals.byKind"
                      :key="x.kind"
                      class="mr-3 whitespace-nowrap text-[12.5px] font-semibold text-ink-2"
                    >{{ x.kind }} {{ x.count }} 笔 · {{ money(x.amount) }}</span>
                  </td>
                  <td class="num">
                    {{ money(todoTotals.total) }}
                  </td>
                  <td colspan="4" />
                </tr>
              </template>
            </ListPane>
          </div>
        </template>

        <!-- ② 应付排期表 -->
        <!-- ② 应付排期表: 2026-10-14 抽出 ApSchedule (取数自包含) -->
        <ApSchedule v-if="subTab === 1" />

        <!-- ③ 每月资金计划: 2026-10-14 抽出 ApFundPlan (同一份 todoAll 行集传入) -->
        <ApFundPlan
          v-if="subTab === 2"
          :rows="todoAll"
        />

        <!-- ④ 报销(只读一览): 2026-10-14 抽出 ApReimList (直读 REIMBURSEMENTS 自包含) -->
        <ApReimList v-if="subTab === 3" />
      </template>

      <!-- ═══ 主 Tab 2: 进项发票 (2026-11-01 抽出 ApInvoiceTab; invRows 留父经 props 传水保 tick 换水联动) ═══ -->
      <template v-else>
        <ApInvoiceTab :rows="invRows" />
      </template>
    </OptionalPageTabs>

    <!-- 标记付款结果 (2026-11-16 表单弹窗 Drawer 化: 说明可选 input 有输入 → sm; 汇总/前置/明细与提交链 1:1 K4) -->
    <Drawer
      v-if="markOpen"
      :open="true"
      size="sm"
      module="finance"
      :title="markFrom === 'bulk' ? '批量标记支付成功' : '标记付款结果'"
      :dirty="markDirty"
      :busy="markSaving"
      @close="markIds = []"
    >
      <div class="space-y-3">
        <OaModalCard tone="accent">
          <div class="flex items-start gap-2.5 text-[13.5px] leading-[1.8] text-ink">
            <AlertTriangle class="mt-[5px] h-[16px] w-[16px] shrink-0 text-warn" />
            <div>
              本次将标记 <b class="text-warn">{{ markPlan.ok.length }}</b> 笔、合计 <b class="text-warn">{{ money(markPlan.total) }}</b> 元为已付：
              <div
                v-for="g in markPlan.byKind"
                :key="g.kind"
                class="mt-0.5 text-[12.5px] text-ink-2"
              >
                · {{ g.kind }} {{ g.count }} 笔 {{ money(g.amount) }}
              </div>
              <div class="mt-1 text-[12.5px] leading-[1.7] text-ink-2">
                标记后金额与明细一律不变。
              </div>
            </div>
          </div>
        </OaModalCard>
        <div
          v-if="markPlan.bad.length"
          class="flex items-start gap-2.5 rounded-[10px] bg-panel-2 px-4 py-3 text-[13px] leading-[1.7] text-ink-2"
        >
          <AlertTriangle class="mt-[5px] h-[16px] w-[16px] shrink-0 text-ink-3" />
          <div>
            <b class="text-ink">另有 {{ markPlan.bad.length }} 笔不满足前置，本次不处理：</b>
            <div
              v-for="x in markPlan.bad"
              :key="x.row.id"
              class="mt-0.5 text-[12.5px]"
            >
              · {{ x.row.id }}（{{ x.row.kind }}）—— {{ x.why }}
            </div>
          </div>
        </div>
        <OaModalCard v-if="markSingleReim">
          <!-- 前置键值明细 8 项(SRC :591): 原站在这步把明细摊开, 财务对着明细标结果而不是盲标 -->
          <KvGrid :sections="[{ items: markSingleKv }]" />
          <div class="mt-3 flex items-center gap-2">
            <code class="flex-1 rounded-[6px] bg-panel-2 px-[10px] py-2 font-mono text-[13px] font-semibold text-ink">{{ markSingleReim.payNote }}</code>
            <button
              class="btn sm shrink-0"
              type="button"
              @click="copyPayNote(markSingleReim.payNote)"
            >
              复制备注
            </button>
          </div>
        </OaModalCard>
        <OaModalCard>
          <OaFormField
            label="说明（可选）"
            :error="markErr"
          >
            <input
              v-model="markNote"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
        </OaModalCard>
      </div>
      <template
        v-if="markErr"
        #footer-hint
      >
        <span class="text-down">{{ markErr }}</span>
      </template>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="markIds = []"
          >
            <X class="h-[15px] w-[15px]" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="markSaving"
            @click="confirmMark"
          >
            <Check class="h-[15px] w-[15px]" /> 确认 {{ markPlan.ok.length }} 笔已付
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 付款待办行详情抽屉 -->
    <ApPayDetailDrawer
      :row="detailRow"
      @close="detailRow = null"
      @mark="markFromDetail"
    />
  </div>
</template>
