<script setup lang="ts">
// 客户合同 — 对照 docs/shots/ref-contracts*.png (2026-09-22 原站实测)
// 双页签: 合同台账 / 要盯的·N; 明细抽屉(键值+收款节点+电子合同) + 新建/编辑弹窗。
// 状态由日期算不给手改; 已回款/已开票从应收台账按挂项目现算; 要盯的三类现算 —— 规则层在 @/biz/contracts。
// 写走 /api/contracts/save (整单覆盖, 两轨同文案校验); 读已接 GET /api/contracts(customers 域开关)。
// 四轮走查定案 25/26 (2026-11-16): 台账/要盯的换 ListPane; 明细键值区换 KvGrid 分节;
// 动作宿主改签级 #tab-actions (页面模板统一线刀6: 签内 ToolRow 退役)。
import { computed, ref, shallowRef, watch } from 'vue'
import { Download, FileText, Plus } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import ContractModal from '@/components/ContractModal.vue'
import AttachBox from '@/components/AttachBox.vue'
import Drawer from '@/components/Drawer.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import ListPane from '@/components/ListPane.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PageTabs from '@/components/PageTabs.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import {
  CONTRACT_ACTIVE,
  CONTRACT_KIND_BADGE,
  CONTRACT_STATUS_BADGE,
  CONTRACT_TERM_BADGE,
  WATCH_LEAD_DAYS,
  contractAlerts,
  contractMismatch,
  contractProgress,
  contractStatus,
  contractTermState,
  type ContractAlert,
  type ContractProgress,
  type ContractStatus,
  type ContractTermProgress,
} from '@/biz/contracts'
import {
  type Contract, contractCustomerLabel,
} from '@/data/contracts'
import {
  defaultContractTab, visibleContractTabs, type ContractTabKey,
} from '@/biz/contractTabs'
import {
  CONTRACT_TAB_ROWS, ensureContractTabBoot, refreshContractTab, refreshLoadedContractTabs,
} from '@/data/contractTabs'
import { RECEIVABLES } from '@/data/receivables'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'
import { daysBetween, money, todayText } from '@/utils/format'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F4): 页头新建 + 行内编辑 = contract.edit (POST /api/contracts/save 新增编辑合一);
// 明细/导出纯前端不闸, 弹窗内提交钮不重复闸。seed 树点 act:contract.edit 同名对齐。
const auth = useAuthStore()
const hasPoint = (p: string): boolean => auth.hasPoint(p)
const scopeTabs = computed(() => visibleContractTabs(hasPoint))
const scopeTab = ref<ContractTabKey | null>(defaultContractTab(hasPoint))
const activeContracts = computed<Contract[]>(() => (scopeTab.value ? CONTRACT_TAB_ROWS[scopeTab.value] : []))

const ready = ref(false)
// KeepAlive 露面真重拉 (按当前有权页签拉数，无 all 点不发 tab=all)
useKeepAliveRefresh(() => {
  const t = scopeTab.value
  if (!t) {
    ready.value = true
    return
  }
  void refreshContractTab(t).finally(() => {
    ready.value = true
  })
})

watch(scopeTabs, (list) => {
  const first = list[0]
  if (!first) {
    scopeTab.value = null
    return
  }
  if (!scopeTab.value || !list.some((t) => t.key === scopeTab.value)) {
    scopeTab.value = first.key
  }
})

watch(scopeTab, (next) => {
  page.value = 1
  wPage.value = 1
  if (next) void ensureContractTabBoot(next)
})

const tab = ref<'ledger' | 'watch'>('ledger')
// 页签换装 PageTabs (列表控件统一刀3批3: 页壳挂 page-bounded, bounded 穿收缩链; 词面照原按钮)
const TAB_DEFS = computed<{ key: 'ledger' | 'watch', label: string }[]>(() => [
  { key: 'ledger', label: '合同台账' },
  { key: 'watch', label: alerts.value.length ? `要盯的 · ${alerts.value.length}` : '要盯的' },
])
const ledgerKw = ref('')
const watchKw = ref('')

// —— 列表 (台账行与要盯的行启用表头合并排序筛选与交叉分面) ——
const ledgerCols: OaCol<LedgerRow>[] = [
  { key: 'no', title: '合同编号', filterType: 'text', filterValue: (r) => r.c.no, sortValue: (r) => r.c.no, tdClass: 'whitespace-nowrap font-mono text-[12.5px]' },
  { key: 'name', title: '合同名称', filterType: 'text', filterValue: (r) => r.c.name, sortValue: (r) => r.c.name },
  { key: 'amount', title: '合同额', num: true, filterType: 'num', filterValue: (r) => Number(r.c.amount), sortValue: (r) => Number(r.c.amount) },
  { key: 'got', title: '已回款', num: true, filterType: 'num', filterValue: (r) => r.prog.got, sortValue: (r) => r.prog.got },
  { key: 'term', title: '履约期', filterType: 'date', filterValue: (r) => r.c.to || r.c.from || '', sortValue: (r) => r.c.to || r.c.from || '', tdClass: 'whitespace-nowrap text-[12.5px]' },
  { key: 'st', title: '状态', type: 'badge', filterType: 'enum', text: (r) => r.st, tone: (r) => CONTRACT_STATUS_BADGE[r.st] },
  { key: 'op', title: '操作', width: 'w-[130px]', type: 'actions', acts: () => [
      { k: 'detail', t: '明细', icon: 'eye' },
      ...(auth.hasPoint(PT['contract.edit']) ? ([{ k: 'edit', t: '编辑', icon: 'pencil' }] as OaRowAct[])  : []),
    ] },
]

function onLedgerAct(r: LedgerRow, k: string): void {
  if (k === 'detail') detail.value = r.c
  else if (k === 'edit') openEdit(r.c)
}

const watchCols: OaCol<ContractAlert>[] = [
  { key: 'kind', title: '类别', width: 'w-[90px]', type: 'badge', filterType: 'enum', text: (a) => a.kind, tone: (a) => CONTRACT_KIND_BADGE[a.kind] },
  { key: 'name', title: '合同', filterType: 'text', filterValue: (a) => a.c.name, sortValue: (a) => a.c.name },
  { key: 'what', title: '什么情况', filterType: 'text', tdClass: 'text-[12.5px]' },
  { key: 'why', title: '不管会怎样', filterType: 'text', tdClass: 'text-[12.5px] text-ink-2' },
  { key: 'op', title: '操作', width: 'w-[90px]', type: 'actions', acts: () => [{ k: 'detail', t: '看合同', icon: 'eye' }] },
]

function onWatchAct(a: ContractAlert, k: string): void {
  if (k === 'detail') detail.value = a.c
}

/** 台账行 = 合同 + 现算形状 (状态 + per-term 收款执行), 模板不重复调规则层 */
interface LedgerRow { c: Contract, st: ContractStatus, prog: ContractProgress }

const ledgerBaseRows = computed<LedgerRow[]>(() => {
  const k = ledgerKw.value.trim()
  return activeContracts.value
    .filter((c) => !k || (c.no + c.name + contractCustomerLabel(c)).includes(k))
    .map((c) => ({ c, st: contractStatus(c), prog: contractProgress(c, RECEIVABLES) }))
})

const {
  colFilters: ledgerColFilters,
  sort: ledgerSort,
  filteredRows: ledgerFiltered,
  conflictCols: ledgerConflicts,
  facetLoader: ledgerFacetLoader,
  filterEpoch: ledgerEpoch,
  clearColFilters: clearLedgerColFilters,
} = useTableHeaderFilter(() => ledgerBaseRows.value, () => ledgerCols, {
  defaultCompare: (a, b) => b.c.at.localeCompare(a.c.at),
  topFilterKey: () => ledgerKw.value,
})

/** 要盯的: 规则层现算的全量告警 (合同 × 问题 展开行, 按 days 倒序) */
const alerts = computed(() => contractAlerts(activeContracts.value, RECEIVABLES))
const watchBaseRows = computed(() => {
  const k = watchKw.value.trim()
  return alerts.value.filter((a) => !k || (a.c.no + a.c.name).includes(k))
})
const {
  colFilters: watchColFilters,
  sort: watchSort,
  filteredRows: watchFiltered,
  conflictCols: watchConflicts,
  facetLoader: watchFacetLoader,
  filterEpoch: watchEpoch,
  clearColFilters: clearWatchColFilters,
} = useTableHeaderFilter(() => watchBaseRows.value, () => watchCols, {
  topFilterKey: () => watchKw.value,
})

const page = shallowRef(1)
const pageSize = shallowRef(20)
const wPage = shallowRef(1)
const wPageSize = shallowRef(20)

/** 回款百分比: 分母=条款合计 plan (不是合同额), 不封顶 —— 超收就显超 100 (SRC Contracts.vue:144-146) */
function pctOf(p: ContractProgress): number {
  return p.plan ? Math.round((p.got / p.plan) * 100) : 0
}

/** 台账上就把临期说出来, 不用点进详情算 (原站: 到期前 60 天看得见) */
function daysToExpiry(c: Contract): number | null {
  if (contractStatus(c) !== CONTRACT_ACTIVE || !c.to) return null
  const d = daysBetween(todayText(), c.to)
  return d <= WATCH_LEAD_DAYS ? d : null
}

// —— 明细抽屉 ——
const detail = ref<Contract | null>(null)
const detailProg = computed(() => (detail.value ? contractProgress(detail.value, RECEIVABLES) : null))
// 明细键值区 = KvGrid V2 分节 (四轮定案 26②): 基本信息 + 履约与签订 (含类型)
const detailSections = computed<KvSectionData[]>(() => {
  const c = detail.value
  if (!c) return []
  return [
    {
      title: '基本信息',
      items: [
        { k: '合同号', v: c.no },
        { k: '客户', v: contractCustomerLabel(c) },
        { k: '合同额', v: money(Number(c.amount)) },
        { k: '状态', v: contractStatus(c) },
      ],
    },
    {
      title: '履约与签订',
      items: [
        { k: '起止', v: `${c.from || '—'} ~ ${c.to || '—'}` },
        { k: '签订日', v: c.signedOn || '—' },
        { k: '类型', v: c.kind },
      ],
    },
  ]
})
// ──── 明细抽屉「收款节点」表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳 (max-h-full 自滚照原);
// 原无分页迁后带统一分页 (批2 详情子表先例); 合计行迁 foot 插槽 (v-if 有数据照原, 按全量现算不随翻页变);
// 原表无空态行, 迁后得壳标准空态词面 (批3 客户列表先例); 行集随 detail 换合同, 换单回第一页 ────
const termPage = shallowRef(1)
const termPageSize = shallowRef(20)
watch(detail, () => { termPage.value = 1 })
const termCols: OaCol<ContractTermProgress>[] = [
  { key: 'node', title: '节点', text: (t) => t.node || '—' },
  { key: 'due', title: '应收日', tdClass: 'whitespace-nowrap', text: (t) => t.due || '—' },
  { key: 'plan', title: '计划', num: true, text: (t) => money(t.plan) },
  { key: 'billed', title: '已开票', num: true, text: (t) => money(t.billed) },
  { key: 'got', title: '已回款', num: true, text: (t) => money(t.got) },
  { key: 'state', title: '状态', type: 'badge', text: (t) => contractTermState(t), tone: (t) => CONTRACT_TERM_BADGE[contractTermState(t)] },
]

// —— 新建/编辑弹窗 (公共组件 ContractModal, 客户详情「客户合同」卡同款复用) ——
const modalOpen = ref(false)
const editing = ref<Contract | null>(null)

function openNew(): void {
  editing.value = null
  modalOpen.value = true
}

function openEdit(c: Contract): void {
  editing.value = c
  modalOpen.value = true
}

/** 导出 CSV —— 严格跟随当前台账表头与顶栏共同生效的筛选结果, 尾注写进文件末行 */
function exportCsv(): void {
  const head = ['编号', '名称', '客户', '类型', '合同额', '已开票', '已回款', '起', '止', '状态']
  const body = ledgerFiltered.value.map(({ c, prog: p, st }) =>
    [c.no, c.name, contractCustomerLabel(c), c.kind, c.amount, p.billed, p.got, c.from || '', c.to || '', st])
  const all = [head, ...body, ['状态由日期算出，不是存的字段']] as unknown[][]
  downloadCsv('客户合同台账.csv', all.map((r) => r.map((v) => `"${String(v).replaceAll('"', '""')}"`).join(',')).join('\r\n'))
  toast('已导出 客户合同台账.csv')
}
function resetLedgerFilters(): void {
  ledgerKw.value = ''
  clearLedgerColFilters()
  page.value = 1
}

function resetWatchFilters(): void {
  watchKw.value = ''
  clearWatchColFilters()
  wPage.value = 1
}

useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (tab.value !== 'ledger') return []
  const items: TopbarActionItem[] = [
    { id: 'contract-export', label: '导出合同台账', icon: Download, onClick: exportCsv },
  ]
  if (auth.hasPoint(PT['contract.edit'])) {
    items.push({ id: 'contract-new', label: '新建合同', icon: Plus, primary: true, onClick: openNew })
  }
  return items
}))

useFilterRail(computed<FilterRailConfig>(() => {
  if (tab.value === 'ledger') {
    return {
      searchEnabled: true,
      search: ledgerKw.value,
      searchPlaceholder: '搜索合同号/名称/客户',
      onUpdateSearch: (v) => { ledgerKw.value = v; page.value = 1 },
      cols: ledgerCols,
      colFilters: ledgerColFilters.value,
      conflictCols: ledgerConflicts.value,
      facetLoader: ledgerFacetLoader,
      onUpdateColFilters: (next) => { ledgerColFilters.value = next; page.value = 1 },
      onClearAll: resetLedgerFilters,
    }
  }
  return {
    searchEnabled: true,
    search: watchKw.value,
    searchPlaceholder: '搜索合同号/名称',
    onUpdateSearch: (v) => { watchKw.value = v; wPage.value = 1 },
    cols: watchCols,
    colFilters: watchColFilters.value,
    conflictCols: watchConflicts.value,
    facetLoader: watchFacetLoader,
    onUpdateColFilters: (next) => { watchColFilters.value = next; wPage.value = 1 },
    onClearAll: resetWatchFilters,
  }
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="客户合同" />

    <div
      v-if="scopeTabs.length"
      class="mb-2 flex items-center gap-1.5"
    >
      <button
        v-for="t in scopeTabs"
        :key="t.key"
        type="button"
        class="btn btn-sm"
        :class="scopeTab === t.key ? 'primary' : ''"
        @click="scopeTab = t.key"
      >
        {{ t.label }}
      </button>
    </div>

    <PageTabs
      :tabs="TAB_DEFS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- ═══ 合同台账 ═══ -->
      <div
        v-if="tab === 'ledger'"
        class="flex min-h-0 flex-col"
      >
        <ListPane
          v-model:search="ledgerKw"
          v-model:col-filters="ledgerColFilters"
          v-model:sort="ledgerSort"
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          hide-top-bar
          search-enabled
          search-placeholder="搜索合同号/名称/客户"
          :cols="ledgerCols"
          :rows="ledgerFiltered"
          :facet-loader="ledgerFacetLoader"
          :conflict-cols="ledgerConflicts"
          :filter-epoch="ledgerEpoch"
          :row-key="(r: LedgerRow) => r.c.id"
          empty-text="暂无客户合同"
          @reset="resetLedgerFilters"
          @act="onLedgerAct"
        >
          <template #cell-name="{ row }">
            <div class="text-[13px] font-semibold text-ink">
              {{ row.c.name }}
            </div>
            <div class="mt-0.5 text-[11.5px] text-ink-3">
              {{ contractCustomerLabel(row.c) }} · {{ row.c.kind }} · {{ row.c.projectIds.length ? `挂 ${row.c.projectIds.length} 个项目` : '未挂项目' }}
            </div>
          </template>
          <template #cell-amount="{ row }">
            <div class="num font-semibold">
              {{ money(Number(row.c.amount)) }}
            </div>
            <div
              v-if="contractMismatch(row.c)"
              class="mt-0.5 text-[11px] text-down"
            >
              条款对不上
            </div>
          </template>
          <template #cell-got="{ row }">
            <div class="num">
              {{ money(row.prog.got) }}
            </div>
            <div class="mt-0.5 whitespace-nowrap text-[11px] text-ink-3">
              {{ pctOf(row.prog) }}% · 已开票 {{ money(row.prog.billed) }}
            </div>
          </template>
          <template #cell-term="{ row }">
            <div>{{ row.c.from || '—' }} ~ {{ row.c.to || '—' }}</div>
            <div
              v-if="daysToExpiry(row.c) !== null"
              class="mt-0.5"
            >
              <span class="badge warn">{{ daysToExpiry(row.c) }} 天后到期</span>
            </div>
          </template>
          <template #empty>
            <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
              <FileText class="h-5 w-5 text-accent" />
            </div>
            <div class="mt-2.5 text-[13px] font-semibold text-ink">
              还没有客户合同
            </div>
          </template>
        </ListPane>
      </div>

      <!-- ═══ 要盯的 ═══ -->
      <div
        v-else
        class="flex min-h-0 flex-col"
      >
        <ListPane
          v-model:search="watchKw"
          v-model:col-filters="watchColFilters"
          v-model:sort="watchSort"
          v-model:page="wPage"
          v-model:page-size="wPageSize"
          header-filter
          hide-top-bar
          search-enabled
          search-placeholder="搜索合同号/名称"
          :cols="watchCols"
          :rows="watchFiltered"
          :facet-loader="watchFacetLoader"
          :conflict-cols="watchConflicts"
          :filter-epoch="watchEpoch"
          empty-text="没有要盯的合同"
          @reset="resetWatchFilters"
          @act="onWatchAct"
        >
          <template #cell-name="{ row }">
            <div class="text-[13px] font-semibold text-ink">
              {{ row.c.name }}
            </div>
            <div class="mt-0.5 text-[11.5px] text-ink-3">
              {{ row.c.no }} · {{ contractCustomerLabel(row.c) }}
            </div>
          </template>
        </ListPane>
      </div>
    </PageTabs>

    <!-- ═══ 明细抽屉 (壳收编通用 Drawer, Z3): 宽 720 / z-50 缺省 / 内容区自滚保真 (max-h-full 内滚, header 定住) -->
    <Drawer
      v-if="detail && detailProg"
      :open="true"
      :title="detail.name || detail.no"
      size="md"
      @close="detail = null"
    >
      <template #subtitle>
        {{ contractCustomerLabel(detail) }}
      </template>

      <div>
        <!-- 键值区 = KvGrid V2 分节 (四轮定案 26②), 旧手写 kv 行已撤 -->
        <KvGrid :sections="detailSections" />

        <!-- mismatch 警示在键值区正下方: 按哪个数收款说不清, 开票金额也就没有依据 (SRC Contracts.vue:197-200) -->
        <div
          v-if="detailProg.mismatch"
          class="mt-4 rounded-[9px] bg-warn-soft px-3.5 py-2.5 text-[11.5px] leading-[1.6] text-warn"
        >
          条款合计 {{ money(detailProg.plan) }} ≠ 合同额 {{ money(Number(detail.amount)) }}。
        </div>

        <div class="mb-2 mt-6 text-[13px] font-bold text-ink">
          收款节点
        </div>
        <OaTable
          v-model:page="termPage"
          v-model:page-size="termPageSize"
          :cap="false"
          :cols="termCols"
          :rows="detailProg.terms"
          :row-key="(t: ContractTermProgress) => t.k || t.node"
          empty-text="这份合同没有收款节点"
        >
          <template #foot>
            <tr v-if="detailProg.terms.length">
              <td class="font-bold">
                合计
              </td>
              <td />
              <td class="num font-bold">
                {{ money(detailProg.plan) }}
              </td>
              <td class="num font-bold">
                {{ money(detailProg.billed) }}
              </td>
              <td class="num font-bold">
                {{ money(detailProg.got) }}
              </td>
              <td />
            </tr>
          </template>
        </OaTable>

        <div class="mb-2 mt-6 text-[13px] font-bold text-ink">
          电子合同
        </div>
        <AttachBox
          :model-value="detail.files || []"
          readonly
        />
      </div>
    </Drawer>

    <!-- ═══ 新建/编辑弹窗 ═══ -->
    <ContractModal
      :open="modalOpen"
      :editing="editing"
      @close="modalOpen = false"
      @saved="modalOpen = false; void refreshLoadedContractTabs()"
    />
  </div>
</template>
