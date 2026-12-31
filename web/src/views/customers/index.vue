<script setup lang="ts">
// 客户管理列表 — 对照 docs/shots/sync/sync-ref-customers-list.png 与 docs/dom/customers.md
// 关联项目/累计应收两列从 PROJECTS + RECEIVABLES 现算(原站行内汇总字段恒 0)
// ADR 0027 (工单 03): 改为服务端显式页签筛选 (serverFiltered) + 页签权限点驱动 (customer.tab.biz / customer.tab.all),
// 无权签不渲染也不发请求, 默认选中首个有权签, 增删改与刷新闭环同步刷新分签缓存。
import { computed, ref, shallowRef, watch } from 'vue'
import { Plus, RefreshCw } from 'lucide-vue-next'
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
  compactInvoices,
  type Customer,
} from '@/data/customers'
import {
  CUST_TAB_ROWS,
  custTabErrorTag,
  defaultCustTab,
  ensureCustomerTabBoot,
  refreshCustomerTab,
  visibleCustTabs,
  type CustTabKey,
} from '@/data/customerTabs'
import { applyMasterDelete } from '@/data/masterDelete'
import { CUSTOMER_STATES } from '@/biz/state-texts.gen'
import { custBizOwners } from '@/biz/people'
import { PROJECTS } from '@/data/projects'
import { customerAr } from '@/data/receivables'
import { bootErrorText } from '@/data/helpers'
import { toast } from '@/stores/toast'
import { custShortText, intFmt as money } from '@/utils/format'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore() // P2 按钮闸: 新增/编辑同走 /customer/save = customer.edit
const router = useRouter()

/** 权限判定谓词 (data 层纯函数吃同形回调; 管理员恒放行归 auth.hasPoint) */
const hasPoint = (p: string): boolean => auth.hasPoint(p)

/** 顶部签 = 有权限点的签 (固定顺序; 无权签不渲染) */
const tabs = computed(() => visibleCustTabs(hasPoint))
/** 默认签 = 第一个有权限签 (一个都没有 → null: 签行整块不渲染, 不拉数) */
const tab = shallowRef<CustTabKey | null>(defaultCustTab(hasPoint))
/** 当前签的换水错位槽键 (接口报错原句上屏走 DataLoadBanner) */
const errTag = computed(() => (tab.value ? custTabErrorTag(tab.value) : ''))

/** 列表数据源 = 当前签的按签缓存行 (服务端裁行直渲染, 不做前端按人过滤) */
const list = computed(() => (tab.value ? [...CUST_TAB_ROWS[tab.value]] : []))

/** 切签/露面拉对应签: 切签调 GET /api/customerTabs?tab=; 报错原句上屏 + toast, 不回落别的签 */
function loadTab(k: CustTabKey | null): void {
  if (!k) return
  void ensureCustomerTabBoot(k).catch((e: unknown) => {
    toast(bootErrorText(e), 'err')
  })
}

// 切签即拉对应签 (immediate = 首屏拉默认签; 与露面刷新的在飞请求去重)
watch(tab, (next) => {
  loadTab(next)
}, { immediate: true })

function reloadList(): void {
  loadTab(tab.value)
}

/** 刷新所有可见签缓存 (增删改后调用, 防止切签看到旧缓存) */
function refreshVisibleTabs(): void {
  for (const t of tabs.value) {
    void refreshCustomerTab(t.key).catch((e: unknown) => {
      toast(bootErrorText(e), 'err')
    })
  }
}

// —— 手动重取: 重拉当前签; loading 期间钮禁用防重复触发 ——
const refreshing = ref(false)
async function onRefresh(): Promise<void> {
  const k = tab.value
  if (refreshing.value || !k) return
  refreshing.value = true
  try {
    await refreshCustomerTab(k)
  } catch (e) {
    toast(bootErrorText(e), 'err')
  } finally {
    refreshing.value = false
  }
}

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
  if (!q) return list.value
  return list.value.filter((c) => c.name.includes(q) || c.short.includes(q) || c.code.includes(q) || bizText(c).includes(q))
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
  scopes: tabs.value.map((t) => ({ key: t.key, label: t.label })),
  activeScope: tab.value,
  onSelectScope: (key) => { tab.value = key as CustTabKey; page.value = 1 },
  searchEnabled: tabs.value.length > 0,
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
  if (tabs.value.length) {
    items.push({
      id: 'customer-refresh',
      label: refreshing.value ? '刷新中…' : '刷新',
      icon: RefreshCw,
      disabled: refreshing.value,
      loading: refreshing.value,
      onClick: () => { void onRefresh() },
    })
  }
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
  drawerOpen.value = false
  // 增删改后同步刷新分签缓存
  refreshVisibleTabs()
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

/** 删除申请已提交: 重拉可见分签拿到 deletePending 锁态 */
function onDeleteSubmitted(): void {
  refreshVisibleTabs()
}

function submitDelete(id: string, reason: string): Promise<void> {
  return applyMasterDelete('customer', id, reason)
}

// KeepAlive 露面真重拉 (含首挂): 刷新当前有权签, 无权签不发请求
useKeepAliveRefresh(() => {
  const k = tab.value
  if (k) {
    void refreshCustomerTab(k).catch((e: unknown) => {
      toast(bootErrorText(e), 'err')
    })
  }
})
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
        v-if="tabs.length"
        :tag="errTag"
        :retry="reloadList"
      />
    </div>

    <template v-if="tabs.length">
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
    </template>
    <div
      v-else
      class="empty-state py-16 text-center text-[13px] text-ink-3"
    >
      暂无可查看的客户页签权限
    </div>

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
