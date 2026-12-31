<script setup lang="ts">
// 基地内部结算月单列表面板 (V459 ticket 05):
// - 共用于「基地经营」侧 (/base-operating 内部结算页签) 与「项目详情」侧 (基地内部结算页签)
// - 支持按自然月、状态（未结算 / 已结算 0 元 / 已结算）与关键字筛选，点击行打开月单明细维护抽屉
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Plus } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import BaseInternalSettleDrawer from '@/components/BaseInternalSettleDrawer.vue'
import { moneyFormat } from '@/biz/money'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  INTERNAL_SETTLE_BOOT_TAG,
  INTERNAL_SETTLE_HEADERS,
  fetchInternalSettleOptions,
  internalSettleStatusBadge,
  loadInternalSettlements,
  type InternalSettleHeaderRow,
  type InternalSettleOptions,
} from '@/data/baseOperatingInternalSettle'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { monthText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  baseId?: string
  projectCode?: string
  /** 由父页统一接管顶栏动作（如项目详情页）时隐藏表内顶栏右侧按钮 */
  hideInlineAction?: boolean
}>()

const auth = useAuthStore()
const fKw = shallowRef('')
const fYm = shallowRef(monthText())
const busy = shallowRef(false)
const page = shallowRef(1)
const pageSize = shallowRef(20)
const reloadSeq = reqSeq()

const drawerOpen = shallowRef(false)
const selectedRow = ref<InternalSettleHeaderRow | null>(null)
const customPick = reactive({
  settlementId: '',
  projectCode: '',
  baseId: '',
  ym: '',
})

const pickerOpen = shallowRef(false)
const pickerOptions = ref<InternalSettleOptions>({ projects: [], bases: [], mountedDetails: [] })
const pickerForm = reactive({
  projectCode: '',
  baseId: '',
  ym: monthText(),
})
const { isDirty: pickerDirty } = useFormDirty(pickerForm, pickerOpen)
useResetOnOpen(pickerOpen, () => {
  pickerForm.projectCode = props.projectCode ?? ''
  pickerForm.baseId = props.baseId ?? ''
  pickerForm.ym = fYm.value || monthText()
})

const canOpenPicker = computed(() =>
  auth.hasAnyPoint([
    PT['baseoperating.task'],
    PT['project.price'],
    PT['project.party'],
    PT['settle.apply'],
    PT['settle.bizApprove'],
  ]),
)

const baseHeaders = computed(() => {
  const q = fKw.value.trim()
  if (!q) return INTERNAL_SETTLE_HEADERS
  return INTERNAL_SETTLE_HEADERS.filter((r) =>
    r.projectName.includes(q) || r.projectCode.includes(q) || r.baseName.includes(q))
})

const cols = computed<OaCol<InternalSettleHeaderRow>[]>(() => [
  ...(props.projectCode
    ? [{ key: 'baseName', title: '执行基地', strong: true, filterType: 'enum' } as OaCol<InternalSettleHeaderRow>]
    : [{ key: 'projectName', title: '所属项目', strong: true, filterType: 'text', text: (r) => `${r.projectName}（${r.projectCode}）` } as OaCol<InternalSettleHeaderRow>]),
  { key: 'attributionMonth', title: '归属月', width: 'w-[100px]', filterType: 'month', tdClass: 'tabular-nums text-ink-2' },
  { key: 'mountedCount', title: '挂载计价项', num: true, width: 'w-[100px]', filterType: 'num', filterValue: (r) => r.mountedCount, sortValue: (r) => r.mountedCount },
  { key: 'activeLineCount', title: '有效明细', num: true, width: 'w-[90px]', filterType: 'num', filterValue: (r) => r.activeLineCount, sortValue: (r) => r.activeLineCount },
  {
    key: 'amountTotal',
    title: '入账金额（元）',
    num: true,
    width: 'w-[130px]',
    strong: true,
    filterType: 'num',
    filterValue: (r) => r.amountTotal,
    sortValue: (r) => r.amountTotal,
    text: (r) => moneyFormat(r.amountTotal),
  },
  {
    key: 'status',
    title: '结算状态',
    width: 'w-[120px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => r.statusText,
    text: (r) => r.statusText,
    tone: (r) => internalSettleStatusBadge(r.status),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[110px]',
    type: 'actions',
    acts: (r) => [{ k: 'open', t: r.canEdit ? '维护明细' : '查看明细', icon: 'flag' }],
  },
])

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseHeaders.value, () => cols.value, {
  topFilterKey: () => [props.baseId, props.projectCode, fYm.value, fKw.value],
})

async function reload(): Promise<void> {
  if (!props.baseId && !props.projectCode) {
    INTERNAL_SETTLE_HEADERS.splice(0, INTERNAL_SETTLE_HEADERS.length)
    return
  }
  const my = reloadSeq.next()
  busy.value = true
  await loadInternalSettlements({
    baseId: props.baseId,
    projectCode: props.projectCode,
    ym: fYm.value || undefined,
  }).catch(() => {})
  if (reloadSeq.isLatest(my)) busy.value = false
}

watch([() => props.baseId, () => props.projectCode, fYm], () => {
  page.value = 1
  void reload()
}, { immediate: true })

function clearFilters(): void {
  fKw.value = ''
  clearColFilters()
}

function openDetail(row: InternalSettleHeaderRow): void {
  selectedRow.value = row
  customPick.settlementId = row.id ?? ''
  customPick.projectCode = row.projectCode
  customPick.baseId = row.baseId
  customPick.ym = row.attributionMonth
  drawerOpen.value = true
}

async function openCustomPicker(): Promise<void> {
  pickerForm.projectCode = props.projectCode ?? ''
  pickerForm.baseId = props.baseId ?? ''
  pickerForm.ym = fYm.value || monthText()
  pickerOpen.value = true
  const opts = await fetchInternalSettleOptions({
    baseId: props.baseId,
    projectCode: props.projectCode,
    ym: pickerForm.ym,
  }).catch(() => ({ projects: [], bases: [], mountedDetails: [] }))
  pickerOptions.value = opts
  if (!pickerForm.projectCode && opts.projects.length) {
    pickerForm.projectCode = opts.projects[0]?.code ?? ''
  }
  if (!pickerForm.baseId && opts.bases.length) {
    pickerForm.baseId = opts.bases[0]?.id ?? ''
  }
}

function confirmCustomPicker(): void {
  if (!pickerForm.projectCode || !pickerForm.baseId || !pickerForm.ym) return
  customPick.settlementId = ''
  customPick.projectCode = pickerForm.projectCode
  customPick.baseId = pickerForm.baseId
  customPick.ym = pickerForm.ym
  pickerOpen.value = false
  drawerOpen.value = true
}

const ownTopbar = !props.projectCode && !props.hideInlineAction
const hasTopbarActions = ownTopbar
  ? useTopbarActions(computed<TopbarActionItem[]>(() => (
    canOpenPicker.value
      ? [{
        id: 'bo-internal-settle-pick',
        label: '选择月份维护内部结算',
        icon: Plus,
        primary: true,
        onClick: () => { void openCustomPicker() },
      }]
      : []
  )))
  : false

export interface BaseInternalSettleHandle {
  reload(): Promise<void>
  openCustomPicker(): Promise<void>
}

defineExpose<BaseInternalSettleHandle>({ reload, openCustomPicker })
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <DataLoadBanner
      :tag="INTERNAL_SETTLE_BOOT_TAG"
      :retry="reload"
    />

    <ListPane
      v-model:search="fKw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      search-enabled
      search-placeholder="搜项目 / 基地…"
      :cols="cols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: InternalSettleHeaderRow) => r.id ?? `${r.projectId}-${r.baseId}-${r.attributionMonth}`"
      :row-click="openDetail"
      empty-text="暂无基地内部结算记录"
      @reset="clearFilters"
      @act="openDetail"
    >
      <template #top-left>
        <div class="flex items-center gap-2 text-[12.5px] text-ink-2">
          <span>归属月：</span>
          <OaDateField
            v-model="fYm"
            kind="month"
            class="h-9 w-[150px] text-[12.5px]"
          />
          <button
            v-if="fYm"
            class="btn sm"
            @click="fYm = ''"
          >
            全部月份
          </button>
        </div>
      </template>
      <template
        v-if="canOpenPicker && !hideInlineAction && !hasTopbarActions"
        #top-right
      >
        <button
          class="btn primary sm"
          @click="openCustomPicker"
        >
          <Plus class="h-3.5 w-3.5" /> 选择月份维护内部结算
        </button>
      </template>
      <template #empty>
        <span v-if="!busy">暂无符合条件的基地内部结算月单</span>
      </template>
    </ListPane>

    <BaseInternalSettleDrawer
      v-model:open="drawerOpen"
      :settlement-id="customPick.settlementId"
      :project-code="customPick.projectCode"
      :base-id="customPick.baseId"
      :ym="customPick.ym"
      @changed="reload"
    />

    <Drawer
      :open="pickerOpen"
      size="sm"
      title="选择项目 / 基地与归属月"
      :dirty="pickerDirty"
      @close="pickerOpen = false"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField
            v-if="!projectCode"
            label="项目"
          >
            <OaSelect
              v-model="pickerForm.projectCode"
              class="w-full"
              size="md"
              placeholder="选择已挂载本基地的项目"
              :options="pickerOptions.projects.map((p) => ({ v: p.code, t: `${p.name}（${p.code}）` }))"
            />
          </OaFormField>
          <OaFormField
            v-if="!baseId"
            label="执行基地"
          >
            <OaSelect
              v-model="pickerForm.baseId"
              class="w-full"
              size="md"
              placeholder="选择已挂载本项目的基地"
              :options="pickerOptions.bases.map((b) => ({ v: b.id, t: `${b.baseName}（${b.code}）` }))"
            />
          </OaFormField>
          <OaFormField label="归属自然月">
            <OaDateField
              v-model="pickerForm.ym"
              kind="month"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="pickerOpen = false"
          >
            取消
          </button>
          <button
            class="btn primary"
            :disabled="!pickerForm.projectCode || !pickerForm.baseId || !pickerForm.ym"
            @click="confirmCustomPicker"
          >
            进入月单明细
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
