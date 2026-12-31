<script setup lang="ts">
// 日报页签 (月历行 + 提交/代改弹窗): 人×日一行单量 (V233 一任务一单位); 同天重填覆盖。
// 在册成员自填 (empId 空 = 自己), 任务负责人可代改 (empId 指定); 已点结月后端拒 BASE-1024。
// 刀3切片4: 卡头「填写日报」退役 (经 fill 把手进父页页头 #tab-actions), 手拼月份筛选行迁
// ListPane 筛选签 (月份控件走 #filter-ym 逃生舱 1:1, 换月即拉语义原样), 表格卡归 ListPane 壳。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useFormDirty } from '@/composables/useFormDirty'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { fetchBaseTaskDailies, saveBaseDaily, type BaseDailyRow, type BaseTaskDetail } from '@/data/base'
import { loadPersonCandidates, PERSON_ARCHIVE } from '@/data/personSource'
import { submitWithToast } from '@/stores/toast'
import { monthText, todayDate } from '@/utils/format'

const props = defineProps<{
  taskId: string
  detail: BaseTaskDetail | null
  canMember: boolean
  running: boolean
}>()
const emit = defineEmits<{ changed: [] }>()

const ym = shallowRef(monthText())
const keyword = shallowRef('')
const dailies = ref<BaseDailyRow[]>([]) // 数组保留 ref (深响应)
const loading = shallowRef(false)

/** 计价组合词面 (任务本体字段; 保底量随行展示) */
const comboText = computed(() => props.detail?.task.comboText ?? '')
const floorQty = computed(() => props.detail?.task.floorQty ?? '')

async function reload(): Promise<void> {
  if (loading.value) return
  loading.value = true
  dailies.value = await fetchBaseTaskDailies(props.taskId, ym.value)
  loading.value = false
}

watch(ym, () => void reload())
watch(() => props.taskId, () => void reload(), { immediate: true })

// ──── 提交/代改弹窗 ────
const editOpen = shallowRef(false)
const editBusy = shallowRef(false)
const editForm = reactive({
  empId: '',
  reportDate: todayDate(),
  qty: '',
})
const { isDirty: editDirty } = useFormDirty(editForm, editOpen)

const selfEmpId = computed(() => {
  // 自填人 = 会话人 (后端解析 empId 空 = 自己); 代改传目标人
  return editForm.empId
})

// ──── 列表 (表头合并排序筛选 + 月份切换) ────
const page = shallowRef(1)
const pageSize = shallowRef(20)

const dailyCols = computed<OaCol<BaseDailyRow>[]>(() => [
  { key: 'reportDate', title: '日期', width: 'w-[120px]', filterType: 'date', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'empName', title: '填报人', strong: true, filterType: 'enum' },
  {
    key: 'qty',
    title: `当日量${comboText.value ? ` (${comboText.value})` : ''}`,
    width: 'w-[160px]',
    num: true,
    filterType: 'num',
    filterValue: (d) => d.qty,
    sortValue: (d) => d.qty,
    tdClass: 'text-ink-2',
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[86px]',
    type: 'actions',
    acts: () => (props.running ? ([{ k: 'edit', t: '修改', icon: 'pencil' }] as OaRowAct[])  : []),
  },
])

const baseDailies = computed(() => {
  const q = keyword.value.trim()
  if (!q) return dailies.value
  return dailies.value.filter((d) => d.empName.includes(q) || d.reportDate.includes(q))
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseDailies.value, () => dailyCols.value, {
  topFilterKey: () => [ym.value, keyword.value],
})

function clearFilter(): void {
  keyword.value = ''
  clearColFilters()
  ym.value = monthText()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜填报人 / 日期…',
  onUpdateSearch: (v: string) => { keyword.value = v },
  sharedFilters: [
    {
      key: 'ym',
      label: '月份',
      kind: 'text',
      value: ym.value,
      placeholder: 'YYYY-MM',
      onUpdate: (v: string) => {
        if (/^\d{4}-\d{2}$/.test(v)) ym.value = v
      },
    },
  ],
  cols: dailyCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearFilter,
})))

/** 面板动作把手 (卡头退役, 刀3切片4): 「填写日报」钮住父页页头 #tab-actions, 直调本面板 openEdit 不经 emit */
export interface BaseDailiesHandle { fill(): void }
function fill(): void {
  openEdit()
}
defineExpose<BaseDailiesHandle>({ fill })

function onDailyAct(row: BaseDailyRow): void {
  openEdit(row)
}

function openEdit(row?: BaseDailyRow): void {
  editForm.empId = row?.empId ?? ''
  editForm.reportDate = row?.reportDate ?? todayDate()
  editForm.qty = row?.qty ?? ''
  editOpen.value = true
}

async function submitDaily(): Promise<void> {
  if (editBusy.value) return
  editBusy.value = true
  if (await submitWithToast(
    () => saveBaseDaily({
      taskId: props.taskId,
      empId: selfEmpId.value,
      reportDate: editForm.reportDate,
      qty: Number(editForm.qty || 0),
    }),
    '任务日报已提交',
  )) {
    editOpen.value = false
    await reload()
    emit('changed')
  }
  editBusy.value = false
}

// ──── 代改选人 (负责人用; 候选 = 人员候选单源档案域, 值 = 员工档案 id 同后端 empId) ────
// 原借 /directory 拉候选 (账号域 {username,displayName} 行, 无档案 id 与 name 键 → 候选全空白) 随 api 分层刀收编

// 代改对象下拉 (OaSelect 换装): 空值槽词面照原 option「自己」(= 不指定代改人), 候选 = 在册员工可搜索
const empSelectOpts = computed(() => [
  { v: '', t: '自己' },
  ...PERSON_ARCHIVE.map((e) => ({ v: e.employeeId, t: e.empName })),
])

// 打开即拉 (D4②): 别页会新增员工、本弹窗吃, 失败静默留旧名单
watch(editOpen, (v) => {
  if (v && props.canMember) void loadPersonCandidates().catch(() => {})
})
</script>

<template>
  <div>
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      :search-enabled="!hasFilterRail"
      search-placeholder="搜填报人 / 日期…"
      :cols="dailyCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :has-extra-active="ym !== monthText()"
      :row-key="(d: BaseDailyRow) => d.id"
      empty-text="本月还没有日报; 只有任务在册成员可以填写, 同天重填覆盖"
      @act="onDailyAct"
      @reset="clearFilter"
    >
      <template
        v-if="!hasFilterRail"
        #top-left
      >
        <OaDateField
          v-model="ym"
          kind="month"
          class="h-9 iw-m text-[13px]"
        />
      </template>
      <template #empty>
        <span v-if="!loading">本月还没有日报; 只有任务在册成员可以填写, 同天重填覆盖</span>
      </template>
    </ListPane>

    <!-- 提交/代改日报 -->
    <Drawer
      :open="editOpen"
      size="sm"
      title="任务日报"
      :dirty="editDirty"
      :busy="editBusy"
      @close="editOpen = false"
    >
      <template #subtitle>
        只填实际完成的量 (可超可欠, 以实际为准); 同天重填覆盖, 已点结月份后端会拒
      </template>
      <OaModalCard>
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField
            label="填报日期"
            required
          >
            <OaDateField
              v-model="editForm.reportDate"
              class="w-full"
            />
          </OaFormField>
          <OaFormField
            v-if="canMember"
            label="代改对象"
            hint="留空 = 自己"
          >
            <OaSelect
              v-model="editForm.empId"
              class="w-full"
              size="md"
              :options="empSelectOpts"
            />
          </OaFormField>
          <OaFormField
            label="完成量"
            :hint="comboText ? `${comboText}; 保底 ${floorQty}/日` : undefined"
            span="full"
          >
            <input
              v-model="editForm.qty"
              type="number"
              min="0"
              class="inp h-9 w-full text-[13px]"
              placeholder="0"
            >
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="editOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="editBusy"
            @click="submitDaily"
          >
            <Send class="mr-1 h-3.5 w-3.5" />{{ editBusy ? '提交中…' : '提交' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
