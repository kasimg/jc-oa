<script setup lang="ts">
// 客户管理列表 — 对照 docs/shots/sync/sync-ref-customers-list.png 与 docs/dom/customers.md
// 关联项目/累计应收两列从 PROJECTS + RECEIVABLES 现算(原站行内汇总字段恒 0)
// 接线后(D-cust): 直接遍历 reactive 的 CUSTOMERS, 不再 copy 一份 ref(数组原地换水即驱动渲染)
// 0924-01: 「对接人」「联系电话」两列换「商务负责人」; 开票信息条数按「空条不算」(与详情页同口径)
// UI6 (2026-10-15, 问题汇总 :56/:60): 名称列限宽接 EllipsisText (UI2 同款, 宽度让给行业标签列),
// 行业 chips 一行省略+悬浮全量; 商务负责人列隐藏 (bizText 保留=搜索仍按它过滤)
import { computed, ref, shallowRef } from 'vue'
import { Plus } from 'lucide-vue-next'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import CustomerDrawer from '@/components/CustomerDrawer.vue'
import EllipsisText from '@/components/EllipsisText.vue'
import MasterDeleteModal from '@/components/MasterDeleteModal.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import {
  CUSTOMERS,
  compactInvoices,
  ensureCustomersBoot,
  refreshCustomers,
  type Customer,
} from '@/data/customers';
import { applyMasterDelete } from '@/data/masterDelete';
import { CUSTOMER_STATES } from '@/biz/state-texts.gen';
import { custBizOwners } from '@/biz/people'
import { PROJECTS } from '@/data/projects'
import { customerAr } from '@/data/receivables'
import { custShortText, intFmt as money } from '@/utils/format'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore() // P2 按钮闸: 新增/编辑同走 /customer/save = customer.edit
const router = useRouter()

/** 整行进详情 (名称列链接退役): 列表页唯一详情入口 */
function goDetail(c: Customer): void {
  void router.push(`/customer/${c.id}`)
}

// —— 极简顶栏全局搜索与表头合并排序筛选 (ADR 0018) ——
const keyword = ref('')

/** 商务负责人拼成一句: 列表搜索用 (0924-01, 客户可配多位) */
function bizText(c: Customer): string {
  return custBizOwners(c).join('、')
}

const baseList = computed(() => {
  const q = keyword.value.trim()
  if (!q) return [...CUSTOMERS]
  return CUSTOMERS.filter((c) => c.name.includes(q) || c.short.includes(q) || c.code.includes(q) || bizText(c).includes(q))
})

const page = shallowRef(1)
const pageSize = shallowRef(20)

function projCount(c: Customer): number {
  return PROJECTS.filter((p) => p.customer === c.id).length
}

/** 行级删除申请锁灰/悬停原因 (空串 = 可申请; 审核中优先于前置状态, 与详情页三态同口径) */
function delBlocked(c: Customer): string {
  if (c.deletePending) return '删除审核中'
  return c.status === CUSTOMER_STATES.disabled ? '' : '客户须先停用才能申请删除'
}

const custCols: OaCol<Customer>[] = [
  { key: 'code', title: '客户代号', filterType: 'text', strong: true, tdClass: 'whitespace-nowrap' },
  {
    key: 'name',
    title: '客户名称',
    filterType: 'text',
    filterValue: (c) => custShortText(c.short, c.name),
    sortValue: (c) => c.name,
    tdClass: 'max-w-[264px]',
  },
  {
    key: 'industry',
    title: '行业',
    filterType: 'multi',
    text: (c) => c.industry.join('、'),
    filterValues: (c) => c.industry,
    tdClass: 'max-w-[240px]',
  },
  {
    key: 'invoices',
    title: '开票信息',
    num: true,
    filterType: 'num',
    filterValue: (c) => compactInvoices(c.invoices).length,
    sortValue: (c) => compactInvoices(c.invoices).length,
    text: (c) => `${compactInvoices(c.invoices).length} 条`,
  },
  {
    key: 'projects',
    title: '关联项目',
    num: true,
    filterType: 'num',
    filterValue: projCount,
    sortValue: projCount,
    text: (c) => String(projCount(c)),
  },
  {
    key: 'ar',
    title: '累计应收',
    num: true,
    filterType: 'num',
    filterValue: (c) => customerAr(c.id),
    sortValue: (c) => customerAr(c.id),
    text: (c) => money(customerAr(c.id)),
  },
  { key: 'status', title: '状态', filterType: 'enum', filterValue: (c) => c.status },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (c) => (auth.hasPoint(PT['customer.delete'])
      ? [{
          k: 'delete',
          t: '申请删除',
          icon: 'trash',
          danger: true,
          disabled: delBlocked(c) !== '',
          title: delBlocked(c) || undefined,
        }]
      : []),
  },
]

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseList.value, () => custCols, {
  topFilterKey: () => keyword.value,
})

const hasFilterRail = useFilterRail(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索客户名称 / 简称 / 代号 / 商务负责人…',
  onUpdateSearch: (val: string) => { keyword.value = val; page.value = 1 },
  cols: custCols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  priorityCols: ['status', 'industry', 'name'],
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: () => {
    keyword.value = ''
    clearColFilters()
    page.value = 1
  },
}))

useTopbarActions(() => {
  const items: TopbarActionItem[] = []
  if (auth.hasPoint(PT['customer.edit'])) {
    items.push({ id: 'customer-new', label: '新增客户', icon: Plus, primary: true, onClick: openNew })
  }
  return items
})

// —— 新增/编辑抽屉 ——
const drawerOpen = ref(false)
const editing = ref<Customer | null>(null)

function openNew(): void {
  editing.value = null
  drawerOpen.value = true
}

function onSaved(): void {
  // 数据层已原地把行落进 CUSTOMERS(reactive), 这里只关抽屉
  drawerOpen.value = false
}

// —— 行级删除申请 (V327 主数据删除; 弹窗与提交函数共用详情页那两件) ——
const delOpen = shallowRef(false)
const delTarget = shallowRef<Customer | null>(null)

/** 行钮回抛: 锁灰行不弹窗 (不靠 disabled 单挡, 判据与行钮同源) */
function onCustAct(c: Customer, k: string): void {
  if (k !== 'delete' || delBlocked(c) !== '') return
  delTarget.value = c
  delOpen.value = true
}

/** 删除申请已提交: 重拉客户列表拿到 deletePending 锁态 */
function onDeleteSubmitted(): void {
  void refreshCustomers()
}

function submitDelete(id: string, reason: string): Promise<void> {
  return applyMasterDelete('customer', id, reason)
}

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): refreshCustomers 作废 boot 备忘
// 真发 GET —— 原首屏兜底换水挪进 activated (首启不双请求), 失败静默走 BOOT_ERRORS 警示条
useKeepAliveRefresh(() => void refreshCustomers())
</script>

<template>
  <div class="page-bounded">
    <div>
      <!-- 页面级动作 (ToolRow 退役): 独立挂载回退保留 PageHeader，主框架内收归顶栏 -->
      <PageHeader
        v-if="!hasFilterRail"
        title="客户管理"
      >
        <button
          v-if="auth.hasPoint(PT['customer.edit'])"
          class="btn primary"
          @click="openNew"
        >
          <Plus class="h-[15px] w-[15px]" /> 新增客户
        </button>
      </PageHeader>

      <DataLoadBanner
        tag="customers"
        :retry="() => void ensureCustomersBoot()"
      />
    </div>

    <!-- 列表签: 左侧筛选栏 + 表头合并排序筛选双向同步 -->
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="搜索客户名称 / 简称 / 代号 / 商务负责人…"
      :cols="custCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(c: Customer) => c.id"
      :row-click="goDetail"
      empty-text="暂无客户"
      @act="onCustAct"
    >
      <template #cell-name="{ row }">
        <!-- 名称不做链接 (名称链接退役): 整行点击进详情, 行内文本照旧截断 -->
        <EllipsisText :text="custShortText(row.short, row.name)">
          <span class="block truncate font-semibold text-ink">
            {{ custShortText(row.short, row.name) }}
          </span>
        </EllipsisText>
        <EllipsisText
          class="mt-0.5 text-[11.5px] text-ink-3"
          :text="row.name"
        />
      </template>
      <!-- 0924/UI6: 名称列限宽让位 (问题汇总 :56), 行业 chips 一行放不下省略+悬浮全量 -->
      <template #cell-industry="{ row }">
        <EllipsisText :text="row.industry.join('、')">
          <span
            v-for="i in row.industry"
            :key="i"
            class="tag-chip mr-1 last:mr-0"
          >{{ i }}</span>
          <span
            v-if="!row.industry.length"
            class="text-ink-3"
          >—</span>
        </EllipsisText>
      </template>
      <template #cell-status="{ row }">
        <span class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold text-ink">
          <span
            class="h-[7px] w-[7px] rounded-full"
            :class="row.status === CUSTOMER_STATES.active ? 'bg-up' : 'bg-down'"
          />
          {{ row.status }}
        </span>
        <span
          v-if="row.deletePending"
          class="badge warn plain ml-1.5"
        >删除审核中</span>
      </template>
    </ListPane>

    <CustomerDrawer
      :open="drawerOpen"
      :customer="editing"
      @close="drawerOpen = false"
      @saved="onSaved"
    />

    <MasterDeleteModal
      v-if="delTarget"
      v-model:open="delOpen"
      kind-label="客户"
      :target-id="delTarget.id"
      :target-name="delTarget.name"
      :submit-fn="submitDelete"
      @submitted="onDeleteSubmitted"
    />
  </div>
</template>
