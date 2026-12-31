<script setup lang="ts">
// 统一自绘时间区间控件 (ADR 0028 工单 02):
// 单框整合展示（开始日期 至 结束日期）+ Teleport to="body" 视口定位弹层（复用 useViewportPopover）：
//   - 常规宽度: 双月连选日历 + 左侧快捷预设（本月 / 上月 / 近7天 / 近30天 / 本季度 / 本年 / 清空）
//   - 窄左侧筛选栏（200px）或 compact: 自动折叠为紧凑单月连选弹层 + 顶部精简预设，不溢出
//   - 点选两端自动按先后排序防倒挂（先选晚再选早自动交换）
//   - 外部直接传入 start > end 时仍保留原值并红字提示「起始不能晚于结束」
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, useTemplateRef, watch } from 'vue'
import { Calendar, ChevronLeft, ChevronRight, Clock, X } from 'lucide-vue-next'
import OaDateCalendarGrid from '@/components/OaDateCalendarGrid.vue'
import { useViewportPopover } from '@/composables/useViewportPopover'
import {
  MONTH_RANGE_PRESETS,
  RANGE_PRESETS,
  type RangePresetKey,
  formatYm,
  normalizeRange,
  pad2,
  parseHm,
  parseYm,
  parseYmd,
  rangePresetOf,
  shiftMonth,
  todayYmd,
} from '@/utils/dateCalendar'
import { dateTimeLocalOf, dateTimeTextOf } from '@/utils/format'

const props = withDefaults(defineProps<{
  kind?: 'date' | 'datetime' | 'time' | 'month'
  /** md = 36px 筛选条档; 缺省 sm = 34px 表单档 */
  size?: 'sm' | 'md'
  /** 显式强制紧凑单月模式; 不传则自动检测 200px 窄左侧筛选栏上下文 */
  compact?: boolean
  placeholderStart?: string
  placeholderEnd?: string
  disabled?: boolean
}>(), {
  kind: 'date',
  size: 'sm',
  compact: undefined,
  placeholderStart: undefined,
  placeholderEnd: undefined,
  disabled: false,
})

const start = defineModel<string>('start', { default: '' })
const end = defineModel<string>('end', { default: '' })

const root = useTemplateRef<HTMLElement>('root')
const popRef = ref<HTMLElement | null>(null)
const open = shallowRef(false)
const autoCompact = shallowRef(false)

const isCompact = computed(() => (props.compact !== undefined ? props.compact : autoCompact.value))

const defaultStartPh = computed(() => {
  if (props.placeholderStart) return props.placeholderStart
  if (props.kind === 'month') return '开始月份'
  if (props.kind === 'time') return '开始时间'
  if (props.kind === 'datetime') return '开始日期时间'
  return '开始日期'
})

const defaultEndPh = computed(() => {
  if (props.placeholderEnd) return props.placeholderEnd
  if (props.kind === 'month') return '结束月份'
  if (props.kind === 'time') return '结束时间'
  if (props.kind === 'datetime') return '结束日期时间'
  return '结束日期'
})

function formatDisplay(val: string): string {
  const raw = (val || '').trim()
  if (!raw) return ''
  if (props.kind === 'datetime') {
    const loc = dateTimeLocalOf(raw)
    return loc ? loc.replace('T', ' ') : ''
  }
  if (props.kind === 'month') return parseYm(raw) ? raw.slice(0, 7) : ''
  if (props.kind === 'time') return parseHm(raw) ? raw.slice(0, 5) : ''
  return parseYmd(raw) ? raw.slice(0, 10) : ''
}

const displayStart = computed(() => formatDisplay(start.value))
const displayEnd = computed(() => formatDisplay(end.value))
const hasAny = computed(() => !!displayStart.value || !!displayEnd.value)
const invalid = computed(() => !!start.value && !!end.value && start.value > end.value)

// 日历视图与连选草稿态
const viewYear = shallowRef(new Date().getFullYear())
const viewMonth = shallowRef(new Date().getMonth() + 1)
const rightMonth = computed(() => shiftMonth(viewYear.value, viewMonth.value, 1))
const pendingStart = shallowRef('')
const pendingEnd = shallowRef('')
const hoverDate = shallowRef('')

// datetime / time 时间草稿
const HOURS = Array.from({ length: 24 }, (_, i) => i)
const MINUTES = Array.from({ length: 60 }, (_, i) => i)
const MONTHS = Array.from({ length: 12 }, (_, i) => i + 1)
const startHour = shallowRef(9)
const startMin = shallowRef(0)
const endHour = shallowRef(18)
const endMin = shallowRef(0)

function detectCompact(): boolean {
  const el = root.value
  if (el) {
    if (el.closest('[data-testid="filter-rail"], .filter-rail')) return true
    const w = el.getBoundingClientRect().width
    if (w > 0 && w < 240) return true
  }
  if (typeof window !== 'undefined' && window.innerWidth > 0 && window.innerWidth < 680) return true
  return false
}

function estimatedHeight(): number {
  if (props.kind === 'time') return 188
  if (props.kind === 'month') return isCompact.value ? 260 : 228
  if (props.kind === 'datetime') return isCompact.value ? 404 : 356
  return isCompact.value ? 344 : 292
}

function minPopoverWidth(): number {
  if (props.kind === 'time') return 260
  if (props.kind === 'month') return isCompact.value ? 252 : 332
  return isCompact.value ? 252 : 584
}

const { up, style: popStyle, containsTarget: inPopover, update: updatePop } = useViewportPopover(
  () => root.value,
  open,
  {
    popoverEl: () => popRef.value,
    estimatedHeight,
    get minWidth() { return minPopoverWidth() },
    maxHeight: 460,
    onScrollBehavior: 'reposition',
  },
)

function syncFromModels(): void {
  const now = new Date()
  if (props.kind === 'datetime') {
    const sLoc = dateTimeLocalOf(start.value)
    const eLoc = dateTimeLocalOf(end.value)
    const ps = parseYmd(sLoc.slice(0, 10))
    const pst = parseHm(sLoc.slice(11, 16))
    const pet = parseHm(eLoc.slice(11, 16))
    pendingStart.value = ps ? sLoc.slice(0, 10) : ''
    pendingEnd.value = parseYmd(eLoc.slice(0, 10)) ? eLoc.slice(0, 10) : ''
    viewYear.value = ps?.y ?? now.getFullYear()
    viewMonth.value = ps?.m ?? now.getMonth() + 1
    startHour.value = pst?.h ?? 9
    startMin.value = pst?.m ?? 0
    endHour.value = pet?.h ?? 18
    endMin.value = pet?.m ?? 0
    return
  }
  if (props.kind === 'date') {
    const ps = parseYmd(start.value)
    const pe = parseYmd(end.value)
    pendingStart.value = ps ? start.value.slice(0, 10) : ''
    pendingEnd.value = pe ? end.value.slice(0, 10) : ''
    viewYear.value = ps?.y ?? now.getFullYear()
    viewMonth.value = ps?.m ?? now.getMonth() + 1
    return
  }
  if (props.kind === 'month') {
    const ps = parseYm(start.value)
    const pe = parseYm(end.value)
    pendingStart.value = ps ? start.value.slice(0, 7) : ''
    pendingEnd.value = pe ? end.value.slice(0, 7) : ''
    viewYear.value = ps?.y ?? now.getFullYear()
    viewMonth.value = ps?.m ?? now.getMonth() + 1
    return
  }
  const pst = parseHm(start.value)
  const pet = parseHm(end.value)
  startHour.value = pst?.h ?? 9
  startMin.value = pst?.m ?? 0
  endHour.value = pet?.h ?? 18
  endMin.value = pet?.m ?? 0
}

function openPopover(): void {
  if (props.disabled) return
  autoCompact.value = detectCompact()
  hoverDate.value = ''
  syncFromModels()
  open.value = true
  nextTick(() => updatePop())
}

function togglePopover(): void {
  if (open.value) open.value = false
  else openPopover()
}

function clearAll(): void {
  if (props.disabled) return
  start.value = ''
  end.value = ''
  pendingStart.value = ''
  pendingEnd.value = ''
  hoverDate.value = ''
}

function stepMonth(delta: number): void {
  const next = shiftMonth(viewYear.value, viewMonth.value, delta)
  viewYear.value = next.y
  viewMonth.value = next.m
}

function onSelectDay(ymd: string): void {
  if (!pendingStart.value || (pendingStart.value && pendingEnd.value)) {
    pendingStart.value = ymd
    pendingEnd.value = ''
    hoverDate.value = ''
    return
  }
  const { start: s, end: e } = normalizeRange(pendingStart.value, ymd)
  pendingStart.value = s
  pendingEnd.value = e
  hoverDate.value = ''
  if (props.kind === 'date') {
    start.value = s
    end.value = e
    open.value = false
  }
}

function onSelectMonth(m: number): void {
  const ym = formatYm(viewYear.value, m)
  if (!pendingStart.value || (pendingStart.value && pendingEnd.value)) {
    pendingStart.value = ym
    pendingEnd.value = ''
    return
  }
  const { start: s, end: e } = normalizeRange(pendingStart.value, ym)
  pendingStart.value = s
  pendingEnd.value = e
  start.value = s
  end.value = e
  open.value = false
}

function applyPreset(key: RangePresetKey): void {
  const p = rangePresetOf(key)
  if (props.kind === 'month') {
    const s = p.start.slice(0, 7)
    const e = p.end.slice(0, 7)
    start.value = s
    end.value = e
    pendingStart.value = s
    pendingEnd.value = e
    open.value = false
    return
  }
  if (props.kind === 'datetime') {
    pendingStart.value = p.start
    pendingEnd.value = p.end
    const sDt = dateTimeTextOf(`${p.start}T${pad2(startHour.value)}:${pad2(startMin.value)}`)
    const eDt = dateTimeTextOf(`${p.end}T${pad2(endHour.value)}:${pad2(endMin.value)}`)
    const { start: s, end: e } = normalizeRange(sDt, eDt)
    start.value = s
    end.value = e
    open.value = false
    return
  }
  start.value = p.start
  end.value = p.end
  pendingStart.value = p.start
  pendingEnd.value = p.end
  open.value = false
}

function commitDateTime(): void {
  const d1 = pendingStart.value || todayYmd()
  const d2 = pendingEnd.value || d1
  const dt1 = dateTimeTextOf(`${d1}T${pad2(startHour.value)}:${pad2(startMin.value)}`)
  const dt2 = dateTimeTextOf(`${d2}T${pad2(endHour.value)}:${pad2(endMin.value)}`)
  const { start: s, end: e } = normalizeRange(dt1, dt2)
  start.value = s
  end.value = e
  open.value = false
}

function commitTime(): void {
  const t1 = `${pad2(startHour.value)}:${pad2(startMin.value)}`
  const t2 = `${pad2(endHour.value)}:${pad2(endMin.value)}`
  const { start: s, end: e } = normalizeRange(t1, t2)
  start.value = s
  end.value = e
  open.value = false
}

function isMonthInRange(m: number): boolean {
  if (!pendingStart.value || !pendingEnd.value) return false
  const ym = formatYm(viewYear.value, m)
  const { start: s, end: e } = normalizeRange(pendingStart.value, pendingEnd.value)
  return ym > s && ym < e
}

function isMonthEdge(m: number): boolean {
  const ym = formatYm(viewYear.value, m)
  return ym === pendingStart.value || ym === pendingEnd.value
}

function onKeydown(e: KeyboardEvent): void {
  if (props.disabled) return
  if (e.key === 'Escape' && open.value) {
    e.preventDefault()
    open.value = false
    return
  }
  if ((e.key === 'Enter' || e.key === ' ') && !open.value) {
    e.preventDefault()
    openPopover()
  }
}

function onDocMousedown(e: MouseEvent): void {
  if (!open.value) return
  const target = e.target as Node | null
  if (target && root.value?.contains(target)) return
  if (inPopover(target)) return
  open.value = false
}

function onDocKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && open.value) open.value = false
}

watch(open, (v) => {
  if (typeof document === 'undefined') return
  if (v) {
    document.addEventListener('mousedown', onDocMousedown, true)
    document.addEventListener('keydown', onDocKeydown)
  } else {
    document.removeEventListener('mousedown', onDocMousedown, true)
    document.removeEventListener('keydown', onDocKeydown)
  }
})

onBeforeUnmount(() => {
  if (typeof document === 'undefined') return
  document.removeEventListener('mousedown', onDocMousedown, true)
  document.removeEventListener('keydown', onDocKeydown)
})

function focus(): void {
  root.value?.focus()
}
defineExpose({ focus })
</script>

<template>
  <div class="flex flex-col gap-1">
    <div
      ref="root"
      role="combobox"
      data-testid="oa-range-trigger"
      :aria-expanded="open"
      :aria-disabled="disabled || undefined"
      :tabindex="disabled ? -1 : 0"
      class="inp inline-flex items-center justify-between gap-1.5 px-2.5 text-left"
      :class="[
        props.size === 'md' ? 'h-9' : '',
        disabled ? 'cursor-not-allowed opacity-60' : 'cursor-pointer',
      ]"
      @click="togglePopover"
      @keydown="onKeydown"
    >
      <div class="flex min-w-0 flex-1 items-center gap-1.5 text-[12.5px] tabular-nums">
        <span
          class="min-w-0 flex-1 truncate"
          :class="displayStart ? 'text-ink' : 'text-ink-3'"
        >
          {{ displayStart || defaultStartPh }}
        </span>
        <span
          class="shrink-0 text-[12px]"
          :class="invalid ? 'text-down' : 'text-ink-3'"
        >至</span>
        <span
          class="min-w-0 flex-1 truncate"
          :class="displayEnd ? 'text-ink' : 'text-ink-3'"
        >
          {{ displayEnd || defaultEndPh }}
        </span>
      </div>

      <span class="flex shrink-0 items-center gap-1">
        <button
          v-if="hasAny && !disabled"
          type="button"
          aria-label="清空"
          class="inline-flex h-4 w-4 items-center justify-center rounded-full text-ink-3 hover:bg-panel-2 hover:text-ink"
          @mousedown.stop.prevent
          @click.stop.prevent="clearAll"
        >
          <X class="h-3 w-3" />
        </button>
        <Clock
          v-if="kind === 'time'"
          class="h-3.5 w-3.5 text-ink-3"
          aria-hidden="true"
        />
        <Calendar
          v-else
          class="h-3.5 w-3.5 text-ink-3"
          aria-hidden="true"
        />
      </span>
    </div>

    <div
      v-if="invalid"
      class="text-[11.5px] text-down"
    >
      起始不能晚于结束
    </div>

    <Teleport to="body">
      <div
        v-if="open && !disabled"
        ref="popRef"
        data-testid="oa-range-popover"
        :data-mode="isCompact ? 'compact' : 'dual'"
        class="oa-range-pop rounded-[8px] border border-line bg-bg p-2.5 shadow-card"
        :class="{ up }"
        :style="popStyle"
        @mousedown.stop
        @click.stop
      >
        <!-- date / datetime -->
        <template v-if="kind === 'date' || kind === 'datetime'">
          <div
            class="flex"
            :class="isCompact ? 'flex-col gap-2' : 'flex-row gap-3'"
          >
            <!-- 快捷预设：常规在左侧竖排；紧凑模式在顶部横排 -->
            <div
              class="shrink-0"
              :class="isCompact
                ? 'flex flex-wrap gap-1 border-b border-line pb-2'
                : 'flex w-[76px] flex-col gap-0.5 border-r border-line pr-2'"
            >
              <button
                v-for="p in RANGE_PRESETS"
                :key="p.key"
                type="button"
                class="rounded-[5px] text-[12px] text-ink-2 transition-colors hover:bg-accent-soft hover:text-accent"
                :class="isCompact ? 'border border-line bg-panel-2 px-1.5 py-0.5 text-[11.5px]' : 'px-2 py-1 text-left'"
                @click="applyPreset(p.key)"
              >
                {{ p.label }}
              </button>
              <button
                type="button"
                class="rounded-[5px] text-[12px] text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
                :class="isCompact ? 'border border-line px-1.5 py-0.5 text-[11.5px]' : 'mt-auto px-2 py-1 text-left'"
                @click="clearAll(); open = false"
              >
                清空
              </button>
            </div>

            <!-- 日历主体：常规双月连选；紧凑单月连选 -->
            <div class="min-w-0">
              <div
                class="flex"
                :class="isCompact ? 'flex-col' : 'flex-row gap-3'"
              >
                <OaDateCalendarGrid
                  :year="viewYear"
                  :month="viewMonth"
                  :range-start="pendingStart"
                  :range-end="pendingEnd"
                  :hover-date="hoverDate"
                  :hide-next="!isCompact"
                  @prev="stepMonth(-1)"
                  @next="stepMonth(1)"
                  @select="onSelectDay"
                  @hover="hoverDate = $event"
                />
                <OaDateCalendarGrid
                  v-if="!isCompact"
                  :year="rightMonth.y"
                  :month="rightMonth.m"
                  :range-start="pendingStart"
                  :range-end="pendingEnd"
                  :hover-date="hoverDate"
                  hide-prev
                  @prev="stepMonth(-1)"
                  @next="stepMonth(1)"
                  @select="onSelectDay"
                  @hover="hoverDate = $event"
                />
              </div>

              <!-- datetime 附加起止时间与确定 -->
              <div
                v-if="kind === 'datetime'"
                class="mt-2 flex flex-wrap items-center justify-between gap-2 border-t border-line pt-2 text-[12px]"
              >
                <div class="flex flex-wrap items-center gap-2 tabular-nums">
                  <span class="flex items-center gap-1">
                    <span class="text-ink-3">起</span>
                    <select
                      v-model.number="startHour"
                      aria-label="开始小时"
                      class="rounded-[5px] border border-line bg-bg px-1 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                    >
                      <option
                        v-for="h in HOURS"
                        :key="h"
                        :value="h"
                      >{{ pad2(h) }}</option>
                    </select>
                    <span>:</span>
                    <select
                      v-model.number="startMin"
                      aria-label="开始分钟"
                      class="rounded-[5px] border border-line bg-bg px-1 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                    >
                      <option
                        v-for="m in MINUTES"
                        :key="m"
                        :value="m"
                      >{{ pad2(m) }}</option>
                    </select>
                  </span>
                  <span class="flex items-center gap-1">
                    <span class="text-ink-3">止</span>
                    <select
                      v-model.number="endHour"
                      aria-label="结束小时"
                      class="rounded-[5px] border border-line bg-bg px-1 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                    >
                      <option
                        v-for="h in HOURS"
                        :key="h"
                        :value="h"
                      >{{ pad2(h) }}</option>
                    </select>
                    <span>:</span>
                    <select
                      v-model.number="endMin"
                      aria-label="结束分钟"
                      class="rounded-[5px] border border-line bg-bg px-1 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                    >
                      <option
                        v-for="m in MINUTES"
                        :key="m"
                        :value="m"
                      >{{ pad2(m) }}</option>
                    </select>
                  </span>
                </div>
                <button
                  type="button"
                  class="rounded-[5px] bg-accent px-2.5 py-0.5 font-medium text-white hover:opacity-90"
                  @click="commitDateTime"
                >
                  确定
                </button>
              </div>
            </div>
          </div>
        </template>

        <!-- month -->
        <template v-else-if="kind === 'month'">
          <div
            class="flex"
            :class="isCompact ? 'flex-col gap-2' : 'flex-row gap-3'"
          >
            <div
              class="shrink-0"
              :class="isCompact
                ? 'flex flex-wrap gap-1 border-b border-line pb-2'
                : 'flex w-[76px] flex-col gap-0.5 border-r border-line pr-2'"
            >
              <button
                v-for="p in MONTH_RANGE_PRESETS"
                :key="p.key"
                type="button"
                class="rounded-[5px] text-[12px] text-ink-2 hover:bg-accent-soft hover:text-accent"
                :class="isCompact ? 'border border-line bg-panel-2 px-1.5 py-0.5 text-[11.5px]' : 'px-2 py-1 text-left'"
                @click="applyPreset(p.key)"
              >
                {{ p.label }}
              </button>
              <button
                type="button"
                class="rounded-[5px] text-[12px] text-ink-3 hover:bg-panel-2 hover:text-ink"
                :class="isCompact ? 'border border-line px-1.5 py-0.5 text-[11.5px]' : 'mt-auto px-2 py-1 text-left'"
                @click="clearAll(); open = false"
              >
                清空
              </button>
            </div>
            <div class="min-w-0 flex-1">
              <div class="mb-2 flex items-center justify-between">
                <button
                  type="button"
                  class="inline-flex h-6 w-6 items-center justify-center rounded-[5px] text-ink-3 hover:bg-panel-2 hover:text-ink"
                  aria-label="上一年"
                  @click="viewYear -= 1"
                >
                  <ChevronLeft class="h-3.5 w-3.5" />
                </button>
                <span class="text-[12.5px] font-semibold text-ink tabular-nums">{{ viewYear }}年</span>
                <button
                  type="button"
                  class="inline-flex h-6 w-6 items-center justify-center rounded-[5px] text-ink-3 hover:bg-panel-2 hover:text-ink"
                  aria-label="下一年"
                  @click="viewYear += 1"
                >
                  <ChevronRight class="h-3.5 w-3.5" />
                </button>
              </div>
              <div class="grid grid-cols-3 gap-1.5">
                <button
                  v-for="m in MONTHS"
                  :key="m"
                  type="button"
                  :data-month="formatYm(viewYear, m)"
                  class="h-8 rounded-[6px] text-[12.5px] tabular-nums transition-colors"
                  :class="isMonthEdge(m) ? 'bg-accent font-semibold text-white' : (isMonthInRange(m) ? 'bg-accent-soft text-accent' : 'text-ink hover:bg-panel-2')"
                  @click="onSelectMonth(m)"
                >
                  {{ m }}月
                </button>
              </div>
            </div>
          </div>
        </template>

        <!-- time -->
        <template v-else-if="kind === 'time'">
          <div class="space-y-2.5 text-[12px] tabular-nums">
            <div class="flex items-center justify-between gap-2">
              <span class="text-ink-3">开始时间</span>
              <div class="flex items-center gap-1">
                <select
                  v-model.number="startHour"
                  aria-label="开始小时"
                  class="rounded-[5px] border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                >
                  <option
                    v-for="h in HOURS"
                    :key="h"
                    :value="h"
                  >
                    {{ pad2(h) }}
                  </option>
                </select>
                <span>:</span>
                <select
                  v-model.number="startMin"
                  aria-label="开始分钟"
                  class="rounded-[5px] border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                >
                  <option
                    v-for="m in MINUTES"
                    :key="m"
                    :value="m"
                  >
                    {{ pad2(m) }}
                  </option>
                </select>
              </div>
            </div>
            <div class="flex items-center justify-between gap-2">
              <span class="text-ink-3">结束时间</span>
              <div class="flex items-center gap-1">
                <select
                  v-model.number="endHour"
                  aria-label="结束小时"
                  class="rounded-[5px] border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                >
                  <option
                    v-for="h in HOURS"
                    :key="h"
                    :value="h"
                  >
                    {{ pad2(h) }}
                  </option>
                </select>
                <span>:</span>
                <select
                  v-model.number="endMin"
                  aria-label="结束分钟"
                  class="rounded-[5px] border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                >
                  <option
                    v-for="m in MINUTES"
                    :key="m"
                    :value="m"
                  >
                    {{ pad2(m) }}
                  </option>
                </select>
              </div>
            </div>
            <div class="flex items-center justify-between border-t border-line pt-2">
              <button
                type="button"
                class="rounded-[5px] px-2 py-0.5 text-ink-3 hover:bg-panel-2 hover:text-ink"
                @click="clearAll(); open = false"
              >
                清空
              </button>
              <button
                type="button"
                class="rounded-[5px] bg-accent px-2.5 py-0.5 font-medium text-white hover:opacity-90"
                @click="commitTime"
              >
                确定
              </button>
            </div>
          </div>
        </template>
      </div>
    </Teleport>
  </div>
</template>
