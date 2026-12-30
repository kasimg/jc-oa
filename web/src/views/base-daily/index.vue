<script setup lang="ts">
// 任务量填报 /base-daily — 基地经营任务员工自助一页闭环 (ADR-0017)
// 1) 仅承接基地经营任务 (OPERATING)，不展示已弃用的老基地任务（无保底量/超量词面）；
// 2) 上半区按日填报全部「进行中且当前在册」任务（默认今天，可切 <= 今天未量结历史日补填；
//    未填留空不提交，已填清空保存按 0 覆盖停报；已量结月提前置灰锁定）；
// 3) 下半区同页列出本人全部任务（含已退出/已完成/已终止历史只读核对），点详情看本人逐日明细、
//    修改/负责人代改留痕与历次量结快照；
// 4) 支持站内信深链 /base-daily?ym=yyyy-MM&taskId=xxx 直达对应月份并自动打开任务明细。
import { computed, reactive, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardCheck, Eye, History, Lock, RefreshCw, Save } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import OaDateField from '@/components/OaDateField.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PageHeader from '@/components/PageHeader.vue'
import {
  isDailyDirty,
  isValidReportDate,
  normalizeQtyText,
  parseDailyQty,
  validateDailyQty,
  ymOfDate,
} from '@/biz/baseDaily'
import {
  BASE_DAILY_BOOT_TAG,
  SELF_BASE_TASKS,
  loadSelfBaseTasks,
  myDailyOn,
  submitSelfBaseDailies,
  type SelfBaseTaskRow,
} from '@/data/baseDaily'
import { opTaskStatusBadge } from '@/data/baseOperatingTasks'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { submitWithToast, toast } from '@/stores/toast'
import { todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'
import BaseDailyDetailDrawer from './BaseDailyDetailDrawer.vue'

const ROUTE_NAME = 'base-daily'
const route = useRoute()
const router = useRouter()

const todayStr = shallowRef(todayText())
const reportDate = shallowRef(todayText())
const loadedYm = shallowRef(ymOfDate(reportDate.value))
const loading = shallowRef(false)
const saving = shallowRef(false)
const reloadSeq = reqSeq()

/** 单日表单状态：key = taskId */
const draftInputs = reactive<Record<string, string>>({})
const baselineInputs = reactive<Record<string, string>>({})

/** 详情抽屉 */
const detailOpen = shallowRef(false)
const detailTaskId = shallowRef('')
const detailInitialDate = shallowRef('')

const selectedYm = computed(() => ymOfDate(reportDate.value) || loadedYm.value)
const dateInvalid = computed(() => !isValidReportDate(reportDate.value, todayStr.value))

const reportableTasks = computed(() => SELF_BASE_TASKS.filter((t) => t.canReport))
const detailTask = computed(() => SELF_BASE_TASKS.find((t) => t.taskId === detailTaskId.value) ?? null)
const historyKeyword = shallowRef('')
const historyPage = shallowRef(1)
const historyPageSize = shallowRef(20)
const historyBaseRows = computed(() => {
  const q = historyKeyword.value.trim()
  if (!q) return SELF_BASE_TASKS
  return SELF_BASE_TASKS.filter((r) =>
    r.title.includes(q) || r.projectName.includes(q) || r.projectCode.includes(q)
    || r.baseName.includes(q) || r.comboText.includes(q))
})

function syncDateInputs(): void {
  const date = reportDate.value
  for (const key of Object.keys(draftInputs)) delete draftInputs[key]
  for (const key of Object.keys(baselineInputs)) delete baselineInputs[key]
  for (const t of reportableTasks.value) {
    const existing = myDailyOn(t, date)
    const val = existing ? normalizeQtyText(existing.qty) : ''
    draftInputs[t.taskId] = val
    baselineInputs[t.taskId] = val
  }
}

async function reload(targetYm = selectedYm.value): Promise<void> {
  const seq = reloadSeq.next()
  loading.value = true
  try {
    const ok = await loadSelfBaseTasks(targetYm)
    if (!reloadSeq.isLatest(seq)) return
    if (ok) {
      const serverToday = SELF_BASE_TASKS[0]?.today
      if (serverToday) todayStr.value = serverToday
      loadedYm.value = targetYm
      syncDateInputs()
    }
  } finally {
    if (reloadSeq.isLatest(seq)) loading.value = false
  }
}

async function applyDeepLink(): Promise<void> {
  const qYm = String(route.query.ym ?? '').trim()
  const qTaskId = String(route.query.taskId ?? '').trim()
  if (/^\d{4}-\d{2}$/.test(qYm) && ymOfDate(reportDate.value) !== qYm) {
    const candidate = `${qYm}-01`
    reportDate.value = candidate <= todayStr.value ? candidate : todayStr.value
  }
  await reload(qYm && /^\d{4}-\d{2}$/.test(qYm) ? qYm : selectedYm.value)
  if (qTaskId) {
    const hit = SELF_BASE_TASKS.find((t) => t.taskId === qTaskId)
    if (hit) {
      detailTaskId.value = hit.taskId
      detailInitialDate.value = ''
      detailOpen.value = true
    } else {
      toast('未找到对应的基地经营任务，可能不在本人参与范围', 'err')
    }
    void router.replace({ query: {} })
  }
}

watch(reportDate, (nextDate) => {
  if (!nextDate || !/^\d{4}-\d{2}-\d{2}$/.test(nextDate)) return
  const nextYm = ymOfDate(nextDate)
  if (nextYm !== loadedYm.value) {
    void reload(nextYm)
  } else {
    syncDateInputs()
  }
})

const dirtyItems = computed(() =>
  reportableTasks.value
    .filter((t) => !t.monthSettled && isDailyDirty(draftInputs[t.taskId] ?? '', baselineInputs[t.taskId] ?? ''))
    .map((t) => ({
      task: t,
      input: draftInputs[t.taskId] ?? '',
      loaded: baselineInputs[t.taskId] ?? '',
    })),
)

function inputHint(t: SelfBaseTaskRow): { text: string; tone: 'mute' | 'warn' | 'up' } | null {
  if (t.monthSettled) {
    return {
      text: `${t.ym} 已量结（第 ${t.activeVersionNo ?? 1} 版），当前月份已锁定不可修改；如需调整请联系任务负责人解锁`,
      tone: 'up',
    }
  }
  const input = (draftInputs[t.taskId] ?? '').trim()
  const loaded = (baselineInputs[t.taskId] ?? '').trim()
  if (loaded !== '' && input === '') {
    return { text: `当天已有日报 ${loaded}，保存将按 0 覆盖（停报）`, tone: 'warn' }
  }
  if (loaded !== '' && isDailyDirty(input, loaded)) {
    return { text: `当天已有日报 ${loaded}，保存将覆盖为 ${normalizeQtyText(input) || input}`, tone: 'warn' }
  }
  if (loaded !== '') {
    return { text: `当日已报 ${loaded}`, tone: 'mute' }
  }
  return null
}

async function saveAll(): Promise<void> {
  if (saving.value) return
  if (dateInvalid.value) {
    toast('请选择有效日期（不能晚于今天）', 'err')
    return
  }
  const dirty = dirtyItems.value
  if (!dirty.length) return
  for (const item of dirty) {
    const issue = validateDailyQty(item.task.title, item.input)
    if (issue) {
      toast(issue, 'err')
      return
    }
  }
  saving.value = true
  const ok = await submitWithToast(
    () => submitSelfBaseDailies(
      reportDate.value,
      dirty.map((item) => ({
        taskId: item.task.taskId,
        taskTitle: item.task.title,
        qty: parseDailyQty(item.input),
        onSaved: () => {
          const normalized = item.input.trim() === '' ? '0' : normalizeQtyText(item.input)
          baselineInputs[item.task.taskId] = normalized
          draftInputs[item.task.taskId] = normalized
        },
      })),
    ),
    `已保存 ${dirty.length} 项任务日报`,
  )
  saving.value = false
  if (ok) {
    syncDateInputs()
  }
}

function openDetail(row: SelfBaseTaskRow, dateStr = ''): void {
  detailTaskId.value = row.taskId
  detailInitialDate.value = dateStr
  detailOpen.value = true
}

const historyCols: OaCol<SelfBaseTaskRow>[] = [
  { key: 'title', title: '任务 / 项目', strong: true, filterType: 'text', filterValue: (r) => r.title },
  { key: 'baseName', title: '基地', width: 'w-[130px]', filterType: 'enum', filterValue: (r) => r.baseName || '', text: (r) => r.baseName || '—' },
  { key: 'comboText', title: '计价组合', width: 'w-[150px]', filterType: 'enum', filterValue: (r) => r.comboText || '', text: (r) => r.comboText || '—' },
  {
    key: 'calcPerf',
    title: '绩效属性',
    width: 'w-[100px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => r.calcPerfText,
    text: (r) => r.calcPerfText,
    tone: (r) => (r.calcPerf ? 'up' : 'mute'),
  },
  { key: 'status', title: '状态与参与', width: 'w-[160px]', filterType: 'enum', filterValue: (r) => (r.activeInTask ? r.statusText : `${r.statusText}·已退出`) },
  {
    key: 'monthMyTotalQty',
    title: '本月本人已报',
    num: true,
    width: 'w-[120px]',
    filterType: 'num',
    filterValue: (r) => normalizeQtyText(r.monthMyTotalQty) || '0',
    sortValue: (r) => normalizeQtyText(r.monthMyTotalQty) || '0',
    text: (r) => normalizeQtyText(r.monthMyTotalQty) || '0',
  },
  { key: 'settleStatus', title: '本月量结', width: 'w-[150px]', filterType: 'enum', filterValue: (r) => (r.monthSettled ? '已量结' : '未量结') },
  {
    key: 'op',
    title: '操作',
    width: 'w-[100px]',
    type: 'actions',
    acts: (): OaRowAct[] => [{ k: 'detail', t: '查看明细', icon: 'eye' }],
  },
]

const historyFilter = useTableHeaderFilter<SelfBaseTaskRow>(() => historyBaseRows.value, () => historyCols)

function clearHistoryFilters(): void {
  historyKeyword.value = ''
  historyFilter.clearColFilters()
  historyPage.value = 1
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: historyKeyword.value,
  searchPlaceholder: '搜任务 / 项目 / 基地…',
  onUpdateSearch: (v) => { historyKeyword.value = v; historyPage.value = 1 },
  cols: historyCols,
  colFilters: historyFilter.colFilters.value,
  conflictCols: historyFilter.conflictCols.value,
  facetLoader: historyFilter.facetLoader,
  priorityCols: ['baseName', 'status', 'settleStatus'],
  onUpdateColFilters: (next) => { historyFilter.colFilters.value = next; historyPage.value = 1 },
  onClearAll: clearHistoryFilters,
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'base-daily-refresh',
    label: '刷新',
    icon: RefreshCw,
    disabled: loading.value,
    loading: loading.value,
    onClick: () => { void reload(selectedYm.value) },
  },
  {
    id: 'base-daily-save',
    label: dirtyItems.value.length > 0 ? `保存日报（${dirtyItems.value.length} 项改动）` : '保存日报',
    icon: Save,
    primary: true,
    disabled: saving.value || dateInvalid.value || dirtyItems.value.length === 0,
    loading: saving.value,
    onClick: () => { void saveAll() },
  },
]))

function onHistoryAct(row: SelfBaseTaskRow, key: string): void {
  if (key === 'detail') openDetail(row)
}

useKeepAliveRefresh(() => {
  void applyDeepLink()
})
useSelfQueryWatch(ROUTE_NAME, () => [route.query.ym, route.query.taskId], ([ym, taskId]) => {
  if (ym || taskId) void applyDeepLink()
})
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="任务量填报">
      <div class="flex items-center gap-2">
        <span class="text-[12.5px] text-ink-2">填报日期</span>
        <OaDateField
          v-model="reportDate"
          class="h-9 w-[150px] text-[13px]"
          :max="todayStr"
        />
      </div>
      <template v-if="!hasTopbarActions">
        <button
          class="btn"
          :disabled="loading"
          @click="reload(selectedYm)"
        >
          <RefreshCw
            class="h-4 w-4"
            :class="loading ? 'animate-spin' : ''"
          />刷新
        </button>
        <button
          class="btn primary"
          :disabled="saving || dateInvalid || dirtyItems.length === 0"
          @click="saveAll"
        >
          <Save class="h-4 w-4" />
          {{ dirtyItems.length > 0 ? `保存日报（${dirtyItems.length} 项改动）` : '保存日报' }}
        </button>
      </template>
    </PageHeader>

    <DataLoadBanner
      :tag="BASE_DAILY_BOOT_TAG"
      :retry="() => reload(selectedYm)"
    />

    <Banner
      v-if="dateInvalid"
      tone="down"
    >
      请选择有效的填报日期（不能晚于今天 {{ todayStr }}）
    </Banner>

    <div class="min-h-0 flex-1 space-y-4 overflow-y-auto pr-1">
      <!-- 主区：按日填报进行中且在册的基地经营任务 -->
      <section class="card card-pad flex min-h-0 flex-col space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <h2 class="m-0 text-[15px] font-bold text-ink">
              当日填报 · {{ reportDate }}
            </h2>
            <span class="badge mute">仅含进行中且在册的基地经营任务</span>
          </div>
          <span class="text-[12px] text-ink-3">
            未填留空不提交；已填清空保存按 0 覆盖（停报）；支持补填不晚于今天的未量结历史日
          </span>
        </div>

        <div
          v-if="!loading && reportableTasks.length === 0"
          class="rounded-[10px] border border-dashed border-line py-10 text-center"
        >
          <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
            <ClipboardCheck class="h-5 w-5 text-accent" />
          </div>
          <div class="mt-2.5 text-[13.5px] font-semibold text-ink">
            暂无可填报的基地经营任务
          </div>
          <p class="mt-1 text-[12.5px] text-ink-3">
            基地负责人或项目负责人将您加入进行中的基地经营任务后，即可在此按日填报产量
          </p>
        </div>

        <div
          v-else
          class="grid grid-cols-1 gap-3 lg:grid-cols-2"
        >
          <div
            v-for="t in reportableTasks"
            :key="t.taskId"
            class="rounded-[10px] border border-line bg-surface p-3.5"
            :class="t.monthSettled ? 'opacity-80' : ''"
          >
            <div class="flex items-start justify-between gap-2">
              <div class="min-w-0">
                <div class="flex flex-wrap items-center gap-1.5">
                  <span class="truncate text-[13.5px] font-semibold text-ink">{{ t.title }}</span>
                  <span
                    class="badge"
                    :class="t.calcPerf ? 'up' : 'mute'"
                  >{{ t.calcPerfText }}</span>
                </div>
                <div class="mt-1 text-[12px] text-ink-3">
                  {{ t.projectName }} · {{ t.baseName }}<span v-if="t.comboText"> · {{ t.comboText }}</span>
                </div>
              </div>
              <div class="flex shrink-0 items-center gap-1.5">
                <button
                  v-if="myDailyOn(t, reportDate)?.editCount"
                  class="btn xs"
                  type="button"
                  @click="openDetail(t, reportDate)"
                >
                  <History class="h-3.5 w-3.5" /> 留痕
                </button>
                <button
                  class="btn xs"
                  type="button"
                  @click="openDetail(t)"
                >
                  <Eye class="h-3.5 w-3.5" /> 明细
                </button>
              </div>
            </div>

            <div class="mt-3 flex flex-wrap items-center gap-3">
              <label class="text-[12.5px] font-medium text-ink-2">当日完成量</label>
              <input
                v-model="draftInputs[t.taskId]"
                type="number"
                step="0.01"
                min="0"
                class="inp h-9 w-[160px] text-[13px] tabular-nums"
                :disabled="t.monthSettled || saving"
                :placeholder="t.monthSettled ? '当月已量结锁定' : '留空不提交'"
              >
              <span class="text-[12px] text-ink-3">
                本月已报 <strong class="tabular-nums text-ink">{{ normalizeQtyText(t.monthMyTotalQty) || '0' }}</strong>
                <template v-if="t.estQty"> · 预估 {{ normalizeQtyText(t.estQty) }}</template>
              </span>
            </div>

            <div
              v-if="inputHint(t)"
              class="mt-2 flex items-center gap-1 text-[12px]"
              :class="inputHint(t)?.tone === 'warn' ? 'text-warn' : inputHint(t)?.tone === 'up' ? 'text-up' : 'text-ink-3'"
            >
              <Lock
                v-if="t.monthSettled"
                class="h-3.5 w-3.5 shrink-0"
              />
              <span>{{ inputHint(t)?.text }}</span>
            </div>
          </div>
        </div>
      </section>

      <!-- 核对区：我的全部任务与本人月度明细（含已退出/已完成/已终止历史只读） -->
      <section class="card card-pad flex min-h-0 flex-col space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h2 class="m-0 text-[15px] font-bold text-ink">
            我的任务与 {{ selectedYm }} 本人明细
          </h2>
          <span class="text-[12px] text-ink-3">
            包含已退出、已完成、已终止的历史任务（只读核对）；仅展示本人产量与本人量结结果
          </span>
        </div>

        <ListPane
          v-model:search="historyKeyword"
          v-model:page="historyPage"
          v-model:page-size="historyPageSize"
          v-model:col-filters="historyFilter.colFilters.value"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜任务 / 项目 / 基地…"
          :cols="historyCols"
          :rows="historyBaseRows"
          :row-key="(r: SelfBaseTaskRow) => r.taskId"
          :row-click="(r: SelfBaseTaskRow) => openDetail(r)"
          empty-text="暂无参与过的基地经营任务"
          @reset="clearHistoryFilters"
          @act="onHistoryAct"
        >
          <template #cell-title="{ row }">
            <div class="font-semibold text-ink">
              {{ row.title }}
            </div>
            <div class="text-[12px] text-ink-3">
              {{ row.projectName }}（{{ row.projectCode }}）
            </div>
          </template>
          <template #cell-status="{ row }">
            <div class="flex flex-wrap items-center gap-1">
              <span
                class="badge"
                :class="opTaskStatusBadge(row.status)"
              >{{ row.statusText }}</span>
              <span
                v-if="!row.activeInTask"
                class="badge mute"
              >已退出</span>
            </div>
          </template>
          <template #cell-settleStatus="{ row }">
            <span
              v-if="row.monthSettled"
              class="inline-flex items-center gap-1 text-[12.5px] font-medium text-up"
            >
              <Lock class="h-3.5 w-3.5" />
              已量结 v{{ row.activeVersionNo ?? 1 }}
            </span>
            <span
              v-else
              class="text-[12.5px] text-ink-3"
            >未量结</span>
          </template>
        </ListPane>
      </section>
    </div>

    <BaseDailyDetailDrawer
      v-model:open="detailOpen"
      :task="detailTask"
      :initial-date="detailInitialDate"
    />
  </div>
</template>
