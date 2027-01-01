<script setup lang="ts">
// 任务量填报 — 本人任务只读详情抽屉 (ADR-0017)
// 展示本人任务概览、当月本人逐日明细（支持懒加载单格修改/负责人代改留痕）、历次量结版本与本人快照。
// 严格不含他人数据、不含保底量与超量词面。
import { computed, shallowRef, watch } from 'vue'
import { History, Lock } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  fetchSelfDailyLogs,
  type SelfBaseTaskRow,
  type SelfDailyRow,
  type SelfSettleDailyRow,
  type SelfSettleVersion,
} from '@/data/baseDaily'
import { opTaskStatusBadge, type OpDailyLogRow } from '@/data/baseOperatingTasks'
import { normalizeQtyText } from '@/biz/baseDaily'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  task: SelfBaseTaskRow | null
  initialDate?: string
}>()
const open = defineModel<boolean>('open', { default: false })

const selectedLogDate = shallowRef('')
const logs = shallowRef<OpDailyLogRow[]>([])
const logsLoading = shallowRef(false)
const logsErr = shallowRef('')
const logSeq = reqSeq()
const expandedVersionId = shallowRef('')

async function loadLogs(dateStr: string): Promise<void> {
  if (!props.task || !dateStr) return
  selectedLogDate.value = dateStr
  const my = logSeq.next()
  logsLoading.value = true
  logsErr.value = ''
  try {
    const data = await fetchSelfDailyLogs(props.task.taskId, dateStr)
    if (!logSeq.isLatest(my)) return
    logs.value = data
  } catch (e) {
    if (!logSeq.isLatest(my)) return
    logs.value = []
    logsErr.value = e instanceof Error && e.message ? e.message : '读取修改留痕失败'
  } finally {
    if (logSeq.isLatest(my)) logsLoading.value = false
  }
}

watch([open, () => props.task?.taskId] as const, ([isOpen]) => {
  if (!isOpen) return
  expandedVersionId.value = ''
  logs.value = []
  logsErr.value = ''
  const preferred = props.initialDate && props.task?.myDailies.some((d) => d.reportDate === props.initialDate)
    ? props.initialDate
    : ''
  if (preferred) {
    void loadLogs(preferred)
  } else {
    selectedLogDate.value = ''
  }
})

const dailyCols: OaCol<SelfDailyRow>[] = [
  { key: 'reportDate', title: '日期', width: 'w-[120px]', tdClass: 'tabular-nums text-ink-2' },
  {
    key: 'qty',
    title: '本人当日产量',
    num: true,
    width: 'w-[130px]',
    strong: true,
    text: (r) => normalizeQtyText(r.qty) || '0',
  },
  {
    key: 'editCount',
    title: '修改记录',
    width: 'w-[150px]',
    text: (r) => (r.editCount > 0 ? `${r.editCount} 条` : '—'),
  },
]

const snapshotCols: OaCol<SelfSettleDailyRow>[] = [
  { key: 'reportDate', title: '日期', width: 'w-[130px]', tdClass: 'tabular-nums text-ink-2' },
  {
    key: 'qty',
    title: '量结快照产量',
    num: true,
    width: 'w-[140px]',
    strong: true,
    text: (r) => normalizeQtyText(r.qty) || '0',
  },
]

const activeSettleText = computed(() => {
  const t = props.task
  if (!t || !t.monthSettled) return `${t?.ym ?? ''} 尚未量结`
  return `${t.ym} 已量结（第 ${t.activeVersionNo ?? 1} 版）`
})

function toggleVersion(v: SelfSettleVersion): void {
  expandedVersionId.value = expandedVersionId.value === v.id ? '' : v.id
}

function logChangeText(l: OpDailyLogRow): string {
  const oldVal = l.oldQty == null ? '首次填报' : normalizeQtyText(l.oldQty)
  const newVal = normalizeQtyText(l.newQty) || '0'
  return `${oldVal} → ${newVal}`
}
</script>

<template>
  <Drawer
    :open="open"
    size="lg"
    :title="task?.title ?? '任务明细与量结记录'"
    @close="open = false"
  >
    <template #subtitle>
      <div
        v-if="task"
        class="flex flex-wrap items-center gap-2 text-[12px] text-ink-2"
      >
        <span>{{ task.projectName }}（{{ task.projectCode }}）</span>
        <span>·</span>
        <span>{{ task.baseName }}</span>
        <span v-if="task.comboText">· {{ task.comboText }}</span>
        <span
          class="badge"
          :class="task.calcPerf ? 'up' : 'mute'"
        >{{ task.calcPerfText }}</span>
        <span
          class="badge"
          :class="opTaskStatusBadge(task.status)"
        >{{ task.statusText }}</span>
        <span
          v-if="!task.activeInTask"
          class="badge mute"
        >已退出（只读）</span>
      </div>
    </template>

    <div
      v-if="task"
      class="space-y-5"
    >
      <!-- 任务与当月本人汇总 -->
      <OaModalCard>
        <div class="grid grid-cols-2 gap-3 text-[12.5px] sm:grid-cols-4">
          <div>
            <div class="text-ink-3">
              任务负责人
            </div>
            <div class="mt-0.5 font-semibold text-ink">
              {{ task.leaderName || '未指定' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              我的参与区间
            </div>
            <div class="mt-0.5 font-semibold tabular-nums text-ink">
              {{ task.joinDate || '—' }} ~ {{ task.quitDate || '在册' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              {{ task.ym }} 本人已报合计
            </div>
            <div class="mt-0.5 font-semibold tabular-nums text-ink">
              {{ normalizeQtyText(task.monthMyTotalQty) || '0' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              量结状态
            </div>
            <div class="mt-0.5 flex items-center gap-1 font-semibold text-ink">
              <Lock
                v-if="task.monthSettled"
                class="h-3.5 w-3.5 text-up"
              />
              <span>{{ activeSettleText }}</span>
            </div>
          </div>
        </div>
      </OaModalCard>

      <!-- 当月本人逐日明细 -->
      <section class="space-y-2">
        <div class="flex items-center justify-between">
          <h3 class="m-0 text-[13.5px] font-semibold text-ink">
            {{ task.ym }} 本人逐日明细
          </h3>
          <span
            v-if="task.estQty"
            class="text-[12px] text-ink-3"
          >任务预估参考量：{{ normalizeQtyText(task.estQty) }}</span>
        </div>

        <OaTable
          :cols="dailyCols"
          :rows="task.myDailies"
          :page="1"
          :page-size="Math.max(1, task.myDailies.length)"
          :row-key="(r: SelfDailyRow) => r.reportDate"
          empty-text="该月暂无本人日报记录"
        >
          <template #cell-editCount="{ row }">
            <button
              class="inline-flex items-center gap-1 text-[12px] font-medium text-accent hover:underline"
              type="button"
              @click="loadLogs(row.reportDate)"
            >
              <History class="h-3.5 w-3.5" />
              {{ row.editCount > 0 ? `查看留痕 (${row.editCount})` : '查看留痕' }}
            </button>
          </template>
        </OaTable>

        <!-- 单格修改/负责人代改留痕 -->
        <OaModalCard
          v-if="selectedLogDate"
        >
          <div class="mb-2 flex items-center justify-between text-[12.5px]">
            <span class="font-semibold text-ink">{{ selectedLogDate }} 本人修改 / 代改留痕</span>
            <button
              class="text-ink-3 hover:text-ink"
              type="button"
              @click="selectedLogDate = ''"
            >
              收起
            </button>
          </div>
          <div
            v-if="logsLoading"
            class="py-3 text-[12px] text-ink-3"
          >
            留痕加载中…
          </div>
          <div
            v-else-if="logsErr"
            class="py-2 text-[12px] text-down"
          >
            {{ logsErr }}
          </div>
          <div
            v-else-if="!logs.length"
            class="py-2 text-[12px] text-ink-3"
          >
            该日期暂无修改记录
          </div>
          <ul
            v-else
            class="m-0 list-none space-y-1.5 p-0 text-[12.5px]"
          >
            <li
              v-for="l in logs"
              :key="l.id"
              class="flex flex-wrap items-center justify-between gap-2 rounded bg-panel-2/60 px-2.5 py-1.5"
            >
              <div class="flex items-center gap-2">
                <span class="font-semibold tabular-nums text-ink">{{ logChangeText(l) }}</span>
                <span
                  class="badge"
                  :class="l.selfFlag ? 'mute' : 'warn'"
                >{{ l.selfFlag ? '本人填报' : '负责人代改' }}</span>
              </div>
              <div class="text-[12px] text-ink-3">
                {{ l.operatorName || '—' }} · {{ l.createdAt }}
              </div>
            </li>
          </ul>
        </OaModalCard>
      </section>

      <!-- 历次量结版本与本人快照 -->
      <section class="space-y-2.5">
        <h3 class="m-0 text-[13.5px] font-semibold text-ink">
          历次量结记录（仅展示本人产量快照）
        </h3>
        <div
          v-if="!task.settles.length"
          class="rounded-[10px] border border-dashed border-line py-8 text-center text-[12.5px] text-ink-3"
        >
          暂无量结记录
        </div>
        <div
          v-for="sv in task.settles"
          :key="sv.id"
          class="rounded-[10px] border border-line-2 bg-bg"
        >
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-2.5 text-[12.5px]">
            <div class="flex flex-wrap items-center gap-2">
              <span class="font-semibold text-ink">{{ sv.ym }} · 第 {{ sv.versionNo }} 版</span>
              <span
                class="badge"
                :class="sv.status === 'ACTIVE' ? 'up' : 'mute'"
              >{{ sv.statusText }}</span>
              <span class="text-ink-3">{{ sv.settledName || '—' }} 量结于 {{ sv.settledAt || '—' }}</span>
            </div>
            <div class="flex items-center gap-2">
              <span class="tabular-nums text-ink">
                本人产量合计：<strong>{{ normalizeQtyText(sv.myTotalQty) || '0' }}</strong>
              </span>
              <button
                class="btn xs"
                type="button"
                @click="toggleVersion(sv)"
              >
                {{ expandedVersionId === sv.id ? '收起逐日快照' : `逐日快照 (${sv.myDailies.length})` }}
              </button>
            </div>
          </div>
          <div
            v-if="sv.status === 'UNLOCKED'"
            class="bg-panel-2/60 px-4 py-1.5 text-[12px] text-ink-3"
          >
            已由 {{ sv.unlockedName || '—' }} 于 {{ sv.unlockedAt || '—' }} 解锁{{ sv.unlockReason ? `（原因：${sv.unlockReason}）` : '' }}
          </div>
          <div
            v-if="expandedVersionId === sv.id"
            class="p-3"
          >
            <OaTable
              :cols="snapshotCols"
              :rows="sv.myDailies"
              :page="1"
              :page-size="Math.max(1, sv.myDailies.length)"
              :row-key="(d: SelfSettleDailyRow) => d.reportDate"
              empty-text="该版本中本人无产量记录"
            />
          </div>
        </div>
      </section>
    </div>
  </Drawer>
</template>
