<script setup lang="ts">
// 薪资配置面板 (薪酬菜单重组 刀3 切片1): 承接原 /payroll 的「薪资项目」「计薪模板」两签,
// 外加「薪资档案」一块 (既有面板的整挂, 本面板只做二级签路由; 薪酬设置签随设置精简刀B 退役;
// 薪资组签退役后本刀新增「薪资设置」签)。
// 本面板自持二级签行 (4 个二级签的页签行归它), 但**不碰地址栏**: 生效的二级签由父层
// views/payroll/index.vue 持有并经 active 传入, 点签只 emit select 回抛 —— URL 读写单源在页壳。
// 底色契约与写反馈口径照原页 (data 层只抛异常, 视图零手写 try/catch 写反馈):
//   「薪资项目」吃 GET /api/payroll/items 全量列表 + 新建/编辑弹窗 + 启停 + 删除
//     (系统内置项目删除由后端 SAL-1005 拦、被模板引用拒删 SAL-1004, 原句 toast 上屏);
//   「计薪模板」吃 GET /api/payroll/templates 分页 + 列定义勾选弹窗 (SAL-1013 未知/已删项目由后端拦) + 删除
//     (被配置引用拒删 SAL-1014 原句上屏; 模板无启停 —— 照后端实装只有 save/delete)。
// 按钮不做前端权限显隐 (红线 G 划界, 照 org/personnel/approval/attendance)。
import { computed, ref, shallowRef } from 'vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PayrollItemModal from '@/components/PayrollItemModal.vue'
import PayrollTemplateModal from '@/components/PayrollTemplateModal.vue'
import PayrollArchivePanel from '@/components/PayrollArchivePanel.vue'
import type { PayrollArchiveHandle } from '@/components/PayrollArchivePanel.vue'
import PayrollSettingsPanel from '@/components/PayrollSettingsPanel.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { toggleBadge } from '@/data/leave'
import {
  SAL_ITEMS, SAL_TEMPLATES, deletePayrollItem, deletePayrollTemplate,
  itemAttrsText, itemCategoryBadge, itemNameById, loadPayrollItems,
  loadPayrollTemplates, queryPayrollTemplatesFacets, togglePayrollItem,
  type PayrollItemRow, type PayrollTemplateRow,
} from '@/data/payroll'
import { subsOf, type PayrollSubTabDef } from '@/data/payrollNav'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 生效的二级签 key (父层持有并写地址栏; 本面板只读) */
  active: string
  /** 薪酬区 (传递薪资设置候选过滤: 管理区不显示排班制考勤组) */
  zone?: 'normal' | 'confidential'
  /**
   * 可见二级签清单 (切片 4): 父层按 payroll.nav.config.* 点过滤后传入, 本面板只渲染传进来的;
   * 缺省 = 全量 (面板单测/既有调用方不传时行为不变)。
   */
  subs?: readonly PayrollSubTabDef[]
  /** 面板重挂键: 父层露面刷新时翻一位 —— 档案块随 :key 重挂自拉, 三列表走 reloadActive 按现筛选重查 */
  epoch: number
  /** 主框架第二竖栏接管时隐去正文重复横向页签 */
  hideSubTabs?: boolean
}>()

const emit = defineEmits<{ select: [key: string] }>()

const SUB_TABS = computed<readonly PayrollSubTabDef[]>(() => props.subs ?? subsOf('config'))

/** 读面失败提示 (写反馈仍收口 submitWithToast, 门面不吃读调用故这里手写 toast) */
function readFailText(e: unknown, fallback: string): string {
  return e instanceof Error && e.message ? e.message : fallback
}

// ──── 二级签 1: 薪资项目 (非分页全量; 停用行携带回显) ────

const itemsBusy = ref(false)
const itemKeyword = shallowRef('')
const itemPage = shallowRef(1)
const itemSize = shallowRef(20)

const itemCols: OaCol<PayrollItemRow>[] = [
  { key: 'name', title: '名称', strong: true, filterType: 'text' },
  { key: 'category', title: '类别', type: 'badge', filterType: 'enum', text: (r) => r.categoryText, tone: (r) => itemCategoryBadge(r.category) },
  { key: 'valueKind', title: '计算类型', filterType: 'enum', text: (r) => r.valueKindText },
  { key: 'attrs', title: '计算属性', filterType: 'multi', filterValues: (r) => itemAttrsText(r).split(/[、,]/).filter((s) => s && s !== '—'), text: (r) => itemAttrsText(r) },
  { key: 'sortOrder', title: '排序', num: true, filterType: 'num' },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', text: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => toggleBadge(r.enabled) },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-44',
    acts: (r) => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'toggle', t: r.enabled ? '停用' : '启用', icon: r.enabled ? 'lock' : 'play', disabled: itemToggleBusy.value === r.id },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const itemFilter = useTableHeaderFilter<PayrollItemRow>(() => SAL_ITEMS, () => itemCols, {
  topFilterKey: () => itemKeyword.value,
})
const itemFiltered = computed(() => {
  const kw = itemKeyword.value.trim().toLowerCase()
  const base = itemFilter.filteredRows.value
  if (!kw) return base
  return base.filter((r) => `${r.name} ${r.valueKindText} ${r.categoryText}`.toLowerCase().includes(kw))
})
function clearItemFilter(): void {
  itemKeyword.value = ''
  itemFilter.resetAll()
  itemPage.value = 1
}

function rowId(r: { id: string }): string {
  return r.id
}

function onItemAct(row: PayrollItemRow, key: string): void {
  if (key === 'edit') openEditItem(row)
  else if (key === 'toggle') void toggleItem(row)
  else if (key === 'del') delItemTarget.value = row
}

/**
 * 视图层查询触发 (命名照 recruitment 的 runJobQuery / attendance 的 runRangeQuery 先例):
 * 竞态守卫不在视图层 —— IO 落台账的晚到响应丢弃在 data/payroll.ts 的 itemsSeq/templatesSeq,
 * 这里只管 busy 与读面失败提示。名字刻意不带 load/reload 前缀, 免得被 list-guard 当成 data 层 IO 函数。
 */
async function runItemsQuery(): Promise<void> {
  if (itemsBusy.value) return
  itemsBusy.value = true
  try {
    await loadPayrollItems()
  } catch (e) {
    toast(readFailText(e, '读取工资项目失败，请重试'), 'err')
  } finally {
    itemsBusy.value = false
  }
}

const itemModalOpen = ref(false)
const editItem = ref<PayrollItemRow | null>(null)
function openCreateItem(): void {
  editItem.value = null
  itemModalOpen.value = true
}
function openEditItem(row: PayrollItemRow): void {
  editItem.value = row
  itemModalOpen.value = true
}

const itemToggleBusy = ref('')
async function toggleItem(row: PayrollItemRow): Promise<void> {
  if (itemToggleBusy.value) return
  itemToggleBusy.value = row.id
  // 启停 = 行内徽标即时回显类动作, okMsg 刻意传空串 (红线 F2 豁免形态, 理由在此注释);
  // 回执按翻转后的真实状态在 act 内组句弹 toast (回传行来自后端, 不拿旧行取反猜), 失败仍由门面弹后端原句。
  await submitWithToast(async () => {
    const after = await togglePayrollItem(row.id)
    toast(after.enabled ? '工资项目已启用' : '工资项目已停用')
  }, '')
  itemToggleBusy.value = ''
}

const delItemTarget = ref<PayrollItemRow | null>(null)
const delItemBusy = ref(false)
async function confirmDeleteItem(): Promise<void> {
  const row = delItemTarget.value
  if (!row || delItemBusy.value) return
  delItemBusy.value = true
  if (await submitWithToast(() => deletePayrollItem(row.id), '工资项目已删除')) {
    delItemTarget.value = null
  }
  delItemBusy.value = false
}

// ──── 二级签 2: 计薪模板 (服务端分页 + 表头筛选) ────

const tplKeyword = shallowRef('')
const tplBusy = ref(false)

/** 模板列预览 (id → 项目名; 已删项目由 data 层给占位文案) */
function templateColsText(row: PayrollTemplateRow): string {
  return row.itemIds.length ? row.itemIds.map((id) => itemNameById(id)).join('、') : '—'
}

const tplCols: OaCol<PayrollTemplateRow>[] = [
  { key: 'name', title: '模板名称', strong: true, filterType: 'text' },
  { key: 'colCount', title: '列数', num: true, filterType: 'num', text: (r) => String(r.itemIds.length) },
  { key: 'cols', title: '列定义（按顺序）', filterType: 'multi', text: (r) => templateColsText(r), tdClass: 'max-w-[260px] truncate', tip: (r) => templateColsText(r) },
  { key: 'createdAt', title: '创建时间', filterType: 'date', text: (r) => r.createdAt || '—' },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-28',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const tplFilter = useServerTableFilter<PayrollTemplateRow>({
  cols: () => tplCols,
  total: () => SAL_TEMPLATES.total,
  topFilterKey: () => tplKeyword.value,
  immediate: false,
  loadPage: async (q) => {
    tplBusy.value = true
    try {
      await loadPayrollTemplates({
        keyword: tplKeyword.value,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      })
    } finally {
      tplBusy.value = false
    }
  },
  loadFacets: (colKey, kw, active) => queryPayrollTemplatesFacets(colKey, kw, active, tplKeyword.value),
  onError: (e) => toast(readFailText(e, '读取计薪模板失败，请重试'), 'err'),
})

function clearTplFilter(): void {
  tplKeyword.value = ''
  tplFilter.resetAll()
}

const tplModalOpen = ref(false)
const editTpl = ref<PayrollTemplateRow | null>(null)
function openCreateTpl(): void {
  editTpl.value = null
  tplModalOpen.value = true
}
function openEditTpl(row: PayrollTemplateRow): void {
  editTpl.value = row
  tplModalOpen.value = true
}

const delTplTarget = ref<PayrollTemplateRow | null>(null)
const delTplBusy = ref(false)
async function confirmDeleteTpl(): Promise<void> {
  const row = delTplTarget.value
  if (!row || delTplBusy.value) return
  delTplBusy.value = true
  if (await submitWithToast(() => deletePayrollTemplate(row.id), '计薪模板已删除')) {
    delTplTarget.value = null
  }
  delTplBusy.value = false
}

function onTplAct(row: PayrollTemplateRow, key: string): void {
  if (key === 'edit') openEditTpl(row)
  else if (key === 'del') delTplTarget.value = row
}

function openCreate(): void {
  if (props.active === 'items') openCreateItem()
  else if (props.active === 'templates') openCreateTpl()
}

const archivePanel = ref<PayrollArchiveHandle | null>(null)
function openArchiveFix(): void {
  archivePanel.value?.openFix()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (props.active === 'items') {
    return {
      searchEnabled: true,
      search: itemKeyword.value,
      searchPlaceholder: '搜索项目名称…',
      onUpdateSearch: (v) => { itemKeyword.value = v; itemPage.value = 1 },
      cols: itemCols,
      colFilters: itemFilter.colFilters.value,
      conflictCols: itemFilter.conflictCols.value,
      facetLoader: itemFilter.facetLoader,
      onUpdateColFilters: (next) => { itemFilter.colFilters.value = next; itemPage.value = 1 },
      onClearAll: clearItemFilter,
    }
  }
  if (props.active === 'templates') {
    return {
      searchEnabled: true,
      search: tplKeyword.value,
      searchPlaceholder: '搜索模板名称…',
      onUpdateSearch: (v) => { tplKeyword.value = v },
      cols: tplFilter.visibleCols.value,
      colFilters: tplFilter.colFilters.value,
      conflictCols: tplFilter.conflictCols.value,
      facetLoader: tplFilter.facetLoader,
      onUpdateColFilters: (next) => { tplFilter.colFilters.value = next },
      onClearAll: clearTplFilter,
    }
  }
  return null
}))

function reloadActive(): void {
  if (props.active === 'items') void runItemsQuery()
  else if (props.active === 'templates') void tplFilter.reload()
}
defineExpose({ reloadActive, openCreate, openArchiveFix })
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <OptionalPageTabs
      :enabled="!props.hideSubTabs"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="SUB_TABS"
      :active="props.active"
      bounded
      flush
      @select="emit('select', $event)"
    >
      <template v-if="props.active === 'items'">
        <ListPane
          v-model:search="itemKeyword"
          v-model:col-filters="itemFilter.colFilters.value"
          v-model:sort="itemFilter.sort.value"
          v-model:page="itemPage"
          v-model:page-size="itemSize"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜索项目名称…"
          :cols="itemCols"
          :rows="itemFiltered"
          :facet-loader="itemFilter.facetLoader"
          :conflict-cols="itemFilter.conflictCols.value"
          :filter-epoch="itemFilter.filterEpoch.value"
          :row-key="rowId"
          empty-text="还没有工资项目"
          @act="onItemAct"
          @reset="clearItemFilter"
        >
          <template #cell-name="{ row }">
            {{ row.name }}
            <span
              v-if="row.isSystem"
              class="badge info ml-1.5"
            >系统</span>
          </template>
        </ListPane>
      </template>

      <template v-else-if="props.active === 'templates'">
        <ListPane
          v-model:search="tplKeyword"
          v-model:col-filters="tplFilter.colFilters.value"
          v-model:sort="tplFilter.sort.value"
          v-model:page="tplFilter.page.value"
          v-model:page-size="tplFilter.pageSize.value"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜索模板名称…"
          :cols="tplFilter.visibleCols.value"
          :rows="SAL_TEMPLATES.rows"
          :total="SAL_TEMPLATES.total"
          :facet-loader="tplFilter.facetLoader"
          :conflict-cols="tplFilter.conflictCols.value"
          :filter-epoch="tplFilter.filterEpoch.value"
          :row-key="rowId"
          empty-text="该筛选下没有计薪模板"
          @act="onTplAct"
          @reset="clearTplFilter"
        />
      </template>

      <!-- ============ 二级签: 薪资设置 (考勤组单选 + 六项计薪规则, 按组 upsert; 面板自管数据) ============ -->
      <PayrollSettingsPanel
        v-else-if="props.active === 'settings'"
        :key="`settings-${props.epoch}`"
        :zone="props.zone"
      />

      <!-- ============ 二级签: 薪资档案 (面板自管数据, V151; 只挂档案一块, 二级签行归本面板) ============ -->
      <PayrollArchivePanel
        v-else-if="props.active === 'archives'"
        :key="`archives-${props.epoch}`"
        ref="archivePanel"
        view="archives"
      />
    </OptionalPageTabs>

    <!-- 弹窗 / 抽屉 / 确认 -->
    <PayrollItemModal
      v-model:open="itemModalOpen"
      :edit-row="editItem"
    />
    <PayrollTemplateModal
      v-model:open="tplModalOpen"
      :edit-row="editTpl"
    />
    <ConfirmBox
      v-if="delItemTarget"
      title="删除工资项目"
      :consequence="`将删除工资项目「${delItemTarget.name}」。`"
      ok-text="确认删除"
      :busy="delItemBusy"
      @close="delItemTarget = null"
      @ok="confirmDeleteItem"
    />
    <ConfirmBox
      v-if="delTplTarget"
      title="删除计薪模板"
      :consequence="`将删除计薪模板「${delTplTarget.name}」。`"
      ok-text="确认删除"
      :busy="delTplBusy"
      @close="delTplTarget = null"
      @ok="confirmDeleteTpl"
    />
  </div>
</template>
