<script setup lang="ts">
// 项目管理列表 — 对照 docs/shots/sync/sync-ref-projects.png（2026-09 原站新稿）
// 客户预估量 / 分单位执行完成量 / 应收为派生列现算; 默认按创建时间倒序; 头部只留「新建项目」
// 标杆迁移 (ADR 0018): 撤除旧顶栏全部列级下拉，收敛为极简顶栏(全局搜索 + 合并筛选胶囊 + 清空全部)，
// 全部展示数据列在表头单入口合并排序筛选与交叉分面联动。
import { computed, ref, shallowRef, watch } from 'vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { Plus, RefreshCw, Trash2 } from 'lucide-vue-next'
import { useRouter } from 'vue-router'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import ProjNewModal from '@/components/ProjNewModal.vue'
import SettleCustomerDrawer from '@/components/SettleCustomerDrawer.vue'
import EllipsisText from '@/components/EllipsisText.vue'
import MasterDeleteModal from '@/components/MasterDeleteModal.vue'
import { intFmt as money } from '@/utils/format'
import {
  PROJECT_BADGE,
} from '@/biz/proj';
import { PROJECT_STATES } from '@/biz/state-texts.gen';
import { filterVisibleCols, isColHiddenByAcl } from '@/biz/tableFilter'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  CUSTOMER_DANGLING,
  TERMINATED,
  pmText,
  projBizOwners,
  projPms,
  type ProjState,
  type Project,
} from '@/data/projects'
import { applyMasterDelete } from '@/data/masterDelete'
import {
  PROJ_TAB_HIDDEN,
  PROJ_TAB_ROWS,
  ensureProjectTabBoot,
  projTabErrorTag,
  refreshProjectTab,
  visibleProjTabs,
  type ProjTabKey,
} from '@/data/projectTabs'
import { projectDoneByUnit, projectEst } from '@/biz/pricing'
import { canSettleCustomer } from '@/biz/settleCustomer'
import { projectAr } from '@/data/receivables'
import { bootErrorText } from '@/data/helpers'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore() // P2 按钮闸: /project/create = project.create
const router = useRouter() // 整行点击进详情 (row-click); 名称列纯文本, 不做单独链接

/** 权限判定谓词 (data 层纯函数吃同形回调; 管理员恒放行归 auth.hasPoint) */
const hasPoint = (p: string): boolean => auth.hasPoint(p)

/** 顶部签 = 有权限点的签 (固定顺序; 无权签不渲染) */
const tabs = computed(() => visibleProjTabs(hasPoint))
/** 默认签 = 第一个有权限签 (一个都没有 → null: 签行整块不渲染, 不拉数) */
const tab = shallowRef<ProjTabKey | null>(visibleProjTabs(hasPoint)[0]?.key ?? null)
/** 当前签的换水错位槽键 (接口报错原句上屏走 DataLoadBanner) */
const errTag = computed(() => (tab.value ? projTabErrorTag(tab.value) : ''))

/** 列表数据源 = 当前签的按签缓存行 (服务端裁行直渲染, 不做前端按人过滤) */
const list = computed(() => (tab.value ? [...PROJ_TAB_ROWS[tab.value]] : []))

/** 切签/露面拉对应签: 切签调 GET /api/projectTabs?tab=; 报错原句上屏 + toast, 不回落别的签 */
function loadTab(k: ProjTabKey | null): void {
  if (!k) return
  void ensureProjectTabBoot(k).catch((e: unknown) => {
    toast(bootErrorText(e), 'err')
  })
}

// 首屏兜一次换水 (API 轨): list 是 computed, 换水落位即自动出新行; 警示条重试同路 (L23)
function reloadList(): void {
  loadTab(tab.value)
}
// KeepAlive 刀1: 重拉挪 activated(每次露面拷最新表+滚动随签存/恢复), 首启不双请求
useKeepAliveRefresh(reloadList)

// —— 手动重取 (读模型 K1): 重拉当前签; loading 期间钮禁用防重复触发 ——
const refreshing = ref(false)
async function onRefresh(): Promise<void> {
  const k = tab.value
  if (refreshing.value || !k) return
  refreshing.value = true
  try {
    await refreshProjectTab(k)
  } catch (e) {
    toast(bootErrorText(e), 'err') // 失败提示原句, 不回落别的签 (旧缓存保持展示)
  } finally {
    refreshing.value = false
  }
}

// —— 全局搜索与表头交叉分面筛选 ——
const keyword = ref('')

function customerRaw(p: Project): string {
  if (!p.customer || CUSTOMER_DANGLING.has(p.id)) return ''
  return p.customerShort || ''
}

function doneTotal(p: Project): number {
  return projectDoneByUnit(p).reduce((s, r) => s + r.done, 0)
}

function doneUnitText(p: Project): string {
  const rows = projectDoneByUnit(p)
  return rows.length ? rows.map((r) => `${r.unit} ${r.done}`).join(' · ') : '—'
}

const baseList = computed(() => {
  const q = keyword.value.trim()
  if (!q) return list.value
  return list.value.filter((p) => p.name.includes(q) || p.id.includes(q) || pmText(p).includes(q))
})

// ──── 列配置 (ADR 0018: 除操作列外全列启用表头合并排序筛选; pm/biz 多值拆分, started 空值压末尾) ────
const projCols: OaCol<Project>[] = [
  { key: 'name', title: '项目', filterType: 'text', filterValue: (p) => p.name, sortValue: (p) => p.name },
  { key: 'customer', title: '客户', filterType: 'enum', aclFields: ['customer', 'customerShort'], text: customerCell, filterValue: customerRaw, tdClass: 'whitespace-nowrap' },
  { key: 'pm', title: '项目负责人', filterType: 'multi', text: (p) => pmText(p), filterValues: projPms, tdClass: 'max-w-[150px] truncate', tip: (p) => pmText(p) },
  { key: 'biz', title: '商务负责人', filterType: 'multi', text: (p) => bizText(p), filterValues: projBizOwners, tdClass: 'max-w-[150px] truncate', tip: (p) => bizText(p) },
  { key: 'createdBy', title: '创建人', filterType: 'enum', filterValue: (p) => p.createdBy ?? '', tdClass: 'max-w-[100px] truncate', tip: (p) => p.createdBy ?? '' },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (p) => p.state },
  { key: 'vol', title: '客户预估量', num: true, filterType: 'num', text: (p) => `${projectEst(p)}`, filterValue: (p) => projectEst(p), sortValue: (p) => projectEst(p) },
  { key: 'done', title: '执行完成量（分单位）', num: true, filterType: 'num', text: (p) => doneUnitText(p), filterValue: doneTotal, sortValue: doneTotal },
  { key: 'ar', title: '应收', num: true, filterType: 'num', aclFields: ['ar'], text: (p) => money(projectAr(p.id)), filterValue: (p) => projectAr(p.id), sortValue: (p) => projectAr(p.id) },
  { key: 'started', title: '开始时间', filterType: 'date', filterValue: (p) => p.started || '', sortValue: (p) => p.started || '', tdClass: 'whitespace-nowrap' },
  { key: 'deadline', title: '结束时间', filterType: 'date', filterValue: (p) => p.deadline || '', sortValue: (p) => p.deadline || '', tdClass: 'whitespace-nowrap' },
  // 操作列两钮同排不换行: 「客户结算」约 74px + gap 6 + 行钮 28 = 108px 内容, 加 td 左右 28px 内距 → 152px
  { key: 'ops', title: '操作', filterable: false, sortable: false, width: 'w-[152px]' },
]

const hiddenCols = computed<string[]>(() => (tab.value ? PROJ_TAB_HIDDEN[tab.value] : []))
const visibleProjCols = computed(() => filterVisibleCols(projCols, hiddenCols.value))

const {
  colFilters,
  sort,
  filteredRows: filtered,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseList.value, () => visibleProjCols.value, {
  defaultCompare: (a, b) => b.createdAt.localeCompare(a.createdAt),
  topFilterKey: () => [keyword.value, tab.value],
})

watch(hiddenCols, (hidden) => {
  if (!hidden.length) return
  const next = { ...colFilters.value }
  let changed = false
  for (const c of projCols) {
    if (!isColHiddenByAcl(hidden, c.key, c.aclFields)) continue
    if (c.key in next) {
      delete next[c.key]
      changed = true
    }
    if (sort.value.key === c.key) sort.value = { key: '', dir: '' }
  }
  if (changed) colFilters.value = next
})

function resetAllFilters(): void {
  keyword.value = ''
  clearColFilters()
}

// —— 分页（每页默认 10, 筛选/排序变化由 OaTable 自动回第一页）——
const page = shallowRef(1)
const pageSize = shallowRef(10)

// 切签即拉对应签 + 回第一页 (immediate = 首屏拉默认签; 与露面刷新的在飞请求去重)
watch(tab, (k) => {
  page.value = 1
  loadTab(k)
}, { immediate: true })

// 权限快照变化 (刷权限回灌): 现签已无权 → 落第一个有权限签; 一个都没有 → 签行不渲染不拉数
watch(tabs, (next) => {
  if (!next.length) {
    tab.value = null
    return
  }
  if (!next.some((t) => t.key === tab.value)) tab.value = next[0]?.key ?? null
})

const accountName = computed(() => auth.account?.name ?? '')
const adminUser = computed(() => auth.isAdminSession())
/** 行级「客户结算」入口可见性: 商务负责人名单或 admin, 财务基线也展示入口 (真授权在后端按项目校验) */
function canCustomer(p: Project): boolean {
  return canSettleCustomer(p, accountName.value, adminUser.value, auth.account?.base)
}

// —— 单元格口径 (B3 断奶: 客户列吃行内 customerShort, 简称可读; 原「简称（代号）」join 拼装退役) ——
function customerCell(p: Project): string {
  if (!p.customer || CUSTOMER_DANGLING.has(p.id)) return '—'
  return p.customerShort || '—'
}
/** 状态徽标: 试标中=灰点裸文本, 其余用带底 badge (对照 ref-projects.png) */
function stateBadge(s: ProjState): string {
  return PROJECT_BADGE[s] || ''
}

/** 商务负责人拼一句 (UI2 新列): 与 pmText 同形顿号拼接 */
function bizText(p: Project): string {
  return projBizOwners(p).join('、')
}

// —— 新建项目 ——
const newOpen = ref(false)
function onSaved(): void {
  // 列表吃当前签缓存行 computed 自动出新行, 不再手动重赋快照
  newOpen.value = false
}

// —— 客户结算 (行级入口直开抽屉, 不触发整行进详情) ——
const custOpen = shallowRef(false)
const custProject = shallowRef<Project | null>(null)
function openCustomer(p: Project): void {
  custProject.value = p
  custOpen.value = true
}

// —— 行级删除申请 (V327 主数据删除; 弹窗/提交与详情页同款) ——
/** 行钮锁灰/悬停原因 (空串 = 可申请; 审核中优先于前置状态, 与详情页三态同口径) */
function delBlocked(p: Project): string {
  if (p.deletePending) return '删除审核中'
  return p.state === TERMINATED ? '' : '项目须先终止才能申请删除'
}

const delOpen = shallowRef(false)
const delTarget = shallowRef<Project | null>(null)

/** 行钮直接打开弹窗 (不冒泡触发行跳详情; 锁灰行不弹窗) */
function openDelete(p: Project): void {
  if (delBlocked(p) !== '') return
  delTarget.value = p
  delOpen.value = true
}

/** 删除申请已提交: 重拉当前签拿到 deletePending 锁态 */
function onDeleteSubmitted(): void {
  const k = tab.value
  if (k) void refreshProjectTab(k).catch((e: unknown) => toast(bootErrorText(e), 'err'))
}

function submitDelete(id: string, reason: string): Promise<void> {
  return applyMasterDelete('project', id, reason)
}

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    {
      id: 'refresh',
      label: refreshing.value ? '刷新中…' : '刷新',
      icon: RefreshCw,
      disabled: refreshing.value,
      loading: refreshing.value,
      onClick: () => { void onRefresh() },
    },
  ]
  if (auth.hasPoint(PT['project.create'])) {
    items.push({
      id: 'new-project',
      label: '新建项目',
      icon: Plus,
      primary: true,
      onClick: () => { newOpen.value = true },
    })
  }
  return items
}))

useFilterRail(computed<FilterRailConfig>(() => ({
  scopes: tabs.value.map((t) => ({ key: t.key, label: t.label })),
  activeScope: tab.value,
  onSelectScope: (key) => { tab.value = key as ProjTabKey },
  searchEnabled: tabs.value.length > 0,
  search: keyword.value,
  searchPlaceholder: '搜索项目名称 / 编号 / 负责人…',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleProjCols.value,
  priorityCols: ['customer', 'state', 'pm', 'biz', 'started', 'deadline', 'ar', 'vol', 'done', 'createdBy', 'name'],
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetAllFilters,
})))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (页面模板统一刀2b: TabCenter 对 projects 已退役) -->
    <PageHeader title="项目管理" />

    <template v-if="tabs.length">
      <DataLoadBanner
        :tag="errTag"
        :retry="reloadList"
      />

      <ListPane
        v-model:search="keyword"
        v-model:col-filters="colFilters"
        v-model:sort="sort"
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        hide-top-bar
        search-enabled
        search-placeholder="搜索项目名称 / 编号 / 负责人…"
        :cols="visibleProjCols"
        :rows="filtered"
        :facet-loader="facetLoader"
        :conflict-cols="conflictCols"
        :filter-epoch="filterEpoch"
        :row-key="(p: Project) => p.id"
        :row-click="(p: Project) => router.push({ name: 'project-detail', params: { id: p.id } })"
        empty-text="暂无项目"
        @reset="resetAllFilters"
      >
        <!-- 名称列限宽一行 (UI2 :48 过长让位商务负责人), 省略+悬浮走组件单源 -->
        <template #cell-name="{ row }">
          <EllipsisText
            :text="row.name"
            class="font-semibold text-ink"
          />
          <div class="mt-0.5 flex items-center gap-2 text-[11.5px] text-ink-3">
            {{ row.id }}
            <!-- 未配价标记 (J3): pricing = 自身行 (supplier_id IS NULL), 空 = 后端 PRJ-0033/STL-0020 闸会拦 -->
            <span
              v-if="!row.pricing.length"
              class="badge warn"
            >未配价</span>
          </div>
        </template>
        <!-- 状态列: 试标中=灰点裸文本, 其余用带底 badge (对照 ref-projects.png) -->
        <template #cell-state="{ row }">
          <span
            v-if="row.state === PROJECT_STATES.trial"
            class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold text-ink-2"
          >
            <span class="h-[7px] w-[7px] rounded-full bg-ink-3" />
            {{ row.state }}
          </span>
          <span
            v-else
            class="badge"
            :class="stateBadge(row.state)"
          >
            {{ row.state }}
          </span>
          <span
            v-if="row.deletePending"
            class="badge warn plain ml-1.5"
          >删除审核中</span>
        </template>
        <!-- 开始/结束时间: 空值灰 + 「—/未定」词面 (动态行内色走 cell 槽, 批2 窗口外三格先例) -->
        <template #cell-started="{ row }">
          <span :class="row.started ? '' : 'text-ink-3'">{{ row.started || '—' }}</span>
        </template>
        <template #cell-deadline="{ row }">
          <span :class="row.deadline ? '' : 'text-ink-3'">{{ row.deadline || '未定' }}</span>
        </template>
        <!-- 操作列: 两钮包一层 flex nowrap (与 OaTable actions 格同形), 防「客户结算」与行钮被格宽挤成两行 -->
        <template #cell-ops="{ row }">
          <div class="flex items-center gap-1.5 whitespace-nowrap">
            <button
              v-if="canCustomer(row)"
              type="button"
              class="btn blue sm"
              @click.stop="openCustomer(row)"
            >
              客户结算
            </button>
            <button
              v-if="auth.hasPoint(PT['project.delete'])"
              v-oa-tip="delBlocked(row) || '申请删除'"
              type="button"
              class="btn danger sm oa-act"
              aria-label="申请删除"
              :disabled="delBlocked(row) !== ''"
              @click.stop="openDelete(row)"
            >
              <Trash2 class="h-[15px] w-[15px]" />
            </button>
          </div>
        </template>
      </ListPane>
    </template>

    <ProjNewModal
      :open="newOpen"
      @close="newOpen = false"
      @saved="onSaved"
    />

    <SettleCustomerDrawer
      v-model:open="custOpen"
      :project="custProject"
    />

    <MasterDeleteModal
      v-if="delTarget"
      v-model:open="delOpen"
      kind-label="项目"
      :target-id="delTarget.id"
      :target-name="delTarget.name"
      :submit-fn="submitDelete"
      @submitted="onDeleteSubmitted"
    />
  </div>
</template>
