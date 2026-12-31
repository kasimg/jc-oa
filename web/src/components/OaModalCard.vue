<script setup lang="ts">
// 预设 1 · 清透白卡共享分组卡片容器 (ADR 0025):
// - section (默认): rounded-[10px] 细灰框白卡，不加 overflow-hidden 以防内部下拉/日期/多选浮层裁切。
//   - 传 title 或 #header: 有头可折叠分组卡 (默认全展开，点击/Enter/Space 收起保值 v-show)，
//     带 7px 彩色圆点 + 3.5px 左竖条；静止态浅灰卡头 + 淡左竖条；focusin 焦点态实竖条 + 淡底 + 组色标题箭头；
//     收起态且 errorCount > 0 时竖条切红并显示红点 + 错项数。
//   - 不传 title 且无 #header: 短表单无头细灰框白卡（不渲染冗余卡头）。
// - table: rounded-[12px] 主明细表白卡（承接 .sd-grid 竖线表格）。
// - accent: rounded-[10px] 青蓝淡边渐变卡（对照/累计/提示区）。
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, useSlots } from 'vue'
import { ChevronDown, ChevronUp } from 'lucide-vue-next'
import NotifyBadge from '@/components/NotifyBadge.vue'
import {
  getPaletteByOffset,
  getPaletteToken,
  useModalPalette,
  useModalValidationContext,
  type ModuleColorKey,
} from '@/composables/useModalForm'

const expanded = defineModel<boolean>('expanded', { default: true })

const props = withDefaults(defineProps<{
  tone?: 'section' | 'table' | 'accent'
  title?: string
  desc?: string
  /** 是否可折叠；缺省时有 title 自动可折叠、无头短卡不可折叠 */
  collapsible?: boolean | undefined
  /** 显式指定 6 色低饱和色盘键；缺省从父弹窗起始模块色按渲染序号自动轮取 */
  color?: ModuleColorKey
  /** 显式指定相对起始模块色的环状偏移 */
  paletteIndex?: number
  /** 收起态错项数量 (>0 时左侧竖条切红并显示红点 + 错项数) */
  errorCount?: number
  /** 强行展开内容区（不改 expanded model） */
  forceBody?: boolean
  expandLabel?: string
  collapseLabel?: string
  hideToggleLabel?: boolean
  headerClass?: string
  bodyClass?: string
}>(), {
  tone: 'section',
  title: '',
  desc: '',
  collapsible: undefined,
  color: undefined,
  paletteIndex: undefined,
  errorCount: 0,
  forceBody: false,
  expandLabel: '展开',
  collapseLabel: '收起',
  hideToggleLabel: false,
  headerClass: '',
  bodyClass: '',
})

const slots = useSlots()
const rootEl = ref<HTMLElement | null>(null)
const isFocused = shallowRef(false)

const paletteCtx = useModalPalette()
const allocatedIndex = props.paletteIndex ?? (paletteCtx ? paletteCtx.nextIndex() : 0)

const resolvedColorKey = computed<ModuleColorKey>(() => {
  if (props.color) return props.color
  const start = paletteCtx ? paletteCtx.startKey() : 'business'
  return getPaletteByOffset(start, allocatedIndex)
})

const token = computed(() => getPaletteToken(resolvedColorKey.value))
const hasHeader = computed(() => Boolean(props.title || slots.header))
const isCollapsible = computed(() => {
  if (!hasHeader.value) return false
  if (typeof props.collapsible === 'boolean') return props.collapsible
  return props.tone === 'section'
})
const hasCollapsedError = computed(() => !expanded.value && props.errorCount > 0)
const bodyVisible = computed(() => !hasHeader.value || !isCollapsible.value || expanded.value || props.forceBody)

const rootCls = computed(() => {
  if (props.tone === 'table') {
    return 'rounded-[12px] border border-line-2 bg-bg print:rounded-none print:border-ink/30'
  }
  if (props.tone === 'accent') {
    return 'rounded-[10px] border border-accent/25 bg-gradient-to-r from-accent/[0.055] to-up/[0.03]'
  }
  // section（有头 / 无头短表单卡）：严禁 overflow-hidden 防下拉浮层裁切
  const leftBar = hasHeader.value ? 'border-l-[3.5px]' : ''
  return ['rounded-[10px] border border-line-2 bg-bg transition-colors print:border-ink/25', leftBar].filter(Boolean).join(' ')
})

const rootStyle = computed(() => {
  if (props.tone !== 'section' || !hasHeader.value) return undefined
  if (hasCollapsedError.value) {
    return {
      borderLeftColor: 'var(--color-down)',
    }
  }
  return {
    borderLeftColor: isFocused.value ? token.value.color : token.value.barSoft,
    borderColor: isFocused.value ? token.value.border : undefined,
  }
})

const headerStyle = computed(() => {
  if (props.tone !== 'section') return undefined
  if (hasCollapsedError.value) {
    return { backgroundColor: 'var(--color-down-soft)' }
  }
  if (isFocused.value) {
    return { backgroundColor: token.value.soft }
  }
  return undefined
})

const titleStyle = computed(() => {
  if (props.tone !== 'section') return undefined
  if (hasCollapsedError.value) return { color: 'var(--color-down)' }
  if (isFocused.value) return { color: token.value.color }
  return undefined
})

function toggle(): void {
  if (!isCollapsible.value) return
  expanded.value = !expanded.value
}

function onFocusIn(): void {
  isFocused.value = true
}

function onFocusOut(e: FocusEvent): void {
  const next = e.relatedTarget as Node | null
  if (next && rootEl.value?.contains(next)) return
  isFocused.value = false
}

// 自动注册到父弹窗校验上下文，支持 focusFirstError 一键展开并聚焦
const validationCtx = useModalValidationContext()
let unregister: (() => void) | null = null
const sectionId = `oa-mcard-${Math.random().toString(36).slice(2, 9)}`

onMounted(() => {
  if (validationCtx) {
    unregister = validationCtx.registerSection({
      id: sectionId,
      expand: () => { expanded.value = true },
      collapse: () => { expanded.value = false },
      isExpanded: () => expanded.value,
      getEl: () => rootEl.value,
      getErrorCount: () => props.errorCount,
    })
  }
})

onBeforeUnmount(() => {
  unregister?.()
})
</script>

<template>
  <section
    ref="rootEl"
    :class="rootCls"
    :style="rootStyle"
    :data-card-tone="tone"
    :data-palette-key="tone === 'section' && hasHeader ? resolvedColorKey : undefined"
    :data-focused="tone === 'section' && hasHeader ? String(isFocused) : undefined"
    :data-has-error="errorCount > 0 ? 'true' : undefined"
    @focusin="onFocusIn"
    @focusout="onFocusOut"
  >
    <template v-if="hasHeader">
      <div
        v-if="isCollapsible"
        class="flex cursor-pointer select-none items-center gap-x-2.5 px-3.5 py-2 text-[12px] transition-colors print:hidden"
        :class="[
          tone === 'section' ? (bodyVisible ? 'rounded-t-[9px] bg-page/55' : 'rounded-[9px] bg-page/55') : '',
          headerClass,
        ]"
        :style="headerStyle"
        role="button"
        tabindex="0"
        :aria-expanded="expanded"
        @click="toggle()"
        @keydown.enter.prevent="toggle()"
        @keydown.space.prevent="toggle()"
      >
        <slot
          name="header"
          :expanded="expanded"
          :toggle="toggle"
          :focused="isFocused"
          :color="token.color"
        >
          <span
            v-if="tone === 'section'"
            class="h-[7px] w-[7px] shrink-0 rounded-full"
            :style="{ backgroundColor: hasCollapsedError ? 'var(--color-down)' : token.color }"
          />
          <span
            class="truncate text-[12.5px] font-bold text-ink"
            :style="titleStyle"
          >
            {{ title }}
          </span>
          <span
            v-if="desc"
            class="truncate text-[11.5px] text-ink-3"
          >
            {{ desc }}
          </span>
        </slot>

        <span class="ml-auto flex shrink-0 items-center gap-2">
          <slot
            name="header-extra"
            :expanded="expanded"
          />
          <span
            v-if="hasCollapsedError"
            class="inline-flex items-center gap-1 rounded-full bg-down-soft px-2 py-0.5 text-[11px] font-semibold text-down"
          >
            <NotifyBadge class="h-[6px] w-[6px] shrink-0" />
            {{ errorCount }} 项错误
          </span>
          <span
            v-if="!hideToggleLabel"
            class="inline-flex shrink-0 items-center gap-0.5 font-semibold"
            :class="tone === 'accent' ? 'text-accent' : 'text-ink-2'"
            :style="titleStyle"
          >
            {{ expanded ? collapseLabel : expandLabel }}
            <ChevronUp
              v-if="expanded"
              class="h-3.5 w-3.5"
            />
            <ChevronDown
              v-else
              class="h-3.5 w-3.5"
            />
          </span>
        </span>
      </div>
      <div
        v-else
        class="flex items-center gap-x-2.5 px-3.5 py-2 text-[12px]"
        :class="[tone === 'section' ? 'rounded-t-[9px] bg-page/55' : '', headerClass]"
        :style="headerStyle"
      >
        <slot
          name="header"
          :expanded="expanded"
          :toggle="toggle"
          :focused="isFocused"
          :color="token.color"
        >
          <span
            v-if="tone === 'section'"
            class="h-[7px] w-[7px] shrink-0 rounded-full"
            :style="{ backgroundColor: token.color }"
          />
          <span
            class="truncate text-[12.5px] font-bold text-ink"
            :style="titleStyle"
          >
            {{ title }}
          </span>
          <span
            v-if="desc"
            class="truncate text-[11.5px] text-ink-3"
          >
            {{ desc }}
          </span>
        </slot>
        <span
          v-if="$slots['header-extra']"
          class="ml-auto flex shrink-0 items-center gap-2"
        >
          <slot
            name="header-extra"
            :expanded="expanded"
          />
        </span>
      </div>
    </template>

    <!-- 收起态用 v-show 保留内部 DOM、输入值与校验态（ADR 0025 §3） -->
    <div
      v-if="$slots.default"
      v-show="bodyVisible"
      :class="[
        hasHeader ? (tone === 'accent' ? 'border-t border-accent/15 bg-bg' : 'border-t border-line bg-bg') : '',
        tone === 'section' ? (hasHeader ? 'rounded-b-[9px] px-3.5 py-3' : 'rounded-[10px] px-3.5 py-3') : '',
        bodyClass,
      ]"
    >
      <slot
        :expanded="expanded"
        :toggle="toggle"
      />
    </div>
  </section>
</template>
