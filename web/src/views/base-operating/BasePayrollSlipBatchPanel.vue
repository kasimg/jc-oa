<script setup lang="ts">
// 基地薪酬·电子工资条批面板 (V467 ticket 09):
// 按 (zone=2, base_id, 年, 月) 灵活选人建批（支持按考勤组一键快选或跨组/拆批自由勾选已封账人员），
// 按当前封账版本过滤防重，反封账重算重封后允许重发新版工资条；未发送可删，已发送不可删。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Check, Plus } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  BASE_SLIP_BATCHES,
  BASE_SLIP_CANDIDATES,
  createBaseSlipBatch,
  deleteBaseSlipBatch,
  fetchBaseSlipBatchDetail,
  handleBaseSlipFeedback,
  loadBaseSlipBatches,
  loadBaseSlipCandidates,
  queryBaseSlipBatchesFacets,
  sendBaseSlipBatch,
  type BasePayrollBatchCandidate,
  type BaseSlipBatchDetail,
  type BaseSlipBatchRow,
} from '@/data/baseOperatingPayrollBatches'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

const props = defineProps<{ baseId: string }>()

const now = new Date()
const keyword = shallowRef('')
const busy = shallowRef(false)

const createOpen = shallowRef(false)
const createForm = reactive({
  statYear: String(now.getFullYear()),
  statMonth: String(now.getMonth() + 1),
  name: '',
  remark: '',
  employeeIds: [] as string[],
})

const detailOpen = shallowRef(false)
const detail = ref<BaseSlipBatchDetail | null>(null)
const sendTarget = ref<BaseSlipBatchRow | null>(null)
const deleteTarget = ref<BaseSlipBatchRow | null>(null)

const { isDirty } = useFormDirty(createForm, createOpen)
useResetOnOpen(createOpen, () => {
  createForm.statYear = String(now.getFullYear())
  createForm.statMonth = String(now.getMonth() + 1)
  createForm.name = ''
  createForm.remark = ''
  createForm.employeeIds = []
  void reloadCandidates()
})

const yearOptions = computed(() => {
  const cur = now.getFullYear()
  return [cur - 1, cur, cur + 1].map((y) => ({ v: String(y), t: `${String(y)} 年` }))
})

const monthOptions = computed(() =>
  Array.from({ length: 12 }, (_, idx) => ({ v: String(idx + 1), t: `${String(idx + 1)} 月` })),
)

const cols: OaCol<BaseSlipBatchRow>[] = [
  { key: 'name', title: '批次名称', strong: true, filterType: 'text' },
  { key: 'period', title: '工资期间', filterType: 'month', text: (r) => `${String(r.statYear)} 年 ${String(r.statMonth)} 月` },
  { key: 'slipCount', title: '人数', num: true, filterType: 'num', text: (r) => String(r.slipCount) },
  { key: 'confirmedCount', title: '已确认', num: true, filterType: 'num', text: (r) => String(r.confirmedCount) },
  { key: 'disputedCount', title: '有异议', num: true, filterType: 'num', text: (r) => String(r.disputedCount) },
  {
    key: 'status',
    title: '状态',
    type: 'badge',
    filterType: 'enum',
    text: (r) => r.statusText || (r.status === 2 ? '已发送' : '未发送'),
    tone: (r) => (r.status === 2 ? 'up' : 'warn'),
  },
  { key: 'sentAt', title: '发送时间', filterType: 'date', text: (r) => r.sentAt || '—' },
  {
    key: 'actions',
    title: '操作',
    type: 'actions',
    acts: (r): OaRowAct[] => [
      { k: 'detail', t: '查看明细', icon: 'eye' },
      ...(r.status === 1
        ? [
            { k: 'send', t: '发送', icon: 'send' },
            { k: 'delete', t: '删除', icon: 'trash' },
          ] as OaRowAct[]
        : []),
    ],
  },
]

const groupSummaries = computed(() => {
  const map = new Map<string, { groupId: string; groupName: string; eligibleIds: string[] }>()
  for (const c of BASE_SLIP_CANDIDATES) {
    let entry = map.get(c.groupId)
    if (!entry) {
      entry = { groupId: c.groupId, groupName: c.groupName || `考勤组 ${c.groupId}`, eligibleIds: [] }
      map.set(c.groupId, entry)
    }
    if (c.eligible) entry.eligibleIds.push(c.employeeId)
  }
  return Array.from(map.values())
})

const eligibleCandidates = computed(() => BASE_SLIP_CANDIDATES.filter((c) => c.eligible))

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, seedLabels, resetAll,
} = useServerTableFilter<BaseSlipBatchRow>({
  cols: () => cols,
  total: () => BASE_SLIP_BATCHES.total,
  topFilterKey: () => `${props.baseId}|${keyword.value}`,
  immediate: true,
  loadPage: async (q) => {
    if (!props.baseId) return
    await loadBaseSlipBatches(props.baseId, {
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, active) => queryBaseSlipBatchesFacets(props.baseId, colKey, kw, active, keyword.value),
})

seedLabels('status', [['1', '未发送'], ['2', '已发送']] as const)

async function reloadCandidates(): Promise<void> {
  if (!props.baseId || !createOpen.value) return
  const yr = Number(createForm.statYear)
  const mo = Number(createForm.statMonth)
  if (!yr || !mo) return
  await loadBaseSlipCandidates(props.baseId, yr, mo).catch(() => {})
  const eligibleSet = new Set(eligibleCandidates.value.map((c) => c.employeeId))
  createForm.employeeIds = createForm.employeeIds.filter((id) => eligibleSet.has(id))
}

watch(() => [createForm.statYear, createForm.statMonth] as const, () => {
  if (createOpen.value) void reloadCandidates()
})

function resetFilters(): void {
  keyword.value = ''
  resetAll()
}

function toggleEmployee(c: BasePayrollBatchCandidate): void {
  if (!c.eligible) return
  const idx = createForm.employeeIds.indexOf(c.employeeId)
  if (idx >= 0) createForm.employeeIds.splice(idx, 1)
  else createForm.employeeIds.push(c.employeeId)
}

function selectGroup(groupId: string): void {
  const target = groupSummaries.value.find((g) => g.groupId === groupId)
  if (!target) return
  const merged = new Set([...createForm.employeeIds, ...target.eligibleIds])
  createForm.employeeIds = Array.from(merged)
}

function selectAllEligible(): void {
  createForm.employeeIds = eligibleCandidates.value.map((c) => c.employeeId)
}

function clearSelection(): void {
  createForm.employeeIds = []
}

async function submitCreate(): Promise<void> {
  if (createForm.employeeIds.length === 0) {
    toast('请至少选择一名可生成工资条的已封账员工', 'err')
    return
  }
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => createBaseSlipBatch(props.baseId, {
        statYear: Number(createForm.statYear),
        statMonth: Number(createForm.statMonth),
        name: createForm.name.trim() || undefined,
        employeeIds: [...createForm.employeeIds],
        remark: createForm.remark.trim() || undefined,
      }),
      '电子工资条批已创建',
    )
    if (ok) createOpen.value = false
  } finally {
    busy.value = false
  }
}

function onAct(row: BaseSlipBatchRow, key: string): void {
  if (key === 'detail') void openDetail(row.id)
  else if (key === 'send') sendTarget.value = row
  else if (key === 'delete') deleteTarget.value = row
}

async function openDetail(id: string): Promise<void> {
  busy.value = true
  try {
    await readWithToast(async () => {
      detail.value = await fetchBaseSlipBatchDetail(props.baseId, id)
      detailOpen.value = true
    }, '读取工资条批详情失败')
  } finally {
    busy.value = false
  }
}

async function confirmSend(): Promise<void> {
  const target = sendTarget.value
  if (!target) return
  busy.value = true
  try {
    const box: { count: number } = { count: 0 }
    const ok = await submitWithToast(async () => {
      box.count = await sendBaseSlipBatch(props.baseId, target.id)
    }, '电子工资条已发送')
    if (ok) {
      sendTarget.value = null
      toast(`电子工资条已发送，站内信送达 ${String(box.count)} 人`, 'ok')
    }
  } finally {
    busy.value = false
  }
}

async function confirmDelete(): Promise<void> {
  const target = deleteTarget.value
  if (!target) return
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => deleteBaseSlipBatch(props.baseId, target.id),
      '电子工资条批已删除',
    )
    if (ok) deleteTarget.value = null
  } finally {
    busy.value = false
  }
}

async function markFeedbackHandled(slipRowId: string): Promise<void> {
  if (!detail.value) return
  const currentId = detail.value.id
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => handleBaseSlipFeedback(props.baseId, slipRowId),
      '异议反馈已标记处理',
    )
    if (ok) {
      detail.value = await fetchBaseSlipBatchDetail(props.baseId, currentId)
    }
  } finally {
    busy.value = false
  }
}
watch(() => props.baseId, () => {
  createOpen.value = false
  detailOpen.value = false
  sendTarget.value = null
  deleteTarget.value = null
  detail.value = null
  createForm.employeeIds = []
})

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索批次名称…',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'bo-pay-slip-new',
    label: '新建工资条批',
    icon: Plus,
    primary: true,
    disabled: busy.value || !props.baseId,
    onClick: () => { createOpen.value = true },
  },
]))
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <div class="flex flex-wrap items-center justify-between gap-2 rounded-[10px] border border-line bg-panel px-4 py-3">
      <div class="text-[12px] text-ink-2">
        按「基地 + 年月」灵活选人或按考勤组快选建批；按当前封账版本防重，反封账重算重封后可重发新版工资条（员工端展示最新一条，历史保留）。
      </div>
      <button
        v-if="!hasTopbarActions"
        type="button"
        class="btn primary"
        :disabled="busy || !baseId"
        @click="createOpen = true"
      >
        <Plus class="h-3.5 w-3.5" />新建工资条批
      </button>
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
      search-placeholder="搜索批次名称…"
      :cols="visibleCols"
      :rows="BASE_SLIP_BATCHES.rows"
      :total="BASE_SLIP_BATCHES.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BaseSlipBatchRow) => r.id"
      :cap="false"
      empty-text="暂无电子工资条批（仅在月度算薪封账锁定后可建批）。"
      @reset="resetFilters"
      @act="onAct"
    />

    <Drawer
      v-model:open="createOpen"
      size="lg"
      title="新建基地电子工资条批"
      :dirty="isDirty"
      :busy="busy"
    >
      <div class="space-y-4">
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[12px] font-medium text-ink-2">计薪年份</label>
            <OaSelect
              v-model="createForm.statYear"
              :options="yearOptions"
            />
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-medium text-ink-2">计薪月份</label>
            <OaSelect
              v-model="createForm.statMonth"
              :options="monthOptions"
            />
          </div>
        </div>

        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[12px] font-medium text-ink-2">批次名称（留空自动生成）</label>
            <input
              v-model="createForm.name"
              type="text"
              maxlength="50"
              class="inp w-full"
              placeholder="如：2026年11月工资条-第一批"
            >
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-medium text-ink-2">备注</label>
            <input
              v-model="createForm.remark"
              type="text"
              maxlength="200"
              class="inp w-full"
              placeholder="选填"
            >
          </div>
        </div>

        <div class="space-y-2 rounded-[10px] border border-line bg-surface-2/40 p-3">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <span class="text-[12.5px] font-medium text-ink">
              已封账候选人（已选 {{ createForm.employeeIds.length }} / 可选 {{ eligibleCandidates.length }} 人）
            </span>
            <div class="flex flex-wrap items-center gap-1.5">
              <button
                v-for="g in groupSummaries"
                :key="g.groupId"
                type="button"
                class="btn sm"
                :disabled="g.eligibleIds.length === 0"
                @click="selectGroup(g.groupId)"
              >
                快选：{{ g.groupName }} ({{ g.eligibleIds.length }})
              </button>
              <button
                type="button"
                class="btn sm"
                :disabled="eligibleCandidates.length === 0"
                @click="selectAllEligible"
              >
                全选可选
              </button>
              <button
                type="button"
                class="btn sm"
                :disabled="createForm.employeeIds.length === 0"
                @click="clearSelection"
              >
                清空
              </button>
            </div>
          </div>

          <div
            v-if="BASE_SLIP_CANDIDATES.length === 0"
            class="py-6 text-center text-[12.5px] text-ink-3"
          >
            该年月暂无已封账人员（需在月度算薪完成封账锁定）
          </div>

          <div
            v-else
            class="max-h-[340px] divide-y divide-line overflow-y-auto rounded-[8px] border border-line bg-panel"
          >
            <label
              v-for="c in BASE_SLIP_CANDIDATES"
              :key="c.employeeId"
              class="flex items-center justify-between gap-3 px-3 py-2 text-[12.5px]"
              :class="c.eligible ? 'cursor-pointer hover:bg-surface-2/50' : 'cursor-not-allowed bg-surface-2/30 opacity-65'"
            >
              <div class="flex items-center gap-2.5">
                <input
                  type="checkbox"
                  class="h-4 w-4 accent-accent rounded border-line"
                  :disabled="!c.eligible"
                  :checked="createForm.employeeIds.includes(c.employeeId)"
                  @change="toggleEmployee(c)"
                >
                <div>
                  <span class="font-medium text-ink">{{ c.employeeName }}</span>
                  <span
                    v-if="c.empNo"
                    class="ml-1.5 font-mono text-[11.5px] text-ink-3"
                  >{{ c.empNo }}</span>
                  <span class="ml-2 rounded bg-surface-2 px-1.5 py-0.5 text-[11px] text-ink-2">
                    {{ c.groupName }} · v{{ c.sealVersion }}
                  </span>
                </div>
              </div>
              <div class="flex items-center gap-3 text-right">
                <span class="tabular-nums font-medium text-ink">{{ money(c.netAmount) }}</span>
                <span
                  v-if="!c.eligible"
                  class="text-[11px] text-amber-700"
                >{{ c.ineligibleReason }}</span>
              </div>
            </label>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="btn"
            :disabled="busy"
            @click="createOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            class="btn primary"
            :disabled="busy || createForm.employeeIds.length === 0"
            @click="submitCreate"
          >
            <Check class="h-3.5 w-3.5" />{{ busy ? '创建中…' : '创建工资条批' }}
          </button>
        </div>
      </template>
    </Drawer>

    <Drawer
      v-model:open="detailOpen"
      size="lg"
      :title="`工资条批详情 · ${detail?.name ?? ''}`"
      :busy="busy"
    >
      <div
        v-if="detail"
        class="space-y-4"
      >
        <div class="grid grid-cols-4 gap-3 rounded-[10px] border border-line bg-surface-2/40 p-3 text-[12.5px]">
          <div>
            <div class="text-ink-3">
              实发合计
            </div>
            <div class="mt-0.5 font-semibold tabular-nums text-accent">
              {{ money(detail.statistics.netTotal) }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              已确认
            </div>
            <div class="mt-0.5 font-semibold text-up">
              {{ detail.statistics.confirmedCount }} 人
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              有异议
            </div>
            <div class="mt-0.5 font-semibold text-down">
              {{ detail.statistics.disputedCount }} 人
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              未确认
            </div>
            <div class="mt-0.5 font-semibold text-ink-2">
              {{ detail.statistics.unconfirmedCount }} 人
            </div>
          </div>
        </div>

        <div class="divide-y divide-line rounded-[10px] border border-line bg-panel">
          <div
            v-for="s in detail.slips"
            :key="s.id"
            class="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 text-[12.5px]"
          >
            <div>
              <span class="font-medium text-ink">{{ s.employeeName }}</span>
              <span class="ml-2 text-[11.5px] text-ink-3">{{ s.confirmStatusText }}</span>
              <div
                v-if="s.feedbackText"
                class="mt-1 text-[11.5px] text-down"
              >
                员工异议：{{ s.feedbackText }}
              </div>
            </div>
            <div class="flex items-center gap-3">
              <span class="tabular-nums text-ink-2">应发 {{ money(s.grossAmount) }}</span>
              <span class="tabular-nums text-ink-2">个税 {{ money(s.taxAmount) }}</span>
              <span class="tabular-nums font-semibold text-ink">实发 {{ money(s.netAmount) }}</span>
              <button
                v-if="s.confirmStatus === 2"
                type="button"
                class="btn sm"
                :disabled="busy"
                @click="markFeedbackHandled(s.id)"
              >
                标记已处理
              </button>
            </div>
          </div>
        </div>
      </div>
    </Drawer>

    <ConfirmBox
      v-if="sendTarget"
      :title="`发送「${sendTarget.name}」？`"
      consequence="发送后将向批内员工发送站内信通知（员工端展示最新一条工资条，历史记录保留）；已发送批次不可删除。"
      ok-text="确认发送"
      ok-variant="primary"
      :busy="busy"
      @close="sendTarget = null"
      @ok="confirmSend"
    />

    <ConfirmBox
      v-if="deleteTarget"
      :title="`删除「${deleteTarget.name}」？`"
      consequence="删除未发送工资条批后，批内人员在当前封账版本下可重新选入新批次。"
      ok-text="确认删除"
      :busy="busy"
      @close="deleteTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
