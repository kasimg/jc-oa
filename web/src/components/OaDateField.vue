<script setup lang="ts">
// 统一自绘日期 / 月份 / 年份 / 日期时间 / 时间控件 (ADR 0028 工单 02):
// 彻底移除浏览器原生 <input type="date|month|datetime-local|time"> 外观与 yyyy/mm/月 占位符，
// 改为统一触发框 + Teleport to="body" 自绘弹层（复用 useViewportPopover 视口定位与自动上翻）。
// 值形与后端线上形 100% 一致:
//   date: YYYY-MM-DD | month: YYYY-MM | year: YYYY | time: HH:mm | datetime: YYYY-MM-DD HH:mm:ss
// 暴露 focus() 方法以兼容表单首错聚焦。
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, useTemplateRef, watch } from 'vue'
import { Calendar, ChevronLeft, ChevronRight, Clock, X } from 'lucide-vue-next'
import OaDateCalendarGrid from '@/components/OaDateCalendarGrid.vue'
import { useViewportPopover } from '@/composables/useViewportPopover'
import {
  type DateFieldKind,
  defaultPlaceholderOf,
  formatYm,
  pad2,
  parseHm,
  parseYm,
  parseYmd,
  shiftMonth,
  todayYm,
  todayYmd,
} from '@/utils/dateCalendar'
import { dateTimeLocalOf, dateTimeTextOf } from '@/utils/format'

const props = withDefaults(defineProps<{
  kind?: DateFieldKind
  placeholder?: string
  disabled?: boolean
  min?: string
  max?: string
}>(), {
  kind: 'date',
  placeholder: undefined,
  disabled: false,
  min: '',
  max: '',
})

const model = defineModel<string>({ default: '' })

const root = useTemplateRef<HTMLElement>('root')
const popRef = ref<HTMLElement | null>(null)
const open = shallowRef(false)

const placeholderText = computed(() => props.placeholder ?? defaultPlaceholderOf(props.kind))

const displayText = computed(() => {
  const raw = (model.value || '').trim()
  if (!raw) return ''
  if (props.kind === 'datetime') {
    const loc = dateTimeLocalOf(raw)
    return loc ? loc.replace('T', ' ') : ''
  }
  if (props.kind === 'date') return parseYmd(raw) ? raw.slice(0, 10) : ''
  if (props.kind === 'month') return parseYm(raw) ? raw.slice(0, 7) : ''
  if (props.kind === 'time') return parseHm(raw) ? raw.slice(0, 5) : ''
  return /^\d{4}$/.test(raw) ? raw : ''
})

// 视图年月（date / datetime / month）与十年起始（year）
const viewYear = shallowRef(new Date().getFullYear())
const viewMonth = shallowRef(new Date().getMonth() + 1)
const draftDate = shallowRef('')
const draftHour = shallowRef(9)
const draftMin = shallowRef(0)

const HOURS = Array.from({ length: 24 }, (_, i) => i)
const MINUTES = Array.from({ length: 60 }, (_, i) => i)
const MONTHS = Array.from({ length: 12 }, (_, i) => i + 1)
const decadeStart = computed(() => Math.floor(viewYear.value / 10) * 10)
const decadeYears = computed(() => Array.from({ length: 12 }, (_, i) => decadeStart.value - 1 + i))

function estimatedHeight(): number {
  if (props.kind === 'datetime') return 336
  if (props.kind === 'time') return 236
  if (props.kind === 'month' || props.kind === 'year') return 212
  return 288
}

function minPopoverWidth(): number {
  if (props.kind === 'time') return 168
  if (props.kind === 'month' || props.kind === 'year') return 216
  return 252
}

const { up, style: popStyle, containsTarget: inPopover, update: updatePop } = useViewportPopover(
  () => root.value,
  open,
  {
    popoverEl: () => popRef.value,
    estimatedHeight,
    minWidth: minPopoverWidth(),
    maxHeight: 380,
    onScrollBehavior: 'reposition',
  },
)

function syncViewFromModel(): void {
  const now = new Date()
  if (props.kind === 'datetime') {
    const loc = dateTimeLocalOf(model.value)
    const dPart = loc.slice(0, 10)
    const tPart = loc.slice(11, 16)
    const pd = parseYmd(dPart)
    const pt = parseHm(tPart)
    draftDate.value = pd ? dPart : todayYmd(now)
    viewYear.value = pd?.y ?? now.getFullYear()
    viewMonth.value = pd?.m ?? now.getMonth() + 1
    draftHour.value = pt?.h ?? now.getHours()
    draftMin.value = pt?.m ?? now.getMinutes()
    return
  }
  if (props.kind === 'date') {
    const pd = parseYmd(model.value)
    viewYear.value = pd?.y ?? now.getFullYear()
    viewMonth.value = pd?.m ?? now.getMonth() + 1
    return
  }
  if (props.kind === 'month') {
    const pm = parseYm(model.value)
    viewYear.value = pm?.y ?? now.getFullYear()
    viewMonth.value = pm?.m ?? now.getMonth() + 1
    return
  }
  if (props.kind === 'year') {
    const y = Number.parseInt(model.value, 10)
    viewYear.value = Number.isFinite(y) ? y : now.getFullYear()
    return
  }
  if (props.kind === 'time') {
    const pt = parseHm(model.value)
    draftHour.value = pt?.h ?? now.getHours()
    draftMin.value = pt?.m ?? now.getMinutes()
  }
}

function openPopover(): void {
  if (props.disabled) return
  syncViewFromModel()
  open.value = true
  nextTick(() => updatePop())
}

function togglePopover(): void {
  if (open.value) open.value = false
  else openPopover()
}

function clearVal(): void {
  if (props.disabled) return
  model.value = ''
  draftDate.value = ''
}

function stepMonth(delta: number): void {
  const next = shiftMonth(viewYear.value, viewMonth.value, delta)
  viewYear.value = next.y
  viewMonth.value = next.m
}

function onSelectDate(ymd: string): void {
  if (props.kind === 'date') {
    model.value = ymd
    open.value = false
    return
  }
  draftDate.value = ymd
  const pd = parseYmd(ymd)
  if (pd) {
    viewYear.value = pd.y
    viewMonth.value = pd.m
  }
}

function pickToday(): void {
  const today = todayYmd()
  if (props.kind === 'datetime') {
    const now = new Date()
    draftDate.value = today
    draftHour.value = now.getHours()
    draftMin.value = now.getMinutes()
    commitDateTime()
    return
  }
  model.value = today
  open.value = false
}

function pickMonth(m: number): void {
  model.value = formatYm(viewYear.value, m)
  open.value = false
}

function pickThisMonth(): void {
  model.value = todayYm()
  open.value = false
}

function pickYear(y: number): void {
  model.value = String(y)
  open.value = false
}

function pickThisYear(): void {
  model.value = String(new Date().getFullYear())
  open.value = false
}

function commitTime(): void {
  model.value = `${pad2(draftHour.value)}:${pad2(draftMin.value)}`
  open.value = false
}

function commitDateTime(): void {
  const d = draftDate.value || todayYmd()
  model.value = dateTimeTextOf(`${d}T${pad2(draftHour.value)}:${pad2(draftMin.value)}`)
  open.value = false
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
  <div
    ref="root"
    role="combobox"
    :aria-expanded="open"
    :aria-disabled="disabled || undefined"
    :tabindex="disabled ? -1 : 0"
    class="inp group inline-flex items-center justify-between gap-1.5 px-2.5 text-left"
    :class="disabled ? 'cursor-not-allowed opacity-60' : 'cursor-pointer'"
    @click="togglePopover"
    @keydown="onKeydown"
  >
    <span
      class="min-w-0 flex-1 truncate text-[12.5px] tabular-nums"
      :class="displayText ? 'text-ink' : 'text-ink-3'"
    >
      {{ displayText || placeholderText }}
    </span>
    <span class="flex shrink-0 items-center gap-1">
      <button
        v-if="displayText && !disabled"
        type="button"
        aria-label="清空"
        class="inline-flex h-4 w-4 items-center justify-center rounded-full text-ink-3 hover:bg-panel-2 hover:text-ink"
        @mousedown.stop.prevent
        @click.stop.prevent="clearVal"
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

    <Teleport to="body">
      <div
        v-if="open && !disabled"
        ref="popRef"
        data-testid="oa-date-popover"
        class="oa-date-pop rounded-[8px] border border-line bg-bg p-2.5 shadow-card"
        :class="{ up }"
        :style="popStyle"
        @mousedown.stop
        @click.stop
      >
        <!-- date / datetime -->
        <template v-if="kind === 'date' || kind === 'datetime'">
          <OaDateCalendarGrid
            :year="viewYear"
            :month="viewMonth"
            :selected="kind === 'datetime' ? draftDate : displayText"
            :min="min"
            :max="max"
            @prev="stepMonth(-1)"
            @next="stepMonth(1)"
            @select="onSelectDate"
          />

          <div
            v-if="kind === 'datetime'"
            class="mt-2 flex items-center justify-between gap-2 border-t border-line pt-2 text-[12px]"
          >
            <span class="text-ink-3">时间</span>
            <div class="flex items-center gap-1 tabular-nums">
              <select
                v-model.number="draftHour"
                aria-label="小时"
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
              <span class="text-ink-3">:</span>
              <select
                v-model.number="draftMin"
                aria-label="分钟"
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

          <div class="mt-2 flex items-center justify-between border-t border-line pt-2 text-[12px]">
            <button
              type="button"
              class="rounded-[5px] px-2 py-0.5 text-ink-3 hover:bg-panel-2 hover:text-ink"
              @click="clearVal(); open = false"
            >
              清空
            </button>
            <div class="flex items-center gap-1.5">
              <button
                type="button"
                class="rounded-[5px] px-2 py-0.5 text-accent hover:bg-accent-soft"
                @click="pickToday"
              >
                {{ kind === 'datetime' ? '此刻' : '今天' }}
              </button>
              <button
                v-if="kind === 'datetime'"
                type="button"
                class="rounded-[5px] bg-accent px-2.5 py-0.5 font-medium text-white hover:opacity-90"
                @click="commitDateTime"
              >
                确定
              </button>
            </div>
          </div>
        </template>

        <!-- month -->
        <template v-else-if="kind === 'month'">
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
              :class="displayText === formatYm(viewYear, m) ? 'bg-accent font-semibold text-white' : 'text-ink hover:bg-panel-2'"
              @click="pickMonth(m)"
            >
              {{ m }}月
            </button>
          </div>
          <div class="mt-2 flex items-center justify-between border-t border-line pt-2 text-[12px]">
            <button
              type="button"
              class="rounded-[5px] px-2 py-0.5 text-ink-3 hover:bg-panel-2 hover:text-ink"
              @click="clearVal(); open = false"
            >
              清空
            </button>
            <button
              type="button"
              class="rounded-[5px] px-2 py-0.5 text-accent hover:bg-accent-soft"
              @click="pickThisMonth"
            >
              本月
            </button>
          </div>
        </template>

        <!-- year -->
        <template v-else-if="kind === 'year'">
          <div class="mb-2 flex items-center justify-between">
            <button
              type="button"
              class="inline-flex h-6 w-6 items-center justify-center rounded-[5px] text-ink-3 hover:bg-panel-2 hover:text-ink"
              aria-label="上一十年"
              @click="viewYear -= 10"
            >
              <ChevronLeft class="h-3.5 w-3.5" />
            </button>
            <span class="text-[12.5px] font-semibold text-ink tabular-nums">{{ decadeStart }} - {{ decadeStart + 9 }}</span>
            <button
              type="button"
              class="inline-flex h-6 w-6 items-center justify-center rounded-[5px] text-ink-3 hover:bg-panel-2 hover:text-ink"
              aria-label="下一十年"
              @click="viewYear += 10"
            >
              <ChevronRight class="h-3.5 w-3.5" />
            </button>
          </div>
          <div class="grid grid-cols-3 gap-1.5">
            <button
              v-for="y in decadeYears"
              :key="y"
              type="button"
              :data-year="y"
              class="h-8 rounded-[6px] text-[12.5px] tabular-nums transition-colors"
              :class="displayText === String(y) ? 'bg-accent font-semibold text-white' : (y < decadeStart || y > decadeStart + 9 ? 'text-ink-4 hover:bg-panel-2' : 'text-ink hover:bg-panel-2')"
              @click="pickYear(y)"
            >
              {{ y }}
            </button>
          </div>
          <div class="mt-2 flex items-center justify-between border-t border-line pt-2 text-[12px]">
            <button
              type="button"
              class="rounded-[5px] px-2 py-0.5 text-ink-3 hover:bg-panel-2 hover:text-ink"
              @click="clearVal(); open = false"
            >
              清空
            </button>
            <button
              type="button"
              class="rounded-[5px] px-2 py-0.5 text-accent hover:bg-accent-soft"
              @click="pickThisYear"
            >
              今年
            </button>
          </div>
        </template>

        <!-- time -->
        <template v-else-if="kind === 'time'">
          <div class="grid grid-cols-2 gap-1.5">
            <div>
              <div class="mb-1 text-center text-[11px] font-medium text-ink-3">
                时
              </div>
              <div class="max-h-[168px] space-y-0.5 overflow-y-auto pr-0.5">
                <button
                  v-for="h in HOURS"
                  :key="h"
                  type="button"
                  :data-hour="pad2(h)"
                  class="block w-full rounded-[5px] py-1 text-center text-[12.5px] tabular-nums transition-colors"
                  :class="draftHour === h ? 'bg-accent font-semibold text-white' : 'text-ink hover:bg-panel-2'"
                  @click="draftHour = h"
                >
                  {{ pad2(h) }}
                </button>
              </div>
            </div>
            <div>
              <div class="mb-1 text-center text-[11px] font-medium text-ink-3">
                分
              </div>
              <div class="max-h-[168px] space-y-0.5 overflow-y-auto pr-0.5">
                <button
                  v-for="m in MINUTES"
                  :key="m"
                  type="button"
                  :data-minute="pad2(m)"
                  class="block w-full rounded-[5px] py-1 text-center text-[12.5px] tabular-nums transition-colors"
                  :class="draftMin === m ? 'bg-accent font-semibold text-white' : 'text-ink hover:bg-panel-2'"
                  @click="draftMin = m"
                >
                  {{ pad2(m) }}
                </button>
              </div>
            </div>
          </div>
          <div class="mt-2 flex items-center justify-between border-t border-line pt-2 text-[12px]">
            <button
              type="button"
              class="rounded-[5px] px-2 py-0.5 text-ink-3 hover:bg-panel-2 hover:text-ink"
              @click="clearVal(); open = false"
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
        </template>
      </div>
    </Teleport>
  </div>
</template>
