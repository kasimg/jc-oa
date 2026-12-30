<script setup lang="ts">
// 基地经营任务 · 考勤日报核对与量结（清爽日历色块风 + 近满屏工作台矩阵）
// - 单行工具条（月份步进器 + 仅看差异 + 量结/解锁）+ 紧凑单行 KPI 摘要条（规则说明收进 ⓘ v-oa-tip）
// - 双列冻结（成员/考勤组 + 月总产量/出勤报天）+ 紧凑定宽日格横滚（修复差异柔黄底/锁定灰底）
// - 点格在工作台右侧滑出「单日核对处置栏」，保存后保持打开并支持上一处/下一处差异跳转
import { computed, shallowRef, watch } from 'vue'
import { Info, Lock, Unlock } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import MonthStepper from '@/components/MonthStepper.vue'
import BaseOperatingTaskReconSidePane from '@/components/BaseOperatingTaskReconSidePane.vue'
import { isWeekend, weekdayCharOf } from '@/data/attendanceconfig'
import {
  fetchOperatingTaskRecon,
  settleOperatingTask,
  unlockOperatingTask,
  type OpReconDayCell,
  type OpReconMember,
  type OperatingTaskRecon,
} from '@/data/baseOperatingTasks'
import { submitWithToast } from '@/stores/toast'
import { monthText, todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  taskId: string
}>()
const emit = defineEmits<{ changed: [] }>()

const today = todayText()
const ym = shallowRef(monthText())
const loading = shallowRef(false)
const loadErr = shallowRef('')
const recon = shallowRef<OperatingTaskRecon | null>(null)
const selectedKey = shallowRef('')
const seq = reqSeq()

async function reload(): Promise<void> {
  if (!props.taskId) return
  loading.value = true
  loadErr.value = ''
  const my = seq.next()
  try {
    const next = await fetchOperatingTaskRecon(props.taskId, ym.value)
    if (seq.isLatest(my)) recon.value = next
  } catch (e) {
    if (seq.isLatest(my)) {
      recon.value = null
      loadErr.value = e instanceof Error && e.message ? e.message : '读取核对数据失败'
    }
  }
  loading.value = false
}

watch([() => props.taskId, ym], () => {
  selectedKey.value = ''
  void reload()
}, { immediate: true })
defineExpose({ reload })

const onlyHighlight = shallowRef(false)
const allMembers = computed(() => recon.value?.members ?? [])
const diffMemberCount = computed(() => allMembers.value.filter((m) => m.hasDiscrepancy).length)
const visibleMembers = computed(() =>
  onlyHighlight.value ? allMembers.value.filter((m) => m.hasDiscrepancy) : allMembers.value)

const memberCellMap = computed(() => {
  const outer = new Map<string, Map<string, OpReconDayCell>>()
  for (const m of allMembers.value) {
    const inner = new Map<string, OpReconDayCell>()
    for (const c of m.cells) inner.set(c.date, c)
    outer.set(m.empId, inner)
  }
  return outer
})

function cellOf(empId: string, date: string): OpReconDayCell | undefined {
  return memberCellMap.value.get(empId)?.get(date)
}

/** 全部差异格（按成员 × 日期顺序，用于 KPI 计数与上一处/下一处差异跳转） */
const allDiffCells = computed<{ empId: string; date: string }[]>(() => {
  const out: { empId: string; date: string }[] = []
  const days = recon.value?.days ?? []
  for (const m of allMembers.value) {
    for (const d of days) {
      if (cellOf(m.empId, d)?.highlight) {
        out.push({ empId: m.empId, date: d })
      }
    }
  }
  return out
})

const diffCells = computed(() => {
  if (!onlyHighlight.value) return allDiffCells.value
  const visibleIds = new Set(visibleMembers.value.map((m) => m.empId))
  return allDiffCells.value.filter((x) => visibleIds.has(x.empId))
})

const totalDiffCount = computed(() => allDiffCells.value.length)

const statusInfo = computed(() => {
  const r = recon.value
  if (!r) return null
  if (r.settled) {
    return {
      tone: 'up',
      label: `已量结 · 第 ${r.activeVersionNo ?? 1} 版`,
      tip: `${r.ym} 已量结（当前生效第 ${r.activeVersionNo ?? 1} 版）；解锁可修改日报并重结，不影响其他月份。`,
    }
  }
  if (r.zeroQtyExempt) {
    return {
      tone: 'info',
      label: '零产量免量结',
      tip: `${r.ym} 当月零产量，免量结（默认按 0 计）；有需要也可手动量结。`,
    }
  }
  return {
    tone: 'warn',
    label: '尚未量结',
    tip: '非出勤日或未日结也可先填报，核对后直接量结，无需填写异常说明。',
  }
})

const gridStyle = computed(() => ({
  gridTemplateColumns: `156px 92px repeat(${recon.value?.days.length ?? 0}, 64px)`,
}))

function cellBgClass(c: OpReconDayCell): string {
  if (c.dailyLocked) return 'bg-panel-2/90 text-ink-2'
  if (c.highlight) return 'bg-warn-soft'
  return 'bg-transparent hover:bg-accent-soft/60'
}

function cellTip(m: OpReconMember, c: OpReconDayCell): string {
  if (c.discrepancyText) return `${m.empName} · ${c.date}：${c.discrepancyText}`
  const st = c.adjustValueText || c.attStatusText
  return `${m.empName} · ${c.date}${st ? ` · ${st}` : ''}${c.shiftName ? ` · ${c.shiftName}` : ''}`
}

// ──── 选中单格 → 右侧「单日核对处置栏」 ────
const activeTarget = computed<{ member: OpReconMember; cell: OpReconDayCell } | null>(() => {
  if (!selectedKey.value) return null
  const [empId, date] = selectedKey.value.split('|')
  if (!empId || !date) return null
  const member = allMembers.value.find((m) => m.empId === empId)
  const cell = member ? cellOf(empId, date) : undefined
  return member && cell ? { member, cell } : null
})

const activeDiffIndex = computed(() => {
  if (!selectedKey.value) return -1
  return diffCells.value.findIndex((x) => `${x.empId}|${x.date}` === selectedKey.value)
})

function selectCell(empId: string, date: string): void {
  selectedKey.value = `${empId}|${date}`
}

function navDiff(dir: -1 | 1): void {
  const list = diffCells.value
  if (!list.length) return
  const cur = activeDiffIndex.value
  const nextIdx = cur < 0
    ? (dir === 1 ? 0 : list.length - 1)
    : (cur + dir + list.length) % list.length
  const target = list[nextIdx]
  if (target) selectedKey.value = `${target.empId}|${target.date}`
}

async function onSideSaved(): Promise<void> {
  await reload()
  emit('changed')
}

// ──── 量结与解锁 ────
const settleBusy = shallowRef(false)
const unlockOpen = shallowRef(false)
const unlockReason = shallowRef('')
const unlockBusy = shallowRef(false)

async function doSettle(): Promise<void> {
  if (settleBusy.value) return
  settleBusy.value = true
  if (await submitWithToast(() => settleOperatingTask(props.taskId, ym.value), `${ym.value} 已量结`)) {
    await reload()
    emit('changed')
  }
  settleBusy.value = false
}

async function doUnlock(): Promise<void> {
  if (unlockBusy.value) return
  unlockBusy.value = true
  if (await submitWithToast(
    () => unlockOperatingTask(props.taskId, ym.value, unlockReason.value),
    `${ym.value} 已解锁`,
  )) {
    unlockOpen.value = false
    unlockReason.value = ''
    await reload()
    emit('changed')
  }
  unlockBusy.value = false
}
</script>

<template>
  <div class="card flex min-h-0 flex-1 flex-col overflow-hidden">
    <!-- 顶部单行工具条 -->
    <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line bg-bg px-3.5 py-2.5">
      <div class="flex flex-wrap items-center gap-2.5">
        <MonthStepper
          v-model="ym"
          :show-today="false"
        />

        <label class="inline-flex cursor-pointer items-center gap-1.5 rounded-[8px] border border-line bg-page/70 px-2.5 py-1.5 text-[12.5px] text-ink-2 transition-colors hover:border-line-2">
          <input
            v-model="onlyHighlight"
            type="checkbox"
            class="h-3.5 w-3.5 accent-accent"
          >
          <span>仅看差异成员</span>
          <span class="rounded-full bg-warn-soft px-1.5 py-0.5 text-[11px] font-semibold leading-none text-warn tabular-nums">
            {{ diffMemberCount }}
          </span>
        </label>
      </div>

      <div
        v-if="recon"
        class="flex items-center gap-2"
      >
        <button
          v-if="diffCells.length"
          type="button"
          class="btn ghost"
          @click="navDiff(1)"
        >
          定位差异 ({{ diffCells.length }})
        </button>
        <button
          v-if="recon.settled && recon.canProxyEdit"
          type="button"
          class="btn"
          @click="unlockReason = ''; unlockOpen = true"
        >
          <Unlock class="h-3.5 w-3.5" />解锁当月重改
        </button>
        <button
          v-if="!recon.settled && recon.canProxyEdit"
          type="button"
          class="btn primary"
          :disabled="settleBusy || !recon.members.length"
          @click="doSettle"
        >
          <Lock class="h-3.5 w-3.5" />
          {{ settleBusy ? '量结中…' : (recon.monthVersions.length ? '重结当月（新版本）' : '确认量结当月') }}
        </button>
      </div>
    </div>

    <!-- 紧凑单行 KPI 摘要条（原长句 Banner 收进 ⓘ v-oa-tip） -->
    <div
      v-if="recon && statusInfo"
      class="flex flex-wrap items-center gap-x-5 gap-y-1.5 border-b border-line bg-page/60 px-3.5 py-2 text-[12px] text-ink-2"
    >
      <span class="inline-flex items-center gap-1.5">
        <span class="text-ink-3">状态</span>
        <span
          class="badge"
          :class="statusInfo.tone"
        >{{ statusInfo.label }}</span>
        <span
          v-oa-tip="statusInfo.tip"
          class="inline-flex cursor-help items-center text-ink-3 hover:text-accent"
        >
          <Info class="h-3.5 w-3.5" />
        </span>
      </span>

      <span class="inline-flex items-center gap-1.5">
        <span class="text-ink-3">当月原始产量合计</span>
        <strong class="font-mono text-[13px] font-bold text-ink tabular-nums">{{ recon.totalQty }}</strong>
        <span
          v-if="recon.task.unit"
          class="text-ink-3"
        >{{ recon.task.unit }}</span>
      </span>

      <span class="inline-flex items-center gap-1.5">
        <span class="text-ink-3">考勤/日报差异格</span>
        <strong
          class="font-mono text-[13px] font-bold tabular-nums"
          :class="totalDiffCount > 0 ? 'text-warn' : 'text-up'"
        >{{ totalDiffCount }}</strong>
        <span class="text-ink-3">处</span>
      </span>

      <span class="ml-auto hidden text-[11.5px] text-ink-3 sm:inline">
        支持修改日报、调班与一步改考勤
      </span>
    </div>

    <div
      v-if="loadErr"
      class="p-4"
    >
      <Banner
        tone="down"
        :text="loadErr"
      />
    </div>

    <div
      v-else-if="loading && !recon"
      class="py-12 text-center text-[13px] text-ink-3"
    >
      核对数据加载中…
    </div>

    <!-- 主体：左侧双列冻结矩阵 + 右侧内嵌单日核对处置栏 -->
    <div
      v-else-if="recon"
      class="flex min-h-0 flex-1 overflow-hidden"
    >
      <div class="min-w-0 flex-1 overflow-auto">
        <div
          v-if="!visibleMembers.length"
          class="p-6"
        >
          <p class="rounded-[10px] border border-dashed border-line px-4 py-12 text-center text-[13px] text-ink-3">
            {{ onlyHighlight ? '当月没有存在考勤与日报差异的成员' : '该任务当月暂无成员或日报记录' }}
          </p>
        </div>

        <div
          v-else
          class="w-max min-w-full"
        >
          <!-- 表头 -->
          <div
            class="oa-rc-head sticky top-0 grid border-b border-line bg-panel-2 text-[11px] font-semibold text-ink-3"
            :style="gridStyle"
          >
            <div class="oa-rc-sticky-th sticky left-0 flex items-center bg-panel-2 px-3 py-2 text-ink-2">
              成员 / 考勤组
            </div>
            <div class="oa-rc-sticky-th sticky left-[156px] flex items-center justify-end bg-panel-2 px-2.5 py-2 text-right text-ink-2 shadow-[inset_-1px_0_0_var(--color-line-2)]">
              出勤 · 月产量
            </div>
            <div
              v-for="d in recon.days"
              :key="d"
              class="flex flex-col items-center justify-center border-r border-line/50 py-1.5 leading-tight"
              :class="d === today ? 'bg-accent-soft text-accent' : (isWeekend(d) ? 'bg-line/40 text-ink-2' : '')"
            >
              <span class="tabular-nums">{{ Number(d.slice(8, 10)) }}</span>
              <span class="text-[10.5px] font-normal opacity-80">{{ weekdayCharOf(d) }}</span>
            </div>
          </div>

          <!-- 数据行 -->
          <div
            v-for="m in visibleMembers"
            :key="m.empId"
            class="grid border-b border-line last:border-b-0 hover:bg-accent-soft/15"
            :style="gridStyle"
          >
            <div class="oa-rc-sticky-td sticky left-0 flex flex-col justify-center bg-bg px-3 py-2">
              <div class="flex items-center gap-1.5">
                <span class="truncate text-[12.5px] font-bold text-ink">{{ m.empName }}</span>
                <span
                  v-if="m.hasDiscrepancy"
                  class="shrink-0 rounded bg-warn-soft px-1.5 py-0.5 text-[10.5px] font-semibold text-warn"
                >差异</span>
              </div>
              <div class="mt-0.5 truncate text-[11px] text-ink-3">
                {{ m.attendanceGroupName || '未分配考勤组' }}
                <span
                  v-if="m.attendanceLocked"
                  class="text-up"
                >· 已封账</span>
              </div>
              <div
                v-if="m.externalSupport"
                class="mt-0.5 truncate text-[10.5px] font-medium text-warn"
              >
                外部支援（不计本基地薪）
              </div>
            </div>

            <div class="oa-rc-sticky-td sticky left-[156px] flex flex-col items-end justify-center bg-bg px-2.5 py-2 text-right shadow-[inset_-1px_0_0_var(--color-line-2)]">
              <div class="font-mono text-[13px] font-bold text-ink tabular-nums">
                {{ m.totalQty }}
              </div>
              <div class="mt-0.5 text-[10.5px] text-ink-3 tabular-nums">
                勤 {{ m.attendDays ?? '—' }} / 报 {{ m.filledDays }}
              </div>
            </div>

            <div
              v-for="d in recon.days"
              :key="d"
              class="border-r border-line/40 p-[3px]"
              :class="d === today ? 'bg-accent-soft/35' : (isWeekend(d) ? 'bg-panel-2/40' : '')"
            >
              <button
                v-if="cellOf(m.empId, d)"
                v-oa-tip="cellTip(m, cellOf(m.empId, d)!)"
                type="button"
                class="relative flex h-[46px] w-full flex-col items-center justify-center gap-0.5 rounded-[7px] px-1 transition-all"
                :class="[
                  cellBgClass(cellOf(m.empId, d)!),
                  selectedKey === `${m.empId}|${d}` ? 'ring-2 ring-accent' : 'hover:ring-1 hover:ring-accent/60',
                ]"
                @click="selectCell(m.empId, d)"
              >
                <span
                  v-if="(cellOf(m.empId, d)?.editCount ?? 0) > 0"
                  v-oa-tip="'存在修改留痕'"
                  class="absolute right-[3px] top-[2px] text-[10.5px] font-bold leading-none text-accent tabular-nums"
                >▲{{ cellOf(m.empId, d)?.editCount }}</span>
                <span
                  class="font-mono text-[12.5px] font-bold leading-tight tabular-nums"
                  :class="cellOf(m.empId, d)?.qty != null ? 'text-ink' : 'font-normal text-ink-3/60'"
                >
                  {{ cellOf(m.empId, d)?.qty ?? '—' }}
                </span>
                <span
                  class="max-w-full truncate text-[10.5px] leading-tight"
                  :class="cellOf(m.empId, d)?.highlight ? 'font-semibold text-warn' : 'text-ink-3'"
                >
                  {{ cellOf(m.empId, d)?.adjustValueText || cellOf(m.empId, d)?.attStatusText || '—' }}
                </span>
              </button>
            </div>
          </div>
        </div>
      </div>

      <!-- 内嵌右侧单日核对处置栏 -->
      <BaseOperatingTaskReconSidePane
        v-if="activeTarget"
        :task-id="taskId"
        :recon="recon"
        :member="activeTarget.member"
        :cell="activeTarget.cell"
        :diff-index="activeDiffIndex"
        :diff-count="diffCells.length"
        @close="selectedKey = ''"
        @saved="onSideSaved"
        @nav-diff="navDiff"
      />
    </div>

    <!-- 解锁量结确认 -->
    <ConfirmBox
      v-if="unlockOpen"
      :title="`解锁 ${ym} 量结？`"
      ok-text="确认解锁"
      ok-variant="danger"
      consequence="解锁后当月日报恢复可修改状态，原量结版本与快照仍完整保留；修改后可重新量结生成新版本，不影响其他已结月份。"
      :busy="unlockBusy"
      @close="unlockOpen = false"
      @ok="doUnlock"
    >
      <div class="mt-3">
        <label class="mb-1 block text-[12px] font-semibold text-ink">解锁原因（选填）</label>
        <input
          v-model="unlockReason"
          class="inp h-8 w-full text-[12.5px]"
          placeholder="如：核对漏报产量需补录"
        >
      </div>
    </ConfirmBox>
  </div>
</template>

<style scoped>
.oa-rc-head {
  z-index: 2;
}
.oa-rc-sticky-th {
  z-index: 3;
}
.oa-rc-sticky-td {
  z-index: 1;
}
</style>
