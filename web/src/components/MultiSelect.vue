<script lang="ts">
let nextMultiSelectPopId = 0
</script>

<script setup lang="ts">
// 通用多选壳 (2026-11-16 三轮正名: 原 PeoplePicker — 组件本就是 options 任意注入, 人员只是消费方;
// 文件/标签一次改完, 不留别名)。一个输入框: 打字模糊筛选, 选中项以 chip 排在框里, chip 的 × 移除。
//
// 为什么不是「原生 select + 下面一排 chip」（本仓项目成员旧版那种）：那是两个控件 ——
// 选的地方和看结果的地方分开，多选时要在两处来回看；而且下拉每选一次就复位，
// 连选三个人要开三次下拉。这里选完不关面板，接着打字接着选。
//
// 候选只能来自 options（通讯录 / 主数据），打出来的字不会变成一个人 ——
// 手打的名字后面要拿去对人（数据权限按显示名相等判），错一个字就对不上。
// 筛选口径 src/biz/selectSearch.ts（照 SRC/web/src/components/MultiSelect.vue:1-92）。
// 2026-11-25 刀④ 列表式勾选: 行首方框, 已选留候选原位, 点一下勾/再点取消, 筛选不排已选.
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, useAttrs, watch } from 'vue'
import { Check, ChevronDown, X } from 'lucide-vue-next'
import { filterOptions } from '@/biz/selectSearch'
import { useViewportPopover } from '@/composables/useViewportPopover'

const popId = `ms-pop-${++nextMultiSelectPopId}`

const props = withDefaults(defineProps<{
  /** 选项: t = 下拉候选显示文本 (保留区分同名人员的信息); name = 已选标签名 (人员只放姓名);
   *  detail = 悬停姓名/「+N」详情 (人员放部门/角色/账号等, 缺省等同 name 或 t) */
  options?: (string | { v: string, t: string, disabled?: boolean, name?: string, detail?: string })[]
  placeholder?: string
  disabled?: boolean
  /** 没有候选时面板里那句话 —— 说清楚为什么空，比「无匹配项」有用 */
  emptyText?: string
  /** 形态② quickAdd: 面板底部「+ 新增「<当前输入>」」项; act 由调用方注入 (写字典/权限/回执归它,
   *  组件只管入口与忙态)。成功后清空输入并留面板, 调用方负责把新值加进 options 或直接 pick。 */
  quickAdd?: { text?: string, act: (q: string) => Promise<void> }
  /** 默认显示方式: 单行 = 按实际宽度尽量多显, 余数收「+N」, 定高 36px; 多行 = 全部换行显示。
   *  下拉面板顶部可逐框切换并保留本次选择 (2026-12-31 多选显示统一刀: 默认单行, 仅非年假
   *  假期方案「分配员工」默认多行)。 */
  singleLine?: boolean
}>(), {
  options: () => [],
  placeholder: '打字搜索，可多选',
  disabled: false,
  emptyText: '没有可选的人',
  quickAdd: undefined,
  singleLine: true,
})

const picked = defineModel<string[]>({ default: () => [] })

const opts = computed(() => props.options.map((o) => {
  if (typeof o === 'string') return { v: o, t: o, disabled: false, name: o, detail: o }
  return {
    v: o.v,
    t: o.t,
    disabled: o.disabled === true,
    name: o.name ?? o.t,
    detail: o.detail ?? o.name ?? o.t,
  }
}))
const optionOf = (v: string): { v: string, t: string, disabled: boolean, name: string, detail: string } | undefined =>
  opts.value.find((o) => o.v === v)
/** 已选标签显示名 (人员 = 仅姓名; 非人员 = 原业务名称); 历史缺项保留原值 */
const labelOf = (v: string): string => optionOf(v)?.name ?? v
/** 悬停详情: 人员 = 本人详情; 非人员/缺详情 = 完整名称 */
const detailOf = (v: string): string => {
  const o = optionOf(v)
  return o ? (o.detail || o.name || o.t) : v
}

/* 显示方式: 每个框独立, 面板顶部切换; 默认值由调用方 singleLine 决定, 关闭再开沿用, 组件重建回落默认 */
const mode = ref<'single' | 'multi'>(props.singleLine ? 'single' : 'multi')
const isSingle = computed(() => mode.value === 'single')
function setMode(m: 'single' | 'multi'): void {
  mode.value = m
}

const q = ref('')
const open = ref(false)
const idx = ref(0)
/* 输入法组词态: 组词期 v-model 不落 q, 退格分支只看 !q 会把最后一项删掉 */
const composing = shallowRef(false)
const inp = ref<HTMLInputElement | null>(null)
const shell = ref<HTMLElement | null>(null)
const popRef = ref<HTMLElement | null>(null)
/* 弹层脱离裁剪容器 Teleport 到 body + fixed 视口定位，底部空间不足自动上翻 (ADR 0028) */
const { up, style: popStyle, containsTarget: inPopover } = useViewportPopover(
  () => shell.value,
  open,
  { popoverEl: () => popRef.value, estimatedHeight: () => 248, matchWidth: true, maxHeight: 240 },
)

/* 壳宽缺省 160px (2026-11-18 刀2): 消费方显式给了宽度类 (iw-* / w-*) 就让位, 不落缺省类,
   免 scoped 选择器压过它的 utility */
const attrs = useAttrs()
const hasWidthClass = computed(() => typeof attrs.class === 'string'
  && attrs.class.split(/\s+/).some((c) => c.startsWith('w-') || c.startsWith('iw-')))

/* 单行按实际宽度尽量多显: 隐藏测量条给出每枚标签与「+N」实宽, inner 宽度扣掉输入框保留区,
   能全放下就全显 (不留 +N), 放不下从第一项起尽量多显并保证余数可见。多行全显不折叠。 */
const innerEl = ref<HTMLElement | null>(null)
const measureEl = ref<HTMLElement | null>(null)
/** null = 还没量过 (先全显, 避免闪空) */
const visibleLimit = ref<number | null>(null)
const visiblePicked = computed(() => {
  if (!isSingle.value) return picked.value
  const n = picked.value.length
  const limit = visibleLimit.value
  if (limit === null) return picked.value
  return picked.value.slice(0, Math.min(Math.max(limit, 0), n))
})
const moreCount = computed(() => {
  if (!isSingle.value) return 0
  const n = picked.value.length
  if (visibleLimit.value === null) return 0
  return Math.max(0, n - Math.min(Math.max(visibleLimit.value, 0), n))
})
/** 输入框有没有文字 (含组词中): 没有时几乎让出全部宽度给标签, 有时保留可读输入区 */
const hasInputText = computed(() => q.value.length > 0 || composing.value)
const CHIP_GAP = 4
const INNER_GAP = 5
const INPUT_IDLE_W = 2
const INPUT_SEARCH_W = 56
function widthOf(el: HTMLElement): number {
  return el.getBoundingClientRect().width || el.offsetWidth || 0
}
function recomputeVisible(): void {
  const n = picked.value.length
  if (!isSingle.value || n === 0) {
    visibleLimit.value = n
    return
  }
  const inner = innerEl.value
  const measure = measureEl.value
  if (!inner || !measure) {
    visibleLimit.value = n
    return
  }
  const innerW = inner.clientWidth || widthOf(inner)
  if (!innerW) {
    visibleLimit.value = n
    return
  }
  const chips = [...measure.querySelectorAll<HTMLElement>('.ppk-mchip')]
  if (chips.length !== n) {
    visibleLimit.value = n
    return
  }
  const widths = chips.map(widthOf)
  const moreEl = measure.querySelector<HTMLElement>('.ppk-mmore')
  const inputReserve = props.disabled
    ? 0
    : (hasInputText.value ? INPUT_SEARCH_W : INPUT_IDLE_W) + INNER_GAP
  const avail = innerW - inputReserve
  const totalAll = widths.reduce((a, b) => a + b, 0) + CHIP_GAP * (n - 1)
  if (totalAll <= avail) {
    visibleLimit.value = n
    return
  }
  /* 余数宽度按实际余数文案测 (两位数 vs 一位数), 确保「尽量多显」 */
  const moreWidth = (rest: number): number => {
    if (!moreEl) return 0
    moreEl.setAttribute('data-m', `+${rest}`)
    return widthOf(moreEl)
  }
  let used = 0
  let k = 0
  for (let i = 0; i < n - 1; i++) {
    used += widths[i] ?? 0
    const mw = moreWidth(n - (i + 1))
    if (used + CHIP_GAP * (i + 1) + mw <= avail) k = i + 1
  }
  if (moreEl) moreEl.setAttribute('data-m', `+${n}`)
  /* 余数必须可见: 再窄也至少留一项 (单项名称 CSS 省略), 保证「+N」在框内 */
  visibleLimit.value = Math.max(1, k)
}
watch(
  [
    () => picked.value.join('\u0000'),
    () => opts.value.map((o) => `${o.v}\u0001${o.t}\u0001${o.name}\u0001${o.detail}`).join('\u0002'),
    q,
    composing,
    isSingle,
  ],
  () => {
    visibleLimit.value = isSingle.value ? null : picked.value.length
    recomputeVisible()
  },
  { flush: 'post' },
)
let resizeObs: ResizeObserver | undefined
function onWindowResize(): void { recomputeVisible() }
onMounted(() => {
  nextTick(recomputeVisible)
  if (typeof ResizeObserver !== 'undefined') {
    resizeObs = new ResizeObserver(() => recomputeVisible())
    if (shell.value) resizeObs.observe(shell.value)
  }
  window.addEventListener('resize', onWindowResize)
})
onBeforeUnmount(() => {
  resizeObs?.disconnect()
  window.removeEventListener('resize', onWindowResize)
})

/* 已选项留在候选原位 (2026-11-25 列表式勾选): 行首方框勾选态, 点一下勾/再点取消, 面板不关;
   disabled 候选保留在列表里灰显 (占用/停用类说明由调用方带进词面), 但不可选 */
const shown = computed(() => filterOptions(
  opts.value.map((o) => ({ label: o.t, value: o.v, disabled: o.disabled === true })),
  q.value,
))

/* 批量全选 (2026-11-25): 口径 = 当前筛选命中的非 disabled 项。命中集合必须走 filterOptions
   (与候选列表同口径), 且**不排除已选** —— 取消全选要算得出「命中的已选」多少 */
const matched = computed(() => filterOptions(
  opts.value.map((o) => ({ label: o.t, value: o.v, disabled: o.disabled === true })),
  q.value,
))
const matchedSelectable = computed(() => matched.value
  .filter((o) => !o.disabled && o.value !== '')
  .map((o) => o.value))
const selectableCount = computed(() => opts.value.filter((o) => !o.disabled && o.v !== '').length)
const unpickedMatched = computed(() => matchedSelectable.value.filter((v) => !picked.value.includes(v)))
const allMatchedPicked = computed(() => matchedSelectable.value.length > 0 && unpickedMatched.value.length === 0)
const bulkLabel = computed(() => (allMatchedPicked.value
  ? `取消全选（${matchedSelectable.value.length}）`
  : `全选（${unpickedMatched.value.length}）`))
/* 开关式: 全选只追加命中未选项 (既有已选顺序不动), 取消全选只移除命中且已选的 (筛选外已选保留) */
function bulkToggle(): void {
  if (!matchedSelectable.value.length) return
  picked.value = allMatchedPicked.value
    ? picked.value.filter((v) => !matchedSelectable.value.includes(v))
    : [...picked.value, ...unpickedMatched.value]
}

function isDisabled(v: string): boolean {
  return opts.value.some((o) => o.v === v && o.disabled === true)
}

/** 列表式勾选: 已选再点 = 取消, 未选点 = 勾上; 不清筛选词、不关面板 (连续勾选) */
function toggle(v: string): void {
  if (!v || isDisabled(v)) return
  picked.value = picked.value.includes(v)
    ? picked.value.filter((x) => x !== v)
    : [...picked.value, v]
  nextTick(() => inp.value?.focus())
}
/* 上下键跳过 disabled 候选；找不到下一个可选项就停在原位 */
function nextEnabled(from: number, step: 1 | -1): number {
  for (let i = from + step; i >= 0 && i < shown.value.length; i += step) {
    if (!shown.value[i]?.disabled) return i
  }
  return from
}
function drop(v: string): void {
  if (props.disabled) return
  picked.value = picked.value.filter((x) => x !== v)
}
/* 框内清空钮 (2026-11-06): 只清本框已选, 不碰页面别的筛选 (页面级「清空筛选」另管) */
const canClear = computed(() => !props.disabled && picked.value.length > 0)
function clearAll(): void {
  if (!canClear.value) return
  picked.value = []
  q.value = ''
  idx.value = 0
}
/* 「+N」悬停浮层: 展示全部已选 (含已显示项), 按已选顺序; 鼠标可移入浮层滚动看长名单 */
const moreOpen = ref(false)
const moreUp = ref(false)
let moreTimer: ReturnType<typeof setTimeout> | undefined
function cancelMoreClose(): void {
  clearTimeout(moreTimer)
  moreTimer = undefined
}
function openMore(): void {
  cancelMoreClose()
  if (moreCount.value <= 0) return
  /* 下方装不下 200px 浮层且上方空间更大时向上翻 */
  const r = shell.value?.getBoundingClientRect()
  if (r) {
    const down = window.innerHeight - r.bottom
    moreUp.value = down < 204 && r.top > down
  }
  moreOpen.value = true
}
function scheduleMoreClose(): void {
  cancelMoreClose()
  moreTimer = setTimeout(() => {
    moreTimer = undefined
    moreOpen.value = false
  }, 150)
}
watch([moreCount, isSingle], () => {
  if (moreCount.value <= 0 || !isSingle.value) {
    cancelMoreClose()
    moreOpen.value = false
  }
})
onBeforeUnmount(cancelMoreClose)
/* 组词结束: 按输入框落字文本回写 q 并复位高亮 (照参考件 handleCompositionEnd); 面板重新露候选 */
function onCompositionEnd(e: CompositionEvent): void {
  composing.value = false
  idx.value = 0
  q.value = (e.target as HTMLInputElement).value
  open.value = true
}
function onKey(e: KeyboardEvent): void {
  // 输入法组词期间 (拼音候选未落字) 所有键盘命令让给输入法: 退格只删拼音, 回车只落候选,
  // 否则会删掉最后一个已选项 / 把高亮项选进去。e.isComposing 与 composing 双保险 (Safari 键序差异)
  if (composing.value || e.isComposing) return
  if (e.key === 'ArrowDown') {
    e.preventDefault()
    open.value = true
    idx.value = nextEnabled(idx.value, 1)
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    idx.value = nextEnabled(idx.value, -1)
  } else if (e.key === 'Enter') {
    e.preventDefault()
    const o = shown.value[idx.value]
    if (o && !o.disabled) toggle(o.value)
  } else if (e.key === 'Backspace' && !q.value && picked.value.length) {
    drop(picked.value[picked.value.length - 1] ?? '')
  } else if (e.key === 'Escape') {
    if (open.value) {
      open.value = false
      e.stopPropagation()
    }
  }
}
function focusBox(): void {
  if (props.disabled) return
  open.value = true
  inp.value?.focus()
}
/* 父组件校验失败聚焦首错用 (T1 toast 样板, 照原生 input 的 ref.focus() 同位) */
defineExpose({ focus: focusBox })
/* 失焦晚一拍再关：点候选是 mousedown 先到，关早了那一下点不中。
   计时器可撤: 120ms 内焦点回来就作废 (OaSelect 同款, 连点闪退的另一半) */
let closeTimer: ReturnType<typeof setTimeout> | undefined
function cancelClose(): void {
  clearTimeout(closeTimer)
  closeTimer = undefined
}
function onFocus(): void {
  cancelClose()
  open.value = true
}
function onBlur(): void {
  cancelClose()
  closeTimer = setTimeout(() => {
    closeTimer = undefined
    open.value = false
    q.value = ''
  }, 120)
}
/* 壳上按下不抢焦点 (OaSelect 同款): 点 chip 空白/× /清空钮/箭头区都不让内框失焦, 打字框本身放行 */
function onShellDown(e: MouseEvent): void {
  const t = e.target as Element | null
  // 浮层内允许原生交互 (滚动条拖动/文本): 不抢默认行为
  if (!props.disabled && e.target !== inp.value && !t?.closest('.ppk-more-pop')) e.preventDefault()
}
/* 点壳 = 开合切换; 点打字框只开不关 (正在搜); 弹层里的点击不算 (候选走 mousedown) */
function onShellClick(e: Event): void {
  if (props.disabled) return
  const t = e.target as Element | null
  if (t?.closest('.oa-pop') || t?.closest('.ppk-more-pop') || inPopover(t)) return
  if (open.value && t !== inp.value) {
    open.value = false
    q.value = ''
    return
  }
  focusBox()
}

/* quickAdd (样式统一 刀5, 照抄 OaSelect): 面板底部新增项, 只在有打字且候选里没有同名项时出;
   忙态期间禁用防重复提交; 成功后清空输入留面板, 调用方把新值加进 options 或直接 pick。 */
const adding = ref(false)
const canQuickAdd = computed(() => {
  const t = q.value.trim()
  return props.quickAdd !== undefined && t !== '' && !opts.value.some((o) => o.t === t)
})
async function doQuickAdd(): Promise<void> {
  const act = props.quickAdd?.act
  if (!act || adding.value) return
  adding.value = true
  try {
    await act(q.value.trim())
    q.value = ''
    idx.value = 0
  } finally {
    adding.value = false
  }
}
</script>

<template>
  <div
    ref="shell"
    class="ppk"
    :class="{ 'ppk-one': isSingle, 'ppk-search': hasInputText, 'ppk-w': !hasWidthClass, on: open, dis: disabled, 'has-clr': canClear, up }"
    :aria-controls="popId"
    @mousedown="onShellDown"
    @click="onShellClick"
  >
    <div
      ref="innerEl"
      class="ppk-inner"
    >
      <!-- chips: 单行按实测宽度显前 N 项 +「+N」; 多行逐个换行全显 (无 +N) -->
      <span
        v-if="picked.length"
        class="ppk-chips"
      >
        <span
          v-for="v in visiblePicked"
          :key="v"
          class="tag-chip ppk-chip"
        >
          <span
            v-oa-tip="detailOf(v)"
            class="ppk-name"
          >{{ labelOf(v) }}</span>
          <button
            v-if="!disabled"
            type="button"
            class="x-tag"
            :aria-label="`移除 ${labelOf(v)}`"
            @click.stop="drop(v)"
          >
            ×
          </button>
        </span>
        <span
          v-if="moreCount > 0"
          class="ppk-more"
          @mouseenter="openMore"
          @mouseleave="scheduleMoreClose"
        >+{{ moreCount }}</span>
      </span>
      <input
        v-if="!disabled"
        ref="inp"
        v-model="q"
        class="ppk-inp"
        autocomplete="off"
        spellcheck="false"
        :placeholder="picked.length ? '' : placeholder"
        @focus="onFocus"
        @blur="onBlur"
        @input="open = true; idx = 0"
        @compositionstart="composing = true"
        @compositionend="onCompositionEnd"
        @keydown="onKey"
      >
      <span
        v-else-if="!picked.length"
        class="ppk-none"
      >
        未指定
      </span>
    </div>
    <!-- 单行实测条: 同字体同结构的离屏副本, 只量宽不参与布局; 余数用 +已选总数 宽上限 -->
    <div
      v-if="isSingle && picked.length"
      ref="measureEl"
      class="ppk-measure"
      aria-hidden="true"
    >
      <span
        v-for="v in picked"
        :key="v"
        class="tag-chip ppk-mchip"
      >
        <span
          class="ppk-mname"
          :data-m="labelOf(v)"
        />
        <span
          v-if="!disabled"
          class="ppk-mx"
          data-m="×"
        />
      </span>
      <!-- 测量文本走伪元素 attr(), 不落真实文本节点: 不让隐藏副本污染 textContent 断言/读屏 -->
      <span
        class="ppk-mmore"
        :data-m="`+${picked.length}`"
      />
    </div>
    <!-- 「+N」悬停浮层: 按已选顺序列全部已选项 (含框内已显示项), 长名单可移入滚动 -->
    <div
      v-if="moreOpen && moreCount > 0"
      class="ppk-more-pop"
      :class="{ up: moreUp }"
      role="tooltip"
      @mouseenter="cancelMoreClose"
      @mouseleave="scheduleMoreClose"
    >
      <div
        v-for="v in picked"
        :key="v"
        class="ppk-more-row"
      >
        {{ detailOf(v) }}
      </div>
    </div>
    <!-- 右缘控件区: 绝对定位在壳的右内边距里 (壳按有无清空钮让位), chips 再多也压不到 -->
    <span class="ppk-end">
      <button
        v-if="canClear"
        v-oa-tip="'清空已选'"
        type="button"
        class="ppk-clr"
        aria-label="清空已选"
        @click.stop="clearAll"
      >
        <X class="ppk-clr-ic" />
      </button>
      <ChevronDown
        class="ppk-chev"
        :class="{ flip: open }"
        aria-hidden="true"
      />
    </span>
    <Teleport to="body">
      <div
        v-if="open && !disabled"
        :id="popId"
        ref="popRef"
        class="oa-pop oa-pop-fixed"
        :class="{ up }"
        :style="popStyle"
        @mousedown.prevent
      >
        <!-- 显示方式 (多选显示统一刀): 逐框独立切换, 与全选/清空分开, 不碰已选/搜索/勾选态 -->
        <div
          class="oa-pop-mode"
          role="radiogroup"
          aria-label="显示方式"
        >
          <span class="oa-mode-label">显示方式</span>
          <span class="oa-mode-seg">
            <button
              type="button"
              role="radio"
              class="oa-mode-btn"
              :class="{ on: isSingle }"
              :aria-checked="isSingle ? 'true' : 'false'"
              @click="setMode('single')"
            >
              单行显示
            </button>
            <button
              type="button"
              role="radio"
              class="oa-mode-btn"
              :class="{ on: !isSingle }"
              :aria-checked="!isSingle ? 'true' : 'false'"
              @click="setMode('multi')"
            >
              多行显示
            </button>
          </span>
        </div>
        <!-- 工具栏 (批量选择刀): 已选计数不随筛选变; 全选/取消全选只作用于当前筛选命中的非 disabled 项。
             在 listbox 之外 (工具栏不是选项), quickAdd 仍在 listbox 之后 -->
        <div class="oa-pop-bar">
          <span class="oa-bar-count">已选 {{ picked.length }}/{{ selectableCount }}</span>
          <span class="oa-bar-acts">
            <button
              type="button"
              class="oa-bar-btn"
              :disabled="!matchedSelectable.length"
              @click="bulkToggle"
            >
              {{ bulkLabel }}
            </button>
            <button
              type="button"
              class="oa-bar-btn"
              :disabled="!canClear"
              @click="clearAll"
            >
              清空
            </button>
          </span>
        </div>
        <div
          role="listbox"
          aria-multiselectable="true"
        >
          <div
            v-for="(o, i) in shown"
            :key="o.value"
            class="oa-opt"
            :class="{ cur: i === idx && !o.disabled, sel: picked.includes(o.value), 'cursor-not-allowed text-ink-3 opacity-50': o.disabled }"
            role="option"
            :aria-selected="picked.includes(o.value) ? 'true' : 'false'"
            :aria-disabled="o.disabled ? 'true' : undefined"
            @mousedown.prevent="toggle(o.value)"
            @mouseenter="idx = i"
          >
            <span
              class="oa-box"
              aria-hidden="true"
            ><Check
              v-if="picked.includes(o.value)"
              class="oa-box-ic"
            /></span>{{ o.label }}
          </div>
          <div
            v-if="!shown.length"
            class="oa-empty"
          >
            {{ opts.length ? '无匹配项' : emptyText }}
          </div>
        </div>
        <!-- quickAdd: 只有打了字才有新增入口; mousedown.prevent 保住输入框焦点 -->
        <div
          v-if="canQuickAdd"
          class="oa-opt oa-add"
          :class="{ dis: adding }"
          role="button"
          @mousedown.prevent="void doQuickAdd()"
        >
          {{ adding ? '新增中…' : `${props.quickAdd?.text ?? '+ 新增'}「${q.trim()}」` }}
        </div>
      </div>
    </Teleport>
  </div>
</template>

<style scoped src="./MultiSelect.css"></style>
