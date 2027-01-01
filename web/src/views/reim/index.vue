<script setup lang="ts">
// 报销管理 (只读轨) — 对照 docs/dom/reim.md 与 ref-reim*.png
// 刀3 切片②: 发起/审批迁审批引擎链 (审批中心发起, 自定义型 2100 回写 reim 镜像), 本页只读:
// 筛选列表 + 查看抽屉; 打款执行在 AP 付款待办 (双时点, 见 ReimDetailDrawer 字段行)
import { computed, ref, shallowRef, watch } from 'vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useRoute, useRouter } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import ReimDetailDrawer from '@/components/ReimDetailDrawer.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import { useSubTabs } from '@/components/subTabsBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import type { OaCol } from '@/components/OaTable.vue'
import {
  expNodeName,
  type Reimbursement,
} from '@/data/reimbursements'
import { defaultReimTab, visibleReimTabs, type ReimTabKey } from '@/biz/reimTabs'
import { REIM_TAB_ROWS, ensureReimTabBoot, reimTabErrorTag } from '@/data/reimTabs'
import { useAuthStore } from '@/stores/auth'
// 展示文案单源在 biz 层 (SRC biz/reim.js 同位)：页面只渲染，不再抄第二遍
import {
  REIM_EMPTY_NOTE,
  REIM_EMPTY_TEXT,
  verBadge,
} from '@/biz/reim';
import { centsSum } from '@/biz/money'
import { REIM_STATES } from '@/biz/state-texts.gen';
import { money } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const hasPoint = (p: string): boolean => auth.hasPoint(p)
const tabDefs = computed(() => visibleReimTabs(hasPoint))
const activeTab = ref<ReimTabKey | null>(defaultReimTab(hasPoint))
const activeRows = computed<Reimbursement[]>(() => (activeTab.value ? REIM_TAB_ROWS[activeTab.value] : []))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => tabDefs.value.map((t) => ({
  name: `reim:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: activeTab.value === t.key,
  onSelect: () => { activeTab.value = t.key },
}))))

watch(tabDefs, (list) => {
  const first = list[0]
  if (!first) {
    activeTab.value = null
    return
  }
  if (!activeTab.value || !list.some((t) => t.key === activeTab.value)) {
    activeTab.value = first.key
  }
})

// —— 极简顶栏搜索 + 表头合并排序筛选 ——
const kw = ref('')
const baseRows = computed(() => {
  const q = kw.value.trim()
  if (!q) return [...activeRows.value]
  return activeRows.value.filter((r) => r.id.includes(q.toUpperCase()) || r.person.includes(q) || r.reason.includes(q) || r.dept.includes(q))
})

const page = shallowRef(1)
const pageSize = shallowRef(20)

/** 11 列表 (ADR 0018 表头合并排序筛选): 状态色点与 ver 徽标走 cell-state 槽 */
const reimCols: OaCol<Reimbursement>[] = [
  { key: 'id', title: '报销单号', width: 'w-[88px]', filterType: 'text', tdClass: 'font-bold text-ink' },
  { key: 'person', title: '报销人', width: 'w-[78px]', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'dept', title: '部门', width: 'w-[66px]', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2', text: (r) => r.dept || '—', filterValue: (r) => r.dept || '' },
  { key: 'reason', title: '事由', width: 'w-[130px]', filterType: 'text', tdClass: 'max-w-[130px] truncate text-ink', tip: (r) => r.reason },
  { key: 'feeType', title: '费用类型', width: 'w-[82px]', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'proj', title: '关联项目', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => (r.proj ? projOf(r) : '') },
  { key: 'node', title: '用途（细目）', width: 'w-[96px]', filterType: 'enum', tdClass: 'leading-[1.5] text-ink-2', text: (r) => (r.node ? expNodeName(r.node) : '财务审批时定档'), filterValue: (r) => (r.node ? expNodeName(r.node) : '财务审批时定档') },
  { key: 'payNote', title: '打款备注', width: 'w-[96px]', filterType: 'text', filterValue: (r) => r.payNote || '' },
  { key: 'amount', title: '金额（元）', width: 'w-[80px]', num: true, strong: true, filterType: 'num', text: (r) => money(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'state', title: '状态', width: 'w-[96px]', filterType: 'enum' },
  { key: 'op', title: '操作', width: 'w-[64px]', type: 'actions', acts: () => [{ k: 'view', t: '查看', icon: 'eye' }] },
]

const {
  colFilters,
  sort,
  filteredRows: filtered,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => reimCols, {
  // 甲方 0923-3#8: 默认按创建时间降序 —— logs[0].at(发起报销申请)即创建锚(F36 等待天数同源)，空 logs 行排最后
  defaultCompare: (a, b) => (b.logs[0]?.at ?? '').localeCompare(a.logs[0]?.at ?? ''),
  topFilterKey: () => kw.value,
})

const total = computed(() => centsSum(filtered.value.map((r) => r.amount)))
const hasAnyFilter = computed(() => hasActiveColFilters.value || kw.value.trim() !== '')

function resetFilters(): void {
  kw.value = ''
  clearColFilters()
}

function onReimAct(r: Reimbursement, k: string): void {
  if (k === 'view') openView(r.id)
}

function projOf(r: Reimbursement): string {
  // B8b 断奶: 显示吃行内 projName (服务端解析, 悬空/非项目出空串), 禁拉项目主档拼
  return r.projName || '—'
}
function dotClass(state: string): string {
  if (state === REIM_STATES.paid) return 'bg-up'
  if (state === REIM_STATES.rejected) return 'bg-down'
  return 'bg-ink-3'
}

// —— 查看抽屉 ——
const viewId = ref<string | null>(null)
const viewRow = computed(() => (viewId.value ? activeRows.value.find((r) => r.id === viewId.value) ?? null : null))
function openView(id: string): void { viewId.value = id }

// API 轨按当前有权页签拉数 (无 all 点绝不发 tab=all); ?doc= 深链仅匹配当前有权签内行,
// 若在 mine 签未命中且持有 all 签点, 自动切至 all 签以支持审批人从消息中心深链直达
function reloadReims(): void {
  const t = activeTab.value
  if (!t) return
  void ensureReimTabBoot(t).then(() => {
    const doc = String(route.query.doc ?? '')
    if (!doc) return
    if (activeRows.value.some((r) => r.id === doc)) {
      openView(doc)
      void router.replace({ query: {} })
    } else if (t !== 'all' && tabDefs.value.some((d) => d.key === 'all')) {
      activeTab.value = 'all'
    }
  })
}
watch(activeTab, () => {
  page.value = 1
  reloadReims()
})
// KeepAlive 刀1: 重拉挪 activated
useKeepAliveRefresh(reloadReims)

useFilterRail(computed(() => ({
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜索报销单号 / 报销人 / 事由 / 部门…',
  onUpdateSearch: (v: string) => { kw.value = v },
  cols: reimCols,
  priorityCols: ['state', 'feeType', 'person', 'dept', 'proj', 'amount', 'node', 'reason', 'payNote', 'id'],
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))
</script>

<template>
  <!-- 刀3批4 视口帽: 页根 page-bounded 收缩链, 列表卡 flex-1 内滚, 统计卡/筛选钉住 -->
  <div class="page-bounded">
    <PageHeader
      title="报销管理"
    />

    <DataLoadBanner
      :tag="activeTab ? reimTabErrorTag(activeTab) : 'reimbursements'"
      :retry="reloadReims"
    />

    <OptionalPageTabs
      v-if="tabDefs.length"
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="tabDefs"
      :active="activeTab ?? ''"
      @select="(k: string) => { activeTab = k as ReimTabKey }"
    >
      <!-- 报销签: 极简顶栏 + 表头合并排序筛选 (总额合计沿 #foot, 计数归 TablePager) -->
      <ListPane
        v-model:search="kw"
        v-model:col-filters="colFilters"
        v-model:sort="sort"
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        hide-top-bar
        :cols="reimCols"
        :rows="filtered"
        :facet-loader="facetLoader"
        :conflict-cols="conflictCols"
        :filter-epoch="filterEpoch"
        :row-key="(r: Reimbursement) => r.id"
        :row-click="(r: Reimbursement) => openView(r.id)"
        @reset="resetFilters"
        @act="onReimAct"
      >
        <template #empty>
          <div class="text-ink-2">
            {{ REIM_EMPTY_TEXT }}
          </div>
          <div class="mt-1 text-[12px] text-ink-3">
            {{ REIM_EMPTY_NOTE }}
          </div>
          <button
            v-if="hasAnyFilter"
            type="button"
            class="btn warn mt-2.5"
            @click="resetFilters"
          >
            清空全部筛选
          </button>
        </template>
        <template #cell-proj="{ row }">
          <!-- 名称不做单独链接: 整行点击开查看抽屉 (rowclick-policy) -->
          <span
            v-if="row.proj"
            class="text-[12.5px] font-semibold text-ink-2"
          >
            {{ projOf(row) }}
          </span>
          <span
            v-else
            class="text-ink-3"
          >—</span>
        </template>
        <template #cell-payNote="{ row }">
          <div
            v-if="row.payNote"
            class="truncate"
            :title="row.payNote"
          >
            <span class="tag-chip">{{ row.payNote }}</span>
          </div>
          <span
            v-else
            class="text-ink-3"
          >—</span>
        </template>
        <template #cell-state="{ row }">
          <span class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold text-ink-2">
            <span
              class="h-[7px] w-[7px] shrink-0 rounded-full"
              :class="dotClass(row.state)"
            />{{ row.state }}
          </span>
          <!-- 版本 badge (SRC Reim.vue:317)：重提过的单在同实例上 ver+1，列表一眼看出这是第几版 -->
          <span
            v-if="row.ver > 1"
            class="badge plain ml-1"
          >{{ verBadge(row.ver) }}</span>
        </template>
        <template #foot>
          <tr>
            <td
              colspan="8"
              class="py-3 font-bold text-ink"
            >
              合计
            </td>
            <td class="py-3 text-right font-bold text-ink">
              {{ money(total) }}
            </td>
            <td colspan="2" />
          </tr>
        </template>
      </ListPane>
    </OptionalPageTabs>

    <!-- 查看抽屉 (只读): 2026-10-14 抽出 ReimDetailDrawer, 动作区随写端点退役只剩展示 -->
    <ReimDetailDrawer
      v-if="viewRow"
      :row="viewRow"
      @close="viewId = null"
    />
  </div>
</template>
