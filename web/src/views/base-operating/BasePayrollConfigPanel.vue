<script setup lang="ts">
// 基地薪酬·配置与设置面板 (V463 ticket 07):
// 支持本基地薪资项目（含只读基地项目绩效/个税/补贴/扣款）、计薪模板与纯基地考勤组薪资设置。
import { computed, reactive, shallowRef, watch } from 'vue'
import { Plus, Save } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  BASE_PAYROLL_ATT_GROUP_OPTS,
  BASE_PAYROLL_ITEMS,
  BASE_PAYROLL_TEMPLATES,
  BASE_PAYROLL_TEMPLATE_OPTS,
  deleteBasePayrollItem,
  deleteBasePayrollTemplate,
  fetchBasePayrollGroupConfig,
  loadBasePayrollAttGroupOptions,
  loadBasePayrollItems,
  loadBasePayrollTemplateOptions,
  loadBasePayrollTemplates,
  queryBasePayrollTemplatesFacets,
  saveBasePayrollGroup,
  saveBasePayrollItem,
  saveBasePayrollTemplate,
  toggleBasePayrollItem,
  type BasePayrollItem,
  type BasePayrollTemplate,
} from '@/data/baseOperatingPayroll'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

const props = defineProps<{ baseId: string; mode: 'items' | 'templates' | 'settings' }>()

const busy = shallowRef(false)
const itemKeyword = shallowRef('')
const itemPage = shallowRef(1)
const itemPageSize = shallowRef(50)
const tplKeyword = shallowRef('')
const itemDrawerOpen = shallowRef(false)
const tplDrawerOpen = shallowRef(false)
const deleteTarget = shallowRef<{ kind: 'item' | 'tpl'; id: string; name: string } | null>(null)

const itemForm = reactive({
  id: '',
  name: '',
  category: '1',
  fixedValueMode: '2',
  sortOrder: 50,
  defaultAmount: 0,
  includeGross: true,
  taxable: true,
  includeNet: true,
  includeCost: false,
})
const { isDirty: itemDirty } = useFormDirty(itemForm, itemDrawerOpen)
const resetItemForm = useResetOnOpen(itemDrawerOpen, () => {
  Object.assign(itemForm, {
    id: '', name: '', category: '1', fixedValueMode: '2', sortOrder: 50,
    defaultAmount: 0, includeGross: true, taxable: true, includeNet: true, includeCost: false,
  })
})

const tplForm = reactive<{ id: string; name: string; itemIds: string[] }>({
  id: '', name: '', itemIds: [],
})
const { isDirty: tplDirty } = useFormDirty(tplForm, tplDrawerOpen)
const resetTplForm = useResetOnOpen(tplDrawerOpen, () => {
  Object.assign(tplForm, { id: '', name: '', itemIds: [] })
})

const selectedAttGroupId = shallowRef('')
const groupForm = reactive({
  templateId: '',
  payDay: 15,
  periodStartDay: 1,
  periodEndDay: 31,
  customDays: 21.75,
  formalAdjustMode: 1,
})

const attGroupOpts = computed(() => [
  { v: '', t: '请选择基地考勤组' },
  ...BASE_PAYROLL_ATT_GROUP_OPTS.map((g) => ({ v: g.id, t: g.enabled ? g.name : `${g.name}（停用）` })),
])
const tplSelectOpts = computed(() => [
  { v: '', t: '请选择计薪模板' },
  ...BASE_PAYROLL_TEMPLATE_OPTS.map((t) => ({ v: t.id, t: t.name })),
])
const itemNameMap = computed(() => new Map(BASE_PAYROLL_ITEMS.map((i) => [i.id, i.name])))

const itemCols: OaCol<BasePayrollItem>[] = [
  { key: 'name', title: '项目名称', strong: true, filterType: 'text' },
  { key: 'categoryText', title: '类别', width: 'w-[100px]', filterType: 'enum' },
  {
    key: 'valueKindText',
    title: '计算/维护方式',
    filterType: 'enum',
    text: (r) => `${r.valueKindText}${r.valueKind === 1 ? ` · ${r.fixedValueModeText}` : ''}`,
  },
  { key: 'defaultAmount', title: '默认金额', num: true, filterType: 'num', text: (r) => money(r.defaultAmount ?? 0) },
  {
    key: 'enabled',
    title: '状态',
    type: 'badge',
    filterType: 'enum',
    text: (r) => (r.enabled ? '启用' : '停用'),
    tone: (r) => (r.enabled ? 'up' : 'mute'),
  },
  {
    key: 'actions',
    title: '操作',
    type: 'actions',
    acts: (r) => [
      { k: 'toggle', t: r.enabled ? '停用' : '启用', icon: r.enabled ? 'lock' : 'unlock' },
      ...(!r.isSystem
        ? [
            { k: 'edit', t: '编辑', icon: 'pencil' as const },
            { k: 'del', t: '删除', icon: 'trash' as const, danger: true },
          ]
        : []),
    ],
  },
]

const tplCols: OaCol<BasePayrollTemplate>[] = [
  { key: 'name', title: '模板名称', strong: true, width: 'w-[200px]', filterType: 'text' },
  { key: 'itemIds', title: '包含项目', filterType: 'multi', filterValues: (r) => r.itemIds.map((id) => itemNameMap.value.get(id) ?? id), text: (r) => r.itemIds.map((id) => itemNameMap.value.get(id) ?? id).join('、') },
  { key: 'createdAt', title: '创建时间', width: 'w-[170px]', filterType: 'date' },
  {
    key: 'actions',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const itemFilter = useTableHeaderFilter<BasePayrollItem>(() => BASE_PAYROLL_ITEMS, () => itemCols, {
  topFilterKey: () => `${props.baseId}|${itemKeyword.value}`,
})
const filteredItems = computed(() => {
  const kw = itemKeyword.value.trim().toLowerCase()
  const base = itemFilter.filteredRows.value
  if (!kw) return base
  return base.filter((r) => `${r.name} ${r.categoryText} ${r.valueKindText}`.toLowerCase().includes(kw))
})
function clearItemFilters(): void {
  itemKeyword.value = ''
  itemFilter.resetAll()
  itemPage.value = 1
}

const tplFilter = useServerTableFilter<BasePayrollTemplate>({
  cols: () => tplCols,
  total: () => BASE_PAYROLL_TEMPLATES.total,
  topFilterKey: () => `${props.baseId}|${tplKeyword.value}`,
  initialPageSize: 50,
  immediate: false,
  loadPage: async (q) => {
    if (!props.baseId) return
    await loadBasePayrollTemplates(props.baseId, tplKeyword.value, q.page, q.pageSize, q.colFilters, q.sort)
  },
  loadFacets: (colKey, kw, active) => queryBasePayrollTemplatesFacets(props.baseId, colKey, kw, active, tplKeyword.value),
})
function clearTplFilters(): void {
  tplKeyword.value = ''
  tplFilter.resetAll()
}

function onItemAct(row: BasePayrollItem, key: string): void {
  if (key === 'toggle') void toggleItem(row)
  else if (key === 'edit') openEditItem(row)
  else if (key === 'del') deleteTarget.value = { kind: 'item', id: row.id, name: row.name }
}

function onTplAct(row: BasePayrollTemplate, key: string): void {
  if (key === 'edit') openEditTpl(row)
  else if (key === 'del') deleteTarget.value = { kind: 'tpl', id: row.id, name: row.name }
}

async function reload(): Promise<void> {
  if (!props.baseId) return
  await readWithToast(async () => {
    await Promise.all([
      loadBasePayrollItems(props.baseId),
      tplFilter.reload(),
      loadBasePayrollTemplateOptions(props.baseId),
      loadBasePayrollAttGroupOptions(props.baseId),
    ])
    if (props.mode === 'settings' && !selectedAttGroupId.value && BASE_PAYROLL_ATT_GROUP_OPTS[0]) {
      await onSelectAttGroup(BASE_PAYROLL_ATT_GROUP_OPTS[0].id)
    }
  }, '读取基地薪酬配置失败')
}

watch(() => [props.baseId, props.mode] as const, () => {
  selectedAttGroupId.value = ''
  itemDrawerOpen.value = false
  tplDrawerOpen.value = false
  deleteTarget.value = null
  void reload()
}, { immediate: true })

function openNewItem(): void {
  resetItemForm()
  itemDrawerOpen.value = true
}

function openEditItem(item: BasePayrollItem): void {
  itemDrawerOpen.value = true
  Object.assign(itemForm, {
    id: item.id,
    name: item.name,
    category: String(item.category),
    fixedValueMode: String(item.fixedValueMode),
    sortOrder: item.sortOrder,
    defaultAmount: item.defaultAmount ?? 0,
    includeGross: item.includeGross,
    taxable: item.taxable,
    includeNet: item.includeNet,
    includeCost: item.includeCost,
  })
}

async function saveItem(): Promise<void> {
  if (!itemForm.name.trim()) {
    toast('请填写项目名称', 'err')
    return
  }
  busy.value = true
  const ok = await submitWithToast(() => saveBasePayrollItem(props.baseId, {
    id: itemForm.id || undefined,
    name: itemForm.name.trim(),
    category: Number(itemForm.category),
    valueKind: 1,
    fixedValueMode: Number(itemForm.fixedValueMode),
    sortOrder: Number(itemForm.sortOrder),
    defaultAmount: Number(itemForm.defaultAmount),
    includeGross: itemForm.includeGross,
    taxable: itemForm.taxable,
    includeNet: itemForm.includeNet,
    includeCost: itemForm.includeCost,
  }), '薪资项目已保存')
  busy.value = false
  if (ok) itemDrawerOpen.value = false
}

async function toggleItem(item: BasePayrollItem): Promise<void> {
  busy.value = true
  await submitWithToast(() => toggleBasePayrollItem(props.baseId, item.id), '') // 行内启停即时回显静默
  busy.value = false
}

function openNewTpl(): void {
  void loadBasePayrollItems(props.baseId).catch(() => {})
  resetTplForm()
  tplForm.itemIds = BASE_PAYROLL_ITEMS.filter((i) => i.enabled).map((i) => i.id)
  tplDrawerOpen.value = true
}

function openEditTpl(tpl: BasePayrollTemplate): void {
  void loadBasePayrollItems(props.baseId).catch(() => {})
  tplDrawerOpen.value = true
  Object.assign(tplForm, { id: tpl.id, name: tpl.name, itemIds: [...tpl.itemIds] })
}

function toggleTplItem(id: string): void {
  const idx = tplForm.itemIds.indexOf(id)
  if (idx >= 0) tplForm.itemIds.splice(idx, 1)
  else tplForm.itemIds.push(id)
}

async function saveTpl(): Promise<void> {
  if (!tplForm.name.trim() || !tplForm.itemIds.length) {
    toast('请填写模板名称并至少选择一项工资项目', 'err')
    return
  }
  busy.value = true
  const ok = await submitWithToast(() => saveBasePayrollTemplate(props.baseId, {
    id: tplForm.id || undefined,
    name: tplForm.name.trim(),
    itemIds: tplForm.itemIds,
  }), '计薪模板已保存')
  busy.value = false
  if (ok) tplDrawerOpen.value = false
}

async function runDelete(): Promise<void> {
  const target = deleteTarget.value
  if (!target) return
  busy.value = true
  const ok = await submitWithToast(
    () => (target.kind === 'item'
      ? deleteBasePayrollItem(props.baseId, target.id)
      : deleteBasePayrollTemplate(props.baseId, target.id)),
    target.kind === 'item' ? '薪资项目已删除' : '计薪模板已删除',
  )
  busy.value = false
  if (ok) deleteTarget.value = null
}

async function onSelectAttGroup(attGroupId: string): Promise<void> {
  selectedAttGroupId.value = attGroupId
  Object.assign(groupForm, {
    templateId: BASE_PAYROLL_TEMPLATE_OPTS[0]?.id ?? '',
    payDay: 15, periodStartDay: 1, periodEndDay: 31, customDays: 21.75, formalAdjustMode: 1,
  })
  if (!attGroupId) return
  await readWithToast(async () => {
    const cfg = await fetchBasePayrollGroupConfig(props.baseId, attGroupId)
    if (cfg) {
      Object.assign(groupForm, {
        templateId: cfg.templateId,
        payDay: cfg.payDay,
        periodStartDay: cfg.periodStartDay,
        periodEndDay: cfg.periodEndDay,
        customDays: cfg.customDays,
        formalAdjustMode: cfg.formalAdjustMode,
      })
    }
  }, '读取薪资设置失败')
}

async function saveSettings(): Promise<void> {
  if (!selectedAttGroupId.value || !groupForm.templateId) {
    toast('请选择考勤组和适用模板', 'err')
    return
  }
  busy.value = true
  await submitWithToast(() => saveBasePayrollGroup(props.baseId, {
    attendanceGroupId: selectedAttGroupId.value,
    templateId: groupForm.templateId,
    payDay: Number(groupForm.payDay),
    periodStartDay: Number(groupForm.periodStartDay),
    periodEndDay: Number(groupForm.periodEndDay),
    customDays: Number(groupForm.customDays),
    formalAdjustMode: Number(groupForm.formalAdjustMode),
  }), '基地薪资设置已保存')
  busy.value = false
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (props.mode === 'items') {
    return {
      searchEnabled: true,
      search: itemKeyword.value,
      searchPlaceholder: '搜索项目名称…',
      onUpdateSearch: (v) => { itemKeyword.value = v },
      cols: itemCols,
      colFilters: itemFilter.colFilters.value,
      conflictCols: itemFilter.conflictCols.value,
      facetLoader: itemFilter.facetLoader,
      onUpdateColFilters: (next) => { itemFilter.colFilters.value = next },
      onClearAll: clearItemFilters,
    }
  }
  if (props.mode === 'templates') {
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
      onClearAll: clearTplFilters,
    }
  }
  return null
}))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (props.mode === 'items') {
    return [{ id: 'bo-pay-item-new', label: '新增项目', icon: Plus, primary: true, onClick: openNewItem }]
  }
  if (props.mode === 'templates') {
    return [{ id: 'bo-pay-tpl-new', label: '新增模板', icon: Plus, primary: true, onClick: openNewTpl }]
  }
  return []
}))
</script>

<template>
  <div class="flex flex-col gap-3 rounded-[10px] border border-line bg-panel p-4">
    <template v-if="mode === 'items'">
      <div class="flex items-center justify-between gap-2">
        <div class="text-[12.5px] text-ink-3">
          本基地独立维护薪资项目；「基本工资」用于个人定薪，「基地项目绩效」月度算薪只读，「个人所得税」「补贴」「扣款」支持手填与批量导入。
        </div>
        <button
          v-if="!hasTopbarActions"
          type="button"
          class="btn primary"
          @click="openNewItem"
        >
          <Plus class="h-4 w-4" />新增项目
        </button>
      </div>
      <ListPane
        v-model:search="itemKeyword"
        v-model:col-filters="itemFilter.colFilters.value"
        v-model:sort="itemFilter.sort.value"
        v-model:page="itemPage"
        v-model:page-size="itemPageSize"
        header-filter
        :search-enabled="!hasFilterRail"
        :hide-top-bar="hasFilterRail"
        search-placeholder="搜索项目名称…"
        :cols="itemCols"
        :rows="filteredItems"
        :facet-loader="itemFilter.facetLoader"
        :conflict-cols="itemFilter.conflictCols.value"
        :filter-epoch="itemFilter.filterEpoch.value"
        :row-key="(r: BasePayrollItem) => r.id"
        :cap="false"
        empty-text="暂无薪资项目"
        @reset="clearItemFilters"
        @act="onItemAct"
      >
        <template #cell-name="{ row }">
          <span class="font-medium text-ink">{{ row.name }}</span>
          <span
            v-if="row.isSystem"
            class="badge mute ml-1"
          >内置</span>
        </template>
      </ListPane>
    </template>

    <template v-else-if="mode === 'templates'">
      <div class="flex items-center justify-between gap-2">
        <div class="text-[12.5px] text-ink-3">
          配置本基地计薪模板，决定月度计薪单包含的工资列及顺序。
        </div>
        <button
          v-if="!hasTopbarActions"
          type="button"
          class="btn primary"
          @click="openNewTpl"
        >
          <Plus class="h-4 w-4" />新增模板
        </button>
      </div>
      <ListPane
        v-model:search="tplKeyword"
        v-model:col-filters="tplFilter.colFilters.value"
        v-model:sort="tplFilter.sort.value"
        v-model:page="tplFilter.page.value"
        v-model:page-size="tplFilter.pageSize.value"
        header-filter
        :search-enabled="!hasFilterRail"
        :hide-top-bar="hasFilterRail"
        search-placeholder="搜索模板名称…"
        :cols="tplFilter.visibleCols.value"
        :rows="BASE_PAYROLL_TEMPLATES.rows"
        :total="BASE_PAYROLL_TEMPLATES.total"
        :facet-loader="tplFilter.facetLoader"
        :conflict-cols="tplFilter.conflictCols.value"
        :filter-epoch="tplFilter.filterEpoch.value"
        :row-key="(r: BasePayrollTemplate) => r.id"
        :cap="false"
        empty-text="暂无计薪模板"
        @reset="clearTplFilters"
        @act="onTplAct"
      />
    </template>

    <template v-else>
      <div class="text-[12.5px] text-ink-3">
        为本基地纯净考勤组绑定适用计薪模板与发薪周期；仅完成配置的考勤组在整组封账后可执行月度算薪。
      </div>
      <div class="grid max-w-[680px] grid-cols-1 gap-3 sm:grid-cols-2">
        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">基地考勤组</label>
          <OaSelect
            class="w-full"
            size="md"
            :options="attGroupOpts"
            :model-value="selectedAttGroupId"
            @update:model-value="onSelectAttGroup"
          />
        </div>
        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">适用计薪模板</label>
          <OaSelect
            v-model="groupForm.templateId"
            class="w-full"
            size="md"
            :options="tplSelectOpts"
          />
        </div>
        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">发薪日（每月几号）</label>
          <input
            v-model.number="groupForm.payDay"
            type="number"
            min="1"
            max="31"
            class="inp w-full"
          >
        </div>
        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">月计薪天数</label>
          <input
            v-model.number="groupForm.customDays"
            type="number"
            step="0.25"
            min="1"
            max="31"
            class="inp w-full"
          >
        </div>
      </div>
      <div>
        <button
          type="button"
          class="btn primary"
          :disabled="busy || !selectedAttGroupId"
          @click="saveSettings"
        >
          <Save class="h-4 w-4" />保存薪资设置
        </button>
      </div>
    </template>

    <Drawer
      v-model:open="itemDrawerOpen"
      size="sm"
      :title="itemForm.id ? '编辑基地薪资项目' : '新增基地薪资项目'"
      :dirty="itemDirty"
      :busy="busy"
    >
      <div class="space-y-3">
        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">项目名称</label>
          <input
            v-model="itemForm.name"
            type="text"
            class="inp w-full"
            placeholder="例如：高温补贴、餐补、事假扣款"
          >
        </div>
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">收支类别</label>
            <OaSelect
              v-model="itemForm.category"
              class="w-full"
              size="md"
              :options="[{ v: '1', t: '应发项目' }, { v: '2', t: '扣款项目' }]"
            />
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">维护口径</label>
            <OaSelect
              v-model="itemForm.fixedValueMode"
              class="w-full"
              size="md"
              :options="[{ v: '1', t: '个人定薪基准' }, { v: '2', t: '月度手填/导入' }]"
            />
          </div>
        </div>
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">默认金额</label>
            <input
              v-model.number="itemForm.defaultAmount"
              type="number"
              min="0"
              step="0.01"
              class="inp w-full"
            >
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">排序</label>
            <input
              v-model.number="itemForm.sortOrder"
              type="number"
              min="0"
              max="9999"
              class="inp w-full"
            >
          </div>
        </div>
        <div class="flex flex-wrap gap-4 pt-1 text-[12.5px] text-ink-2">
          <label class="inline-flex items-center gap-1.5">
            <input
              v-model="itemForm.includeGross"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >参与应发
          </label>
          <label class="inline-flex items-center gap-1.5">
            <input
              v-model="itemForm.taxable"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >计税
          </label>
          <label class="inline-flex items-center gap-1.5">
            <input
              v-model="itemForm.includeNet"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >参与实发
          </label>
        </div>
      </div>
      <template #footer>
        <button
          type="button"
          class="btn"
          @click="itemDrawerOpen = false"
        >
          取消
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="busy"
          @click="saveItem"
        >
          保存
        </button>
      </template>
    </Drawer>

    <Drawer
      v-model:open="tplDrawerOpen"
      size="sm"
      :title="tplForm.id ? '编辑基地计薪模板' : '新增基地计薪模板'"
      :dirty="tplDirty"
      :busy="busy"
    >
      <div class="space-y-3">
        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">模板名称</label>
          <input
            v-model="tplForm.name"
            type="text"
            class="inp w-full"
            placeholder="例如：基地月度工资表"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-ink">包含项目（按勾选使用）</label>
          <div class="space-y-1.5 rounded-[10px] border border-line p-3">
            <label
              v-for="item in BASE_PAYROLL_ITEMS"
              :key="item.id"
              class="flex items-center justify-between text-[13px]"
            >
              <span class="inline-flex items-center gap-2">
                <input
                  type="checkbox"
                  class="h-4 w-4 accent-accent"
                  :checked="tplForm.itemIds.includes(item.id)"
                  @change="toggleTplItem(item.id)"
                >
                <span>{{ item.name }}</span>
              </span>
              <span class="text-[11.5px] text-ink-3">{{ item.categoryText }}</span>
            </label>
          </div>
        </div>
      </div>
      <template #footer>
        <button
          type="button"
          class="btn"
          @click="tplDrawerOpen = false"
        >
          取消
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="busy"
          @click="saveTpl"
        >
          保存
        </button>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="deleteTarget"
      :title="deleteTarget.kind === 'item' ? '确认删除薪资项目' : '确认删除计薪模板'"
      :consequence="`删除「${deleteTarget.name}」后将不可再引用，已被模板或薪资组引用的记录将被系统拦截。`"
      ok-text="确认删除"
      :busy="busy"
      @close="deleteTarget = null"
      @ok="runDelete"
    />
  </div>
</template>
