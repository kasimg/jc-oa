<script setup lang="ts">
// 基地薪酬·个人定薪面板 (V463 ticket 07):
// 按本基地在职花名册维护与 Excel 批量导入个人定薪（绝不复制或引用总部定薪）。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Download, Trash2, Upload } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  BASE_PAYROLL_ARCHIVES,
  BASE_PAYROLL_ITEMS,
  deleteBasePayrollArchive,
  downloadBaseArchiveTemplate,
  fetchBasePayrollArchiveDetail,
  importBasePayrollArchives,
  loadBasePayrollArchives,
  loadBasePayrollItems,
  queryBasePayrollArchivesFacets,
  saveBasePayrollArchive,
  type BaseArchiveDetail,
  type BaseRosterArchiveRow,
} from '@/data/baseOperatingPayroll'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

const props = defineProps<{ baseId: string }>()

const keyword = shallowRef('')
const busy = shallowRef(false)
const editOpen = shallowRef(false)
const historyOpen = shallowRef(false)
const importDate = shallowRef('')
const fileInput = ref<HTMLInputElement | null>(null)
const detail = ref<BaseArchiveDetail | null>(null)

const form = reactive<{
  employeeId: string
  employeeName: string
  enableDate: string
  source: string
  reason: string
  remark: string
  amounts: Record<string, number>
}>({
  employeeId: '',
  employeeName: '',
  enableDate: new Date().toISOString().slice(0, 10),
  source: '1',
  reason: '',
  remark: '',
  amounts: {},
})

const { isDirty } = useFormDirty(form, editOpen)
useResetOnOpen(editOpen, () => {
  form.reason = ''
  form.remark = ''
})

const archiveBaseItems = computed(() =>
  BASE_PAYROLL_ITEMS.filter((i) => i.enabled && i.valueKind === 1 && i.fixedValueMode === 1),
)

const archiveCols = computed<OaCol<BaseRosterArchiveRow>[]>(() => [
  { key: 'empNo', title: '工号', width: 'w-[110px]', filterType: 'text', text: (r) => r.empNo || '—' },
  { key: 'employeeName', title: '姓名', strong: true, width: 'w-[120px]', filterType: 'text' },
  { key: 'deptName', title: '部门', filterType: 'enum', text: (r) => r.deptName || '—' },
  ...archiveBaseItems.value.map((item): OaCol<BaseRosterArchiveRow> => ({
    key: `item_${item.id}`,
    title: item.name,
    num: true,
    filterType: 'num',
    text: (r) => money(r.items.find((x) => x.itemId === item.id)?.amount ?? 0),
  })),
  { key: 'currentTotal', title: '合计标准', num: true, filterType: 'num', text: (r) => money(r.currentTotal) },
  { key: 'latestEnableDate', title: '生效日期', filterType: 'date', text: (r) => r.latestEnableDate || '未定薪' },
  { key: 'versionCount', title: '版本数', num: true, filterType: 'num', text: (r) => String(r.versionCount) },
  {
    key: 'actions',
    title: '操作',
    type: 'actions',
    acts: (r) => [
      { k: 'edit', t: r.versionCount > 0 ? '调薪' : '定薪', icon: 'pencil' },
      ...(r.versionCount > 0 ? [{ k: 'history', t: '历史', icon: 'list' as const }] : []),
    ],
  },
])

function onArchiveAct(row: BaseRosterArchiveRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'history') void openHistory(row)
}

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, resetAll,
} = useServerTableFilter<BaseRosterArchiveRow>({
  cols: () => archiveCols.value,
  total: () => BASE_PAYROLL_ARCHIVES.total,
  topFilterKey: () => `${props.baseId}|${keyword.value}`,
  immediate: true,
  loadPage: async (q) => {
    if (!props.baseId) return
    await readWithToast(async () => {
      await Promise.all([
        loadBasePayrollItems(props.baseId),
        loadBasePayrollArchives(props.baseId, keyword.value, q.page, q.pageSize, q.colFilters, q.sort),
      ])
    }, '读取个人定薪失败')
  },
  loadFacets: (colKey, kw, active) => queryBasePayrollArchivesFacets(props.baseId, colKey, kw, active, keyword.value),
})

function resetSearch(): void {
  keyword.value = ''
  resetAll()
}

function openEdit(row: BaseRosterArchiveRow): void {
  const nextAmounts: Record<string, number> = {}
  for (const item of archiveBaseItems.value) {
    const hit = row.items.find((x) => x.itemId === item.id)
    nextAmounts[item.id] = hit ? hit.amount : 0
  }
  Object.assign(form, {
    employeeId: row.employeeId,
    employeeName: row.employeeName,
    enableDate: new Date().toISOString().slice(0, 10),
    source: row.versionCount > 0 ? '2' : '1',
    reason: '',
    remark: '',
    amounts: nextAmounts,
  })
  editOpen.value = true
}

async function saveArchive(): Promise<void> {
  if (!form.employeeId || !form.enableDate) {
    toast('请填写生效日期', 'err')
    return
  }
  busy.value = true
  const ok = await submitWithToast(() => saveBasePayrollArchive(props.baseId, {
    employeeId: form.employeeId,
    enableDate: form.enableDate,
    source: Number(form.source),
    reason: form.reason,
    remark: form.remark,
    items: archiveBaseItems.value.map((it) => ({
      itemId: it.id,
      amount: Number(form.amounts[it.id] ?? 0),
    })),
  }), '个人定薪已保存')
  busy.value = false
  if (ok) editOpen.value = false
}

async function openHistory(row: BaseRosterArchiveRow): Promise<void> {
  historyOpen.value = true
  detail.value = null
  await readWithToast(async () => {
    detail.value = await fetchBasePayrollArchiveDetail(props.baseId, row.employeeId)
  }, '读取调薪历史失败')
}

async function removeVersion(versionId: string): Promise<void> {
  if (!detail.value) return
  busy.value = true
  const ok = await submitWithToast(() => deleteBasePayrollArchive(props.baseId, versionId), '定薪版本已删除')
  if (ok) {
    detail.value = await fetchBasePayrollArchiveDetail(props.baseId, detail.value.employeeId).catch(() => null)
  }
  busy.value = false
}

async function downloadTemplate(): Promise<void> {
  busy.value = true
  await submitWithToast(() => downloadBaseArchiveTemplate(props.baseId), '定薪导入模板已下载')
  busy.value = false
}

function triggerImport(): void {
  fileInput.value?.click()
}

async function onFileSelected(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  busy.value = true
  await submitWithToast(async () => {
    const res = await importBasePayrollArchives(props.baseId, importDate.value, file)
    if (!res.importedCount) throw new Error('未识别到可导入的数据行')
  }, '个人定薪已导入')
  busy.value = false
}

watch(() => props.baseId, () => {
  editOpen.value = false
  historyOpen.value = false
  detail.value = null
})

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜工号 / 姓名 / 部门…',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetSearch,
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'bo-pay-archive-tpl',
    label: '下载定薪模板',
    icon: Download,
    disabled: busy.value,
    onClick: () => { void downloadTemplate() },
  },
  {
    id: 'bo-pay-archive-import',
    label: 'Excel 导入定薪',
    icon: Upload,
    primary: true,
    disabled: busy.value,
    onClick: triggerImport,
  },
]))
</script>

<template>
  <div class="flex flex-col gap-3">
    <div class="flex flex-wrap items-center justify-between gap-2 rounded-[10px] border border-line bg-panel px-4 py-3">
      <div class="text-[12px] text-ink-3">
        列表按本基地当前在职花名册展示，独立维护本基地定薪档案，不引用总部历史定薪。
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <OaDateField
          v-model="importDate"
          class="w-[150px]"
          placeholder="默认生效日"
        />
        <template v-if="!hasTopbarActions">
          <button
            type="button"
            class="btn"
            :disabled="busy"
            @click="downloadTemplate"
          >
            <Download class="h-4 w-4" />下载定薪模板
          </button>
          <button
            type="button"
            class="btn primary"
            :disabled="busy"
            @click="triggerImport"
          >
            <Upload class="h-4 w-4" />Excel 导入定薪
          </button>
        </template>
        <input
          ref="fileInput"
          type="file"
          accept=".xlsx,.xls"
          class="hidden"
          @change="onFileSelected"
        >
      </div>
    </div>

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :search-enabled="!hasFilterRail"
      :hide-top-bar="hasFilterRail"
      search-placeholder="搜工号 / 姓名 / 部门…"
      :cols="visibleCols"
      :rows="BASE_PAYROLL_ARCHIVES.rows"
      :total="BASE_PAYROLL_ARCHIVES.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BaseRosterArchiveRow) => r.employeeId"
      :cap="false"
      empty-text="当前基地花名册暂无在职人员"
      @reset="resetSearch"
      @act="onArchiveAct"
    />

    <Drawer
      v-model:open="editOpen"
      size="sm"
      :title="`个人定薪 / 调薪 · ${form.employeeName}`"
      :dirty="isDirty"
      :busy="busy"
    >
      <div class="space-y-3">
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">生效日期</label>
            <OaDateField
              v-model="form.enableDate"
              class="w-full"
            />
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">变动类型</label>
            <OaSelect
              v-model="form.source"
              class="w-full"
              size="md"
              :options="[{ v: '1', t: '定薪' }, { v: '2', t: '调薪' }]"
            />
          </div>
        </div>
        <div
          v-for="item in archiveBaseItems"
          :key="item.id"
        >
          <label class="mb-1 block text-[12px] font-semibold text-ink">{{ item.name }}</label>
          <input
            v-model.number="form.amounts[item.id]"
            type="number"
            min="0"
            step="0.01"
            class="inp w-full"
          >
        </div>
        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">原因</label>
          <input
            v-model="form.reason"
            type="text"
            class="inp w-full"
            placeholder="选填"
          >
        </div>
      </div>
      <template #footer>
        <button
          type="button"
          class="btn"
          @click="editOpen = false"
        >
          取消
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="busy"
          @click="saveArchive"
        >
          保存定薪
        </button>
      </template>
    </Drawer>

    <Drawer
      v-model:open="historyOpen"
      size="md"
      :title="`定薪版本历史 · ${detail?.employeeName ?? ''}`"
    >
      <div
        v-if="!detail"
        class="py-6 text-center text-[13px] text-ink-3"
      >
        暂无记录
      </div>
      <div
        v-else
        class="space-y-3"
      >
        <div
          v-for="v in detail.versions"
          :key="v.id"
          class="rounded-[10px] border border-line p-3"
        >
          <div class="flex items-center justify-between">
            <div class="flex items-center gap-2 text-[13px]">
              <span class="font-semibold text-ink">{{ v.enableDate }}</span>
              <span class="badge info">{{ v.sourceText }}</span>
              <span class="font-semibold text-ink">{{ money(v.totalAmount) }}</span>
            </div>
            <button
              type="button"
              class="btn sm danger"
              :disabled="busy"
              @click="removeVersion(v.id)"
            >
              <Trash2 class="h-3.5 w-3.5" />
            </button>
          </div>
          <div class="mt-2 flex flex-wrap gap-3 text-[12px] text-ink-2">
            <span
              v-for="it in v.items"
              :key="it.itemId"
            >{{ it.itemName }}：{{ money(it.amount) }}</span>
          </div>
          <div
            v-if="v.reason"
            class="mt-1 text-[11.5px] text-ink-3"
          >
            原因：{{ v.reason }}
          </div>
        </div>
      </div>
    </Drawer>
  </div>
</template>
