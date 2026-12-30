<script setup lang="ts">
// 基地薪酬·工资发放批面板 (V467 ticket 09):
// - 核算权限 (canCreateDelete): 按 (zone=2, base_id, 年, 月) 灵活选人建批、逻辑删除未发放批释放人员、不可确认发放;
// - 出纳权限 (canConfirmPay): 查看发放批、导出打款清单 CSV、登记用户指定的实际发放日期并永久锁定批次;
// - 同员工同月硬限进入 1 张有效批；基地发薪不走本部 103 审批。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Check, CheckCircle2, Download, Lock, Plus } from 'lucide-vue-next'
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
  BASE_PAY_BATCHES,
  BASE_PAY_CANDIDATES,
  confirmBasePayBatch,
  createBasePayBatch,
  deleteBasePayBatch,
  exportBasePayBatchBankCsv,
  fetchBasePayBatchDetail,
  loadBasePayBatches,
  loadBasePayCandidates,
  queryBasePayBatchesFacets,
  type BasePayBatchDetail,
  type BasePayBatchRow,
  type BasePayrollBatchCandidate,
} from '@/data/baseOperatingPayrollBatches'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

const props = defineProps<{
  baseId: string
  canCreateDelete: boolean
  canConfirmPay: boolean
}>()

const now = new Date()
function todayIso(): string {
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${String(y)}-${m}-${d}`
}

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
const detail = ref<BasePayBatchDetail | null>(null)
const deleteTarget = ref<BasePayBatchRow | null>(null)
const confirmPayOpen = shallowRef(false)
const confirmPayTarget = ref<BasePayBatchRow | null>(null)
const confirmPayForm = reactive({ payDate: todayIso() })

const { isDirty: createDirty } = useFormDirty(createForm, createOpen)
const { isDirty: payDirty } = useFormDirty(confirmPayForm, confirmPayOpen)
useResetOnOpen(createOpen, () => {
  createForm.statYear = String(now.getFullYear())
  createForm.statMonth = String(now.getMonth() + 1)
  createForm.name = ''
  createForm.remark = ''
  createForm.employeeIds = []
  void reloadCandidates()
})
useResetOnOpen(confirmPayOpen, () => {
  confirmPayForm.payDate = todayIso()
})

const yearOptions = computed(() => {
  const cur = now.getFullYear()
  return [cur - 1, cur, cur + 1].map((y) => ({ v: String(y), t: `${String(y)} 年` }))
})

const monthOptions = computed(() =>
  Array.from({ length: 12 }, (_, idx) => ({ v: String(idx + 1), t: `${String(idx + 1)} 月` })),
)

const cols = computed<OaCol<BasePayBatchRow>[]>(() => [
  { key: 'name', title: '批次名称', strong: true, filterType: 'text' },
  { key: 'period', title: '发薪期间', filterType: 'month', text: (r) => `${String(r.statYear)} 年 ${String(r.statMonth)} 月` },
  { key: 'employeeCount', title: '人数', num: true, filterType: 'num', text: (r) => String(r.employeeCount) },
  { key: 'totalNet', title: '实发总额', num: true, filterType: 'num', strong: true, text: (r) => money(r.totalNet) },
  {
    key: 'status',
    title: '状态',
    type: 'badge',
    filterType: 'enum',
    text: (r) => r.statusText || (r.status === 3 ? '已发放' : '待发放'),
    tone: (r) => (r.status === 3 ? 'up' : 'warn'),
  },
  { key: 'payDate', title: '实际发放日期', filterType: 'date', text: (r) => r.payDate || '—' },
  {
    key: 'actions',
    title: '操作',
    type: 'actions',
    acts: (r): OaRowAct[] => {
      const acts: OaRowAct[] = [
        { k: 'detail', t: '查看明细', icon: 'eye' },
        { k: 'export', t: '导出打款清单', icon: 'download' },
      ]
      if (r.status === 1 && props.canConfirmPay) {
        acts.push({ k: 'confirm-pay', t: '确认发放', icon: 'check' })
      }
      if (r.status === 1 && props.canCreateDelete) {
        acts.push({ k: 'delete', t: '删除', icon: 'trash' })
      }
      return acts
    },
  },
])

const groupSummaries = computed(() => {
  const map = new Map<string, { groupId: string; groupName: string; eligibleIds: string[] }>()
  for (const c of BASE_PAY_CANDIDATES) {
    let entry = map.get(c.groupId)
    if (!entry) {
      entry = { groupId: c.groupId, groupName: c.groupName || `考勤组 ${c.groupId}`, eligibleIds: [] }
      map.set(c.groupId, entry)
    }
    if (c.eligible) entry.eligibleIds.push(c.employeeId)
  }
  return Array.from(map.values())
})

const eligibleCandidates = computed(() => BASE_PAY_CANDIDATES.filter((c) => c.eligible))

const selectedNetTotal = computed(() => {
  const selectedSet = new Set(createForm.employeeIds)
  return BASE_PAY_CANDIDATES
    .filter((c) => selectedSet.has(c.employeeId))
    .reduce((acc, c) => acc + c.netAmount, 0)
})

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, seedLabels, resetAll,
} = useServerTableFilter<BasePayBatchRow>({
  cols: () => cols.value,
  total: () => BASE_PAY_BATCHES.total,
  topFilterKey: () => `${props.baseId}|${keyword.value}`,
  immediate: true,
  loadPage: async (q) => {
    if (!props.baseId) return
    await loadBasePayBatches(props.baseId, {
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, active) => queryBasePayBatchesFacets(props.baseId, colKey, kw, active, keyword.value),
})

seedLabels('status', [['1', '待发放'], ['3', '已发放']] as const)

async function reloadCandidates(): Promise<void> {
  if (!props.baseId || !createOpen.value || !props.canCreateDelete) return
  const yr = Number(createForm.statYear)
  const mo = Number(createForm.statMonth)
  if (!yr || !mo) return
  await loadBasePayCandidates(props.baseId, yr, mo).catch(() => {})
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
  createForm.employeeIds = Array.from(new Set([...createForm.employeeIds, ...target.eligibleIds]))
}

function selectAllEligible(): void {
  createForm.employeeIds = eligibleCandidates.value.map((c) => c.employeeId)
}

function clearSelection(): void {
  createForm.employeeIds = []
}

async function submitCreate(): Promise<void> {
  if (createForm.employeeIds.length === 0) {
    toast('请至少选择一名可纳入发放批的已封账员工', 'err')
    return
  }
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => createBasePayBatch(props.baseId, {
        statYear: Number(createForm.statYear),
        statMonth: Number(createForm.statMonth),
        name: createForm.name.trim() || undefined,
        employeeIds: [...createForm.employeeIds],
        remark: createForm.remark.trim() || undefined,
      }),
      '工资发放批已创建',
    )
    if (ok) createOpen.value = false
  } finally {
    busy.value = false
  }
}

function onAct(row: BasePayBatchRow, key: string): void {
  if (key === 'detail') void openDetail(row.id)
  else if (key === 'export') void runExportCsv(row)
  else if (key === 'confirm-pay') openConfirmPay(row)
  else if (key === 'delete') deleteTarget.value = row
}

async function openDetail(id: string): Promise<void> {
  busy.value = true
  try {
    await readWithToast(async () => {
      detail.value = await fetchBasePayBatchDetail(props.baseId, id)
      detailOpen.value = true
    }, '读取工资发放批详情失败')
  } finally {
    busy.value = false
  }
}

async function runExportCsv(row: BasePayBatchRow): Promise<void> {
  busy.value = true
  try {
    const box: { res: { totalCount: number; missingCardCount: number } | null } = { res: null }
    const ok = await submitWithToast(async () => {
      box.res = await exportBasePayBatchBankCsv(props.baseId, row.id, row.name)
    }, '打款清单 CSV 已导出')
    if (ok && box.res && box.res.missingCardCount > 0) {
      toast(`共导出 ${String(box.res.totalCount)} 人，其中 ${String(box.res.missingCardCount)} 人缺少银行卡号`, 'ok')
    }
  } finally {
    busy.value = false
  }
}

function openConfirmPay(row: BasePayBatchRow): void {
  confirmPayTarget.value = row
  confirmPayForm.payDate = todayIso()
  confirmPayOpen.value = true
}

async function submitConfirmPay(): Promise<void> {
  const target = confirmPayTarget.value
  if (!target) return
  if (!confirmPayForm.payDate.trim()) {
    toast('请选择实际发放日期', 'err')
    return
  }
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => confirmBasePayBatch(props.baseId, target.id, confirmPayForm.payDate.trim()),
      '实际发放已确认并永久锁定',
    )
    if (ok) {
      confirmPayOpen.value = false
      confirmPayTarget.value = null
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
      () => deleteBasePayBatch(props.baseId, target.id),
      '工资发放批已删除，人员已释放',
    )
    if (ok) deleteTarget.value = null
  } finally {
    busy.value = false
  }
}
watch(() => props.baseId, () => {
  createOpen.value = false
  detailOpen.value = false
  confirmPayOpen.value = false
  confirmPayTarget.value = null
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

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => (
  props.canCreateDelete
    ? [{
        id: 'bo-pay-batch-new',
        label: '新建工资发放批',
        icon: Plus,
        primary: true,
        disabled: busy.value || !props.baseId,
        onClick: () => { createOpen.value = true },
      }]
    : []
)))
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <div class="flex flex-wrap items-center justify-between gap-2 rounded-[10px] border border-line bg-panel px-4 py-3">
      <div class="text-[12px] text-ink-2">
        同员工同月硬限进入 1 张有效发放批（防重发薪）；未确认发放前可逻辑删除释放人员。出纳确认实际发放后批次与金额快照永久锁定。
      </div>
      <button
        v-if="canCreateDelete && !hasTopbarActions"
        type="button"
        class="btn primary"
        :disabled="busy || !baseId"
        @click="createOpen = true"
      >
        <Plus class="h-3.5 w-3.5" />新建工资发放批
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
      :rows="BASE_PAY_BATCHES.rows"
      :total="BASE_PAY_BATCHES.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BasePayBatchRow) => r.id"
      :cap="false"
      empty-text="暂无工资发放批。"
      @reset="resetFilters"
      @act="onAct"
    />

    <Drawer
      v-model:open="createOpen"
      size="lg"
      title="新建基地工资发放批"
      :dirty="createDirty"
      :busy="busy"
    >
      <div class="space-y-4">
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[12px] font-medium text-ink-2">发放年份</label>
            <OaSelect
              v-model="createForm.statYear"
              :options="yearOptions"
            />
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-medium text-ink-2">发放月份</label>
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
              placeholder="如：2026年11月工资发放-第一批"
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
              已封账候选人（已选 {{ createForm.employeeIds.length }} 人 · 实发合计 {{ money(selectedNetTotal) }}）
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
            v-if="BASE_PAY_CANDIDATES.length === 0"
            class="py-6 text-center text-[12.5px] text-ink-3"
          >
            该年月暂无已封账人员（需在月度算薪完成封账锁定）
          </div>

          <div
            v-else
            class="max-h-[340px] divide-y divide-line overflow-y-auto rounded-[8px] border border-line bg-panel"
          >
            <label
              v-for="c in BASE_PAY_CANDIDATES"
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
                    {{ c.groupName }}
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
            <Check class="h-3.5 w-3.5" />{{ busy ? '创建中…' : '创建发放批' }}
          </button>
        </div>
      </template>
    </Drawer>

    <Drawer
      v-model:open="detailOpen"
      size="lg"
      :title="`工资发放批详情 · ${detail?.name ?? ''}`"
      :busy="busy"
    >
      <div
        v-if="detail"
        class="space-y-4"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2 text-[12.5px]">
            <span
              class="rounded-full px-2.5 py-0.5 text-[11.5px] font-medium"
              :class="detail.status === 3 ? 'bg-emerald-50 text-emerald-700' : 'bg-amber-50 text-amber-700'"
            >
              <Lock
                v-if="detail.status === 3"
                class="mr-1 inline h-3 w-3"
              />{{ detail.statusText }}
            </span>
            <span
              v-if="detail.payDate"
              class="text-ink-2"
            >实际发放日期：{{ detail.payDate }}</span>
          </div>
          <div class="flex items-center gap-2">
            <button
              type="button"
              class="btn sm"
              :disabled="busy"
              @click="runExportCsv({ id: detail.id, name: detail.name } as BasePayBatchRow)"
            >
              <Download class="h-3.5 w-3.5" />导出打款清单 CSV
            </button>
            <button
              v-if="detail.status === 1 && canConfirmPay"
              type="button"
              class="btn sm primary"
              :disabled="busy"
              @click="openConfirmPay({ id: detail.id, name: detail.name } as BasePayBatchRow)"
            >
              <CheckCircle2 class="h-3.5 w-3.5" />确认实际发放
            </button>
          </div>
        </div>

        <div class="grid grid-cols-3 gap-3 rounded-[10px] border border-line bg-surface-2/40 p-3 text-[12.5px]">
          <div>
            <div class="text-ink-3">
              本批实发合计
            </div>
            <div class="mt-0.5 font-semibold tabular-nums text-accent">
              {{ money(detail.statistics.batchNet) }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              当月剩余待发
            </div>
            <div class="mt-0.5 font-semibold tabular-nums text-ink">
              {{ money(detail.statistics.remainingNet) }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              当月已封账总计薪
            </div>
            <div class="mt-0.5 font-semibold tabular-nums text-ink-2">
              {{ money(detail.statistics.confirmedTotal) }}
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
              <span class="ml-2 text-[11.5px] text-ink-3">
                {{ s.bankName || '未填银行' }} · {{ s.wageCardNo || '未填卡号' }}
              </span>
            </div>
            <div class="flex items-center gap-3 tabular-nums">
              <span class="text-ink-2">应发 {{ money(s.grossAmount) }}</span>
              <span class="text-ink-2">个税 {{ money(s.taxAmount) }}</span>
              <span class="font-semibold text-ink">实发 {{ money(s.netPay) }}</span>
            </div>
          </div>
        </div>
      </div>
    </Drawer>

    <Drawer
      v-model:open="confirmPayOpen"
      size="sm"
      :title="`确认实际发放 · ${confirmPayTarget?.name ?? ''}`"
      :dirty="payDirty"
      :busy="busy"
    >
      <div class="space-y-4">
        <div class="rounded-[10px] border border-amber-300 bg-amber-50 p-3 text-[12.5px] text-amber-900">
          确认实际发放后，该批次及逐人金额、银行卡快照将永久锁定，不可修改或删除；批内员工所属考勤组当月将彻底禁止反封账。
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-medium text-ink">实际发放日期（必填）</label>
          <input
            v-model="confirmPayForm.payDate"
            type="date"
            class="inp w-full"
          >
        </div>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="btn"
            :disabled="busy"
            @click="confirmPayOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            class="btn primary"
            :disabled="busy || !confirmPayForm.payDate"
            @click="submitConfirmPay"
          >
            <CheckCircle2 class="h-3.5 w-3.5" />{{ busy ? '确认中…' : '确认已发放并锁定' }}
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="deleteTarget"
      :title="`删除「${deleteTarget.name}」？`"
      consequence="删除未发放工资批将逻辑删除批次并释放批内人员，释放后可重新建批或执行反封账。"
      ok-text="确认删除"
      :busy="busy"
      @close="deleteTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
