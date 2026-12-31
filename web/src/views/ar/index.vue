<script setup lang="ts">
// 收款管理 AR — 对照 docs/dom/ar.md 与 ref-ar*.png
// 顶层双页签: 收款台账(整理中→已录入→已回款, 确认收款不可撤回) / 销项发票(明细+汇总透视+客户名称映射)
// 开票一次写三张表: 发票台账 + 应收(已录入,回款日空) + 项目状态(仅停在「已对账」才推「已开票」); 确认收款推 已开票→已收款
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { AlertTriangle, Check, Paperclip, Plus, Upload, Wallet } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import Tabs from '@/components/Tabs.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol } from '@/components/OaTable.vue'
import ArManualModal from '@/components/ArManualModal.vue'
import ArInvoiceModal from '@/components/ArInvoiceModal.vue'
import ArConfirmModal from '@/components/ArConfirmModal.vue'
import ArBatchConfirmModal from '@/components/ArBatchConfirmModal.vue'
import ArDunModal from '@/components/ArDunModal.vue'
import ArDoneModal from '@/components/ArDoneModal.vue'
import ArSettleFileModal from '@/components/ArSettleFileModal.vue'
import InvoiceSummaryPanel from '@/components/InvoiceSummaryPanel.vue'
import CustMapPanel from '@/components/CustMapPanel.vue'
import ArInvoiceListPanel from '@/components/ArInvoiceListPanel.vue'
import ArInvoiceDetailDrawer from '@/components/ArInvoiceDetailDrawer.vue'
import ArInvoiceCorrectModal from '@/components/ArInvoiceCorrectModal.vue'
import ArInvoiceLinkModal from '@/components/ArInvoiceLinkModal.vue'
import { PROJECTS } from '@/data/projects'
import {
  RECEIVABLES,
  arNoDue,
  arOverdueRows,
  type Receivable,
} from '@/data/receivables'
import {
  INVOICES,
  ensureArsBoot,
  outputInvoiceStats,
  type Invoice,
} from '@/data/invoices'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { AR_STATES } from '@/biz/state-texts.gen';
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F3): 逐钮对 writeAcl —— 手动录入/录入完成/客户结算单=ar.entry、开票=ar.invoice、
// 确认收款=ar.receipt、催收=dunning、客户名称映射=custmap-add/update=ar.entry; seed 树点同名对齐
// (act:ar.entry/ar.invoice/ar.receipt/act:dunning)。行内「发票」下载纯前端不闸。
const auth = useAuthStore()

const tick = ref(0)
function bump(): void { tick.value += 1 }

// 发票详情/更正/关联结算 (ticket 04): 详情按 id/票号回查最新行, 保存/更正/补关联后原地重读
const detailOpen = ref(false)
const detailKey = ref('')
const detailInv = computed(() => INVOICES.find((v) => (v.id && v.id === detailKey.value) || v.no === detailKey.value) ?? null)
const correctOpen = ref(false)
const correctInv = ref<Invoice | null>(null)
const linkOpen = ref(false)
const linkInv = ref<Invoice | null>(null)
function openDetail(inv: Invoice): void {
  detailKey.value = inv.id ?? inv.no
  detailOpen.value = true
}
function onLaunched(inv: Invoice): void {
  bump()
  openDetail(inv)
}
function openCorrect(inv: Invoice): void {
  correctInv.value = inv
  correctOpen.value = true
}
function openLink(inv: Invoice): void {
  linkInv.value = inv
  linkOpen.value = true
}
function refreshDetail(inv: Invoice): void {
  bump()
  detailKey.value = inv.id ?? inv.no
  detailOpen.value = true
  correctInv.value = inv
  linkInv.value = inv
}
function onUnlinked(inv: Invoice): void {
  bump()
  detailKey.value = inv.id ?? inv.no
  detailOpen.value = true
}

const TABS = [
  { key: 'ledger', label: '收款台账' },
  { key: 'invoices', label: '销项发票' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = shallowRef<TabKey>('ledger')

const route = useRoute()
const router = useRouter()
/** 深链 ?tab=invoices&doc=<发票 id/票号>: 切销项发票页签并直开详情抽屉 (异常中心回款差异跳转) */
function consumeQuery(): void {
  if (route.name !== 'ar') return
  const q = route.query
  const doc = typeof q.doc === 'string' ? q.doc.trim() : ''
  if (q.tab === 'invoices' || doc) tab.value = 'invoices'
  if (doc) {
    detailKey.value = doc
    void ensureArsBoot().then(() => {
      bump()
      detailOpen.value = true
    })
  }
  if (q.tab || doc) void router.replace({ path: '/ar', query: {} })
}
onMounted(consumeQuery)
useSelfQueryWatch('ar', () => [route.query.tab, route.query.doc], () => consumeQuery())

function custName(r: { customerShort?: string }): string {
  return r.customerShort || '—' // B5 Q-C: 吃应收行内简称 (服务端解析), 禁拉客户主档拼
}
function projLabel(id: string): string {
  return PROJECTS.find((p) => p.id === id)?.name ?? id
}
function arStateDot(state: string): string {
  if (state === AR_STATES.paid) return 'bg-up'
  if (state === AR_STATES.entered) return 'bg-down'
  return 'bg-ink-3'
}

// —— 收款台账: 动态警示 ——
const noDueIds = computed(() => {
  void tick.value
  return RECEIVABLES.filter((r) => arNoDue(r)).map((r) => r.id)
})
const overdueRows = computed(() => {
  void tick.value
  return arOverdueRows()
})
// 超期行 id 集 (行内标红判定): 模板里每行 some 线性扫, 收成 Set 查 O(1)
const overdueIdSet = computed(() => new Set(overdueRows.value.map((o) => o.r.id)))

// —— 收款台账: 极简顶栏全局搜索 + 快捷状态开关 + 表头合并排序筛选 ——
const kw = ref('')
const STATE_ORDER = ['整理中', '已录入', '已回款']

const baseArRows = computed(() => {
  void tick.value
  const q = kw.value.trim()
  if (!q) return [...RECEIVABLES]
  return RECEIVABLES.filter((r) =>
    r.id.includes(q.toUpperCase()) || custName(r).includes(q) || projLabel(r.proj).includes(q) || r.invoice.includes(q))
})

/** 收款推进方式两行: 静态口径说明, 无数据源 (对照 sync-ref-ar-bottom) */
const AR_MODES = [
  { tag: '当前', name: '财务手动确认', desc: '财务查询银行流水确认到账后手动确认收款， 更新记录状态并推进项目「已开票 → 已收款」。' },
  { tag: '规划中', name: '银行流水自动对账', desc: '流水拉取后按金额 / 客户自动匹配收款记录， 匹配成功自动推进；失败告警转人工确认。' },
]

/** 收款台账 8 列表 (ADR 0018 表头合并排序筛选): 操作列「发票/客户结算单」走 cell-op 槽并显式关闭筛选/排序 */
const arCols: OaCol<Receivable>[] = [
  { key: 'id', title: '收款单号', width: 'w-[100px]', filterType: 'text', tdClass: 'font-mono font-bold text-ink' },
  { key: 'cust', title: '客户', width: 'w-[130px]', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2', text: (r) => custName(r), filterValue: (r) => r.customerShort || '' },
  { key: 'proj', title: '关联项目', width: 'w-[100px]', filterType: 'enum', text: (r) => projLabel(r.proj), filterValue: (r) => (r.proj ? projLabel(r.proj) : '') },
  { key: 'invoice', title: '关联发票', width: 'w-[130px]', filterType: 'text', tdClass: 'font-mono text-[12px] leading-[1.5] text-ink-2', text: (r) => r.invoice || '—', filterValue: (r) => r.invoice || '' },
  { key: 'amount', title: '金额（元）', width: 'w-[88px]', num: true, strong: true, filterType: 'num', text: (r) => money(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'due', title: '约定回款日', width: 'w-[84px]', filterType: 'date', tdClass: 'whitespace-nowrap text-ink-2', filterValue: (r) => r.due || '', sortValue: (r) => r.due || '' },
  { key: 'state', title: '状态', width: 'w-[76px]', filterType: 'enum', sortValue: (r) => STATE_ORDER.indexOf(r.state) },
  { key: 'op', title: '操作', width: 'w-[200px]', filterable: false, sortable: false, tdClass: 'text-right' },
]

const {
  colFilters: arColFilters,
  sort: arSort,
  filteredRows: arRows,
  conflictCols: arConflictCols,
  facetLoader: arFacetLoader,
  filterEpoch: arFilterEpoch,
  clearColFilters: clearArColFilters,
} = useTableHeaderFilter(() => baseArRows.value, () => arCols, {
  topFilterKey: () => [kw.value, tick.value],
})

const arPage = shallowRef(1)
const arPageSize = shallowRef(20)

function clearFilters(): void {
  kw.value = ''
  clearArColFilters()
}

/** 行尾「发票」直接下载关联发票 (mock, 无弹窗) */
function downloadInvoice(r: Receivable): void {
  toast(`发票已下载: ${r.invoice}`)
}

// —— 弹窗开关/行载体 (表单与校验已抽到 Ar*Modal 六组件, A4 巨页拆分) ——
const manualOpen = ref(false)
const launchOpen = ref(false)
const batchOpen = ref(false)
const cfRow = ref<Receivable | null>(null)
function openConfirm(r: Receivable): void { cfRow.value = r }
const dnRow = ref<Receivable | null>(null)
function openDun(r: Receivable): void { dnRow.value = r }
const fiRow = ref<Receivable | null>(null)
function openFinish(r: Receivable): void { fiRow.value = r }
const upRow = ref<Receivable | null>(null)
function openUpload(r: Receivable): void { upRow.value = r }


// —— 销项发票: 子页签 + 统计卡 ——
const sub = ref(0)
const SUB_TABS = ['发票明细', '开票汇总表', '客户名称映射']
const invStats = computed(() => {
  void tick.value
  return outputInvoiceStats()
})

// —— 子页签②/③: 开票汇总表与客户名称映射均抽成共用组件 (F95, 与 /invoices 同源) ——
// 组件自带弹窗与「新增映射」入口, 卡片头的按钮通过 ref 调用其 openAdd()
const custMapRef = ref<InstanceType<typeof CustMapPanel> | null>(null)

// API 轨兜一次换水(模块自挂那次若因未登录失败, 这里重试); mock 轨 ensureArsBoot 是 Promise.resolve, 行为不变
// 警示条重试同路 (L23)
function reloadAr(): void {
  void ensureArsBoot().then(() => bump())
}
// KeepAlive 刀1: 重拉挪 activated(每次露面重算 tick+滚动随签存/恢复), 首启不双请求
useKeepAliveRefresh(reloadAr)

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const canEntry = auth.hasPoint(PT['ar.entry'])
  if (tab.value === 'ledger') {
    const items: TopbarActionItem[] = []
    if (canEntry) {
      items.push({ id: 'ar-manual', label: 'AR 手动录入', icon: Plus, onClick: () => { manualOpen.value = true } })
    }
    if (auth.hasPoint(PT['ar.receipt'])) {
      items.push({ id: 'ar-batch', label: '批量确认收款', icon: Check, onClick: () => { batchOpen.value = true } })
    }
    if (auth.hasPoint(PT['ar.invoice'])) {
      items.push({ id: 'ar-invoice', label: '开票并生成待收款', icon: Wallet, primary: true, onClick: () => { launchOpen.value = true } })
    }
    return items
  }
  if (sub.value === 2 && canEntry) {
    return [{ id: 'ar-add-map', label: '新增映射', icon: Plus, primary: true, onClick: () => custMapRef.value?.openAdd() }]
  }
  return []
}))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => TABS.map((t) => ({
  name: `ar:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))

useFilterRail(computed(() => {
  if (tab.value !== 'ledger') return null
  const cur = arColFilters.value.state?.values ?? []
  const activeScope = cur.length === 1 ? cur[0]! : ''
  return {
    scopes: [
      { key: '', label: '全部状态', shortLabel: '全部' },
      ...STATE_ORDER.map((s) => ({ key: s, label: s, shortLabel: s })),
    ],
    activeScope,
    onSelectScope: (s: string) => {
      const next = { ...arColFilters.value }
      if (!s) delete next.state
      else next.state = { values: [s] }
      arColFilters.value = next
    },
    searchEnabled: true,
    search: kw.value,
    searchPlaceholder: '搜索收款单号 / 客户 / 项目 / 发票…',
    onUpdateSearch: (v: string) => { kw.value = v },
    cols: arCols,
    priorityCols: ['state', 'cust', 'proj', 'due', 'amount', 'invoice', 'id'],
    colFilters: arColFilters.value,
    conflictCols: arConflictCols.value,
    facetLoader: arFacetLoader,
    onUpdateColFilters: (next) => { arColFilters.value = next },
    onClearAll: clearFilters,
  }
}))
</script>

<template>
  <!-- 刀3批4 视口帽: 页根 page-bounded 收缩链, 台账卡 flex-1 内滚, 上方警示/筛选钉住 -->
  <div class="page-bounded">
    <!-- 页头在上 (2026-11-05 修序): 标题固定不随签换字, 页签挪标题下方与全站骨架对齐 -->
    <PageHeader title="收款管理 AR" />

    <DataLoadBanner
      tag="ar"
      :retry="reloadAr"
    />

    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- ============ 页签一: 收款台账 ============ -->
      <template v-if="tab === 'ledger'">
        <div
          v-if="noDueIds.length"
          class="flex items-start gap-2.5 rounded-[10px] border border-warn/30 bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-warn"
        >
          <AlertTriangle class="mt-[3px] h-[15px] w-[15px] shrink-0" />
          <span>有 <b>{{ noDueIds.length }} 笔应收没有约定回款日</b>（{{ noDueIds.join('、') }}）。谈定账期后用「<b>录入完成</b>」补上。</span>
        </div>
        <div
          v-if="overdueRows.length"
          class="flex items-start gap-2.5 rounded-[10px] border border-warn/30 bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-warn"
        >
          <AlertTriangle class="mt-[3px] h-[15px] w-[15px] shrink-0" />
          <span>有 <b>{{ overdueRows.length }} 笔应收已超过约定回款日</b>，列表中标红。</span>
        </div>

        <div class="flex min-h-0 flex-col">
          <ListPane
            v-model:search="kw"
            v-model:col-filters="arColFilters"
            v-model:sort="arSort"
            v-model:page="arPage"
            v-model:page-size="arPageSize"
            header-filter
            hide-top-bar
            :cols="arCols"
            :rows="arRows"
            :facet-loader="arFacetLoader"
            :conflict-cols="arConflictCols"
            :filter-epoch="arFilterEpoch"
            :row-key="(r: Receivable) => r.id"
            empty-text="没有匹配的收款记录"
            @reset="clearFilters"
          >
            <template #cell-proj="{ row }">
              <!-- 名称不做单独链接: 行无独立详情目标, 纯文本列 (样式漏网清剿刀A rowclick-policy) -->
              <span class="text-ink-2">{{ projLabel(row.proj) }}</span>
            </template>
            <template #cell-due="{ row }">
              <span
                v-if="row.due"
                :class="overdueIdSet.has(row.id) ? 'font-semibold text-down' : ''"
              >{{ row.due }}</span>
              <span
                v-else
                class="text-ink-3"
              >—</span>
            </template>
            <template #cell-state="{ row }">
              <span
                class="inline-flex items-center gap-1.5 whitespace-nowrap text-[12.5px] font-semibold"
                :class="row.state === AR_STATES.paid ? 'text-up' : row.state === AR_STATES.entered ? 'text-down' : 'text-ink-3'"
              >
                <span
                  class="h-[7px] w-[7px] rounded-full"
                  :class="arStateDot(row.state)"
                />{{ row.state }}
              </span>
            </template>
            <template #cell-op="{ row }">
              <div class="flex flex-wrap items-center justify-end gap-x-2 gap-y-1">
                <button
                  v-if="row.invoice"
                  class="text-[12.5px] font-semibold text-accent hover:underline"
                  @click="downloadInvoice(row)"
                >
                  发票
                </button>
                <button
                  v-if="auth.hasPoint(PT['ar.entry'])"
                  class="inline-flex items-center gap-1 text-[12.5px] font-semibold text-ink-2 hover:text-accent"
                  @click="openUpload(row)"
                >
                  <Paperclip class="h-[13px] w-[13px]" />客户结算单
                </button>
                <template v-if="row.state === AR_STATES.pending">
                  <button
                    v-if="auth.hasPoint(PT['ar.entry'])"
                    class="btn blue sm"
                    @click="openFinish(row)"
                  >
                    录入完成
                  </button>
                  <button
                    v-if="auth.hasPoint(PT['dunning'])"
                    class="btn blue sm"
                    @click="openDun(row)"
                  >
                    催收
                  </button>
                </template>
                <template v-else-if="row.state === AR_STATES.entered">
                  <button
                    v-if="auth.hasPoint(PT['ar.receipt'])"
                    class="btn sm primary"
                    @click="openConfirm(row)"
                  >
                    确认收款
                  </button>
                  <button
                    v-if="auth.hasPoint(PT['dunning'])"
                    class="btn blue sm"
                    @click="openDun(row)"
                  >
                    催收
                  </button>
                </template>
              </div>
            </template>
          </ListPane>
        </div>

        <div class="grid flex-none items-start gap-4 lg:grid-cols-5">
          <div class="card flex min-h-0 flex-col lg:col-span-3">
            <div class="px-[18px] pt-4">
              <div class="text-[13.5px] font-bold text-ink">
                收款推进方式
              </div>
            </div>
            <div class="px-[18px] pb-4 pt-3">
              <div
                v-for="(m, i) in AR_MODES"
                :key="m.tag"
                :class="i ? 'mt-4' : ''"
              >
                <div class="flex items-center gap-2.5">
                  <span
                    class="badge plain"
                    :class="m.tag === '当前' ? 'teal' : ''"
                  >{{ m.tag }}</span>
                  <span class="text-[13px] font-bold text-ink">{{ m.name }}</span>
                </div>
                <div class="mt-2 text-[12.5px] leading-[1.7] text-ink-2">
                  {{ m.desc }}
                </div>
              </div>
            </div>
          </div>

          <div class="card flex min-h-0 flex-col lg:col-span-2">
            <div class="px-[18px] pt-4 text-[13.5px] font-bold text-ink">
              催收记录
            </div>
            <div class="px-[18px] pt-1">
              <div
                v-for="o in overdueRows"
                :key="o.r.id"
                class="flex items-start justify-between gap-3 py-3"
              >
                <div class="min-w-0">
                  <div class="truncate text-[13px] font-bold text-ink">
                    {{ custName(o.r) }}
                  </div>
                  <div class="mt-1 text-[12.5px] text-ink-2">
                    {{ o.r.id }} · 超期 {{ o.days }} 天 · {{ money(o.r.amount) }}
                  </div>
                </div>
                <span class="badge plain down shrink-0">已催 {{ o.r.dunning }} 次</span>
              </div>
              <div
                v-if="!overdueRows.length"
                class="py-6 text-center text-[13px] text-ink-3"
              >
                当前没有超期应收
              </div>
            </div>
          </div>
        </div>
      </template>

      <!-- ============ 页签二: 销项发票 ============ -->
      <template v-else>
        <div class="grid grid-cols-2 gap-4 lg:grid-cols-4">
          <div class="rounded-[10px] border border-line bg-panel p-5">
            <span class="inline-flex h-9 w-9 items-center justify-center rounded-[9px] bg-info-soft text-accent"><Upload class="h-[17px] w-[17px]" /></span>
            <div class="mt-3 text-[12.5px] text-ink-3">
              销项发票
            </div>
            <div class="mt-1 text-[22px] font-bold text-ink">
              {{ invStats.count }} 张
            </div>
            <div class="mt-1 text-[12px] text-ink-3">
              {{ money(invStats.total) }} 元
            </div>
          </div>
          <div class="rounded-[10px] border border-line bg-panel p-5">
            <span class="inline-flex h-9 w-9 items-center justify-center rounded-[9px] bg-warn-soft text-warn"><AlertTriangle class="h-[17px] w-[17px]" /></span>
            <div class="mt-3 text-[12.5px] text-ink-3">
              红冲
            </div>
            <div class="mt-1 text-[22px] font-bold text-ink">
              {{ invStats.redCount }} 张
            </div>
          </div>
        </div>

        <div class="mt-5">
          <Tabs
            v-model="sub"
            :tabs="SUB_TABS"
          />
        </div>

        <!-- 子页签①: 发票明细 (抽出 ArInvoiceListPanel; 包一层 v-show 保切签状态: 切签不销毁, 保搜索词/页码/排序状态) -->
        <div v-show="sub === 0">
          <ArInvoiceListPanel
            :tick="tick"
            @detail="openDetail"
          />
        </div>

        <!-- 子页签②: 开票汇总表（与 /invoices 共用 InvoiceSummaryPanel） -->
        <InvoiceSummaryPanel v-if="sub === 1" />

        <!-- 子页签③: 客户名称映射（与 /invoices 共用 CustMapPanel） -->
        <div
          v-else
          class="card flex min-h-0 flex-col mt-4"
        >
          <div class="flex items-start justify-between gap-4 px-[18px] pb-3 pt-4">
            <div class="min-w-0">
              <div class="text-[13.5px] font-bold text-ink">
                客户名称映射
              </div>
              <div class="mt-0.5 max-w-[70ch] text-[12px] leading-[1.7] text-ink-3">
                PDF 购方全称 → 汇总名（关联客户主档）
              </div>
            </div>
            <button
              v-if="auth.hasPoint(PT['ar.entry']) && !hasTopbarActions"
              class="btn primary shrink-0"
              @click="custMapRef?.openAdd()"
            >
              <Plus class="h-[14px] w-[14px]" /> 新增映射
            </button>
          </div>
          <CustMapPanel ref="custMapRef" />
        </div>
      </template>
    </OptionalPageTabs>

    <!-- ============ 弹窗们 ============ -->
    <!-- ============ 弹窗们 ============ -->
    <ArManualModal
      v-model:open="manualOpen"
      @done="bump"
    />
    <ArInvoiceModal
      v-model:open="launchOpen"
      @done="onLaunched"
    />
    <ArConfirmModal
      v-if="cfRow"
      :row="cfRow"
      @close="cfRow = null"
      @done="bump"
    />
    <ArBatchConfirmModal
      v-model:open="batchOpen"
      @done="bump"
    />
    <ArDunModal
      v-if="dnRow"
      :row="dnRow"
      @close="dnRow = null"
      @done="bump"
    />
    <ArDoneModal
      v-if="fiRow"
      :row="fiRow"
      @close="fiRow = null"
      @done="bump"
    />
    <ArSettleFileModal
      v-if="upRow"
      :row="upRow"
      @close="upRow = null"
      @done="bump"
    />
    <ArInvoiceDetailDrawer
      v-model:open="detailOpen"
      :invoice="detailInv"
      :can-edit="auth.hasPoint(PT['ar.invoice'])"
      :can-explain="auth.hasPoint(PT['reconcile.explain'])"
      :can-confirm="auth.hasPoint(PT['reconcile.confirm'])"
      @correct="openCorrect"
      @link="openLink"
      @unlinked="onUnlinked"
    />
    <ArInvoiceCorrectModal
      v-if="correctInv"
      v-model:open="correctOpen"
      :invoice="correctInv"
      @done="refreshDetail"
    />
    <ArInvoiceLinkModal
      v-if="linkInv"
      v-model:open="linkOpen"
      :invoice="linkInv"
      @done="refreshDetail"
    />
  </div>
</template>
