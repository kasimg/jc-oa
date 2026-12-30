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
import { computed, nextTick, ref, shallowRef, useAttrs } from 'vue'
import { Check, ChevronDown, X } from 'lucide-vue-next'
import { filterOptions } from '@/biz/selectSearch'
import { useFlipUp } from '@/composables/useFlipUp'

const props = withDefaults(defineProps<{
  options?: (string | { v: string, t: string, disabled?: boolean })[]
  placeholder?: string
  disabled?: boolean
  /** 没有候选时面板里那句话 —— 说清楚为什么空，比「无匹配项」有用 */
  emptyText?: string
  /** 形态② quickAdd: 面板底部「+ 新增「<当前输入>」」项; act 由调用方注入 (写字典/权限/回执归它,
   *  组件只管入口与忙态)。成功后清空输入并留面板, 调用方负责把新值加进 options 或直接 pick。 */
  quickAdd?: { text?: string, act: (q: string) => Promise<void> }
  /** 单行档: 定高一行, 只露首标签 +「+N」(N = 已选数 - 1), 悬停 oa-tip 看全量。默认单行
   *  (2026-11-16 翻默认: 折行撑高会把表单行/抽屉顶得跳, 全站统一单行, 「一眼看全」由悬停兜底);
   *  要折行全显 = 显式 `:single-line="false"`。高度只有一档 36px, 与 OaSelect md / 搜索框 h-9
   *  同高 (2026-11-06 筛选条等高刀: 原 sm=32px 档随筛选条统一 36px 退役, 单行与否从尺寸档解耦成本开关)
   *  2026-11-18 刀2: 单行原「整块 chips 溢出省略号」改「首标签(≤120px 省略)+N」, 计数看得见 */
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

const opts = computed(() => props.options.map((o) => (typeof o === 'string' ? { v: o, t: o } : o)))
const labelOf = (v: string): string => opts.value.find((o) => o.v === v)?.t || v

const q = ref('')
const open = ref(false)
const idx = ref(0)
/* 输入法组词态: 组词期 v-model 不落 q, 退格分支只看 !q 会把最后一项删掉 */
const composing = shallowRef(false)
const inp = ref<HTMLInputElement | null>(null)
const shell = ref<HTMLElement | null>(null)
/* 弹层向上翻 (样式统一 刀1 补翻转, 与 OaSelect 完全对偶): 判定单源 composables/useFlipUp */
const up = useFlipUp(() => shell.value, open)

/* 壳宽缺省 160px (2026-11-18 刀2): 消费方显式给了宽度类 (iw-* / w-*) 就让位, 不落缺省类,
   免 scoped 选择器压过它的 utility */
const attrs = useAttrs()
const hasWidthClass = computed(() => typeof attrs.class === 'string'
  && attrs.class.split(/\s+/).some((c) => c.startsWith('w-') || c.startsWith('iw-')))

/* 单行档只露首标签 +「+N」: 首标签超宽省略上限 120px (CSS), 计数卡在 N>0 才出 */
const firstValue = computed(() => picked.value[0] ?? '')
const firstLabel = computed(() => labelOf(firstValue.value))
const moreCount = computed(() => picked.value.length - 1)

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
/* 单行档只露首标签 +「+N」后看不全, 悬停整串 (原生 title 已退役, oa-tip 指令 ≤80ms) */
const pickedText = computed(() => picked.value.map(labelOf).join('、'))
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
  if (!props.disabled && e.target !== inp.value) e.preventDefault()
}
/* 点壳 = 开合切换; 点打字框只开不关 (正在搜); 弹层里的点击不算 (候选走 mousedown) */
function onShellClick(e: Event): void {
  if (props.disabled) return
  const t = e.target as Element | null
  if (t?.closest('.oa-pop')) return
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
    :class="{ 'ppk-one': singleLine, 'ppk-w': !hasWidthClass, on: open, dis: disabled, 'has-clr': canClear, up }"
    @mousedown="onShellDown"
    @click="onShellClick"
  >
    <!-- chips 包一层: 单行档(默认)只渲染首标签 +「+N」, 悬停看全量; 折行退档 display:contents 逐个全显 -->
    <span
      v-if="picked.length"
      v-oa-tip="singleLine ? pickedText : undefined"
      class="ppk-chips"
    >
      <template v-if="singleLine">
        <span class="tag-chip ppk-chip">
          <span class="ppk-name">{{ firstLabel }}</span>
          <button
            v-if="!disabled"
            type="button"
            class="x-tag"
            :title="`移除 ${firstLabel}`"
            :aria-label="`移除 ${firstLabel}`"
            @click.stop="drop(firstValue)"
          >
            ×
          </button>
        </span>
        <span
          v-if="moreCount > 0"
          class="ppk-more"
        >+{{ moreCount }}</span>
      </template>
      <template v-else>
        <span
          v-for="v in picked"
          :key="v"
          class="tag-chip ppk-chip"
        >
          {{ labelOf(v) }}
          <button
            v-if="!disabled"
            type="button"
            class="x-tag"
            :title="`移除 ${labelOf(v)}`"
            :aria-label="`移除 ${labelOf(v)}`"
            @click.stop="drop(v)"
          >
            ×
          </button>
        </span>
      </template>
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
    <div
      v-if="open && !disabled"
      class="oa-pop"
    >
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
  </div>
</template>

<style scoped>
/* scoped 里禁 @apply（本仓约定，见 TablePager），直接用设计令牌 —— 数值照抄 SRC MultiSelect 的 .ppk*。
   弹层壳样式已收 main.css .oa-pop 族单源 (OaSelect 双件同壳 2026-11-05), 这里只管外框与输入区。 */
.ppk {
  position: relative;
  display: flex;
  flex-wrap: wrap; /* 折行退档 (:single-line="false") 全显; 默认被 .ppk-one 盖成 nowrap */
  align-items: center;
  gap: 5px;
  min-height: 36px;
  /* 右内边距 = 右缘控件区让位 (箭头 14 + 右距 10 + 间隙 6); 有清空钮再让一格 */
  padding: 4px 30px 4px 8px;
  border: 1px solid var(--color-line-2);
  border-radius: var(--radius-btn);
  background: var(--color-bg);
  cursor: text;
}
/* 缺省壳宽 160px (2026-11-18 刀2): 无显式宽度类才挂; 消费方 w-* / iw-* 由模板条件让位 */
.ppk-w {
  width: 160px;
}
.ppk.has-clr {
  padding-right: 52px;
}
/* 单行档 (默认): 定高 36px 与同排 OaSelect md / 搜索框 h-9 齐平; chips 不折行,
   放不下的收成「…」。字号 12.5px 与 OaSelect 同 (2026-11-06 治「大一号」—— 原输入框 font:inherit
   吃到浏览器默认 16px 撑到 37px) */
.ppk-one {
  flex-wrap: nowrap;
  height: 36px;
}
.ppk.on {
  border-color: var(--color-accent);
  box-shadow: 0 0 0 3px var(--color-accent-soft);
}
.ppk.dis {
  background: var(--color-panel-2);
  cursor: default;
}
.ppk-chips {
  display: contents;
}
/* 单行档 (默认): 首标签 +「+N」(2026-11-18 刀2) —— 弹性单行盒, 首标签 120px 上限内省略;
   「+N」不收缩, 空间不够时首标签让位保证计数可见; 全量走悬停 v-oa-tip */
.ppk-one .ppk-chips {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: 0 1 auto;
  min-width: 0;
  overflow: hidden;
  font-size: 12.5px;
  color: var(--color-ink-3);
}
.ppk-chip {
  margin: 0;
}
.ppk-one .ppk-chip {
  min-width: 0;
  max-width: 120px;
  flex: 0 1 auto;
  overflow: hidden;
}
.ppk-one .ppk-name {
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.ppk-more {
  flex: none;
  white-space: nowrap;
  font-size: 12.5px;
  color: var(--color-ink-3);
}
.ppk-inp {
  flex: 1 1 80px;
  min-width: 80px;
  border: 0;
  outline: 0;
  background: transparent;
  font: inherit;
  font-size: 12.5px;
  color: var(--color-ink);
  padding: 2px 0 2px 2px;
}
/* 单行档输入框留够打两三个字的宽, 其余让给 chips */
.ppk-one .ppk-inp {
  flex: 1 0 56px;
  min-width: 56px;
}
.ppk-end {
  position: absolute;
  right: 10px;
  top: 50%;
  transform: translateY(-50%);
  display: flex;
  align-items: center;
  gap: 6px;
}
.ppk-clr {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  padding: 0;
  border: 0;
  border-radius: 999px;
  background: var(--color-panel-2);
  color: var(--color-ink-3);
  cursor: pointer;
}
.ppk-clr:hover {
  background: var(--color-line-2);
  color: var(--color-ink);
}
.ppk-clr-ic {
  width: 11px;
  height: 11px;
}
/* 下拉箭头: 与 OaSelect 同款 (2026-11-05 全仓统一刀)。住右缘控件区 (壳右内边距里), 多行 chips 也压不到它 */
.ppk-chev {
  flex: none;
  width: 14px;
  height: 14px;
  color: var(--color-ink-3);
  transition: transform 0.15s;
  pointer-events: none;
}
.ppk-chev.flip {
  transform: rotate(180deg);
}
.ppk-none {
  font-size: 12.5px;
  color: var(--color-ink-3);
}
/* quickAdd 底部新增项 (照 OaSelect 同款): 与候选区分隔, 忙态灰字不可点 */
.oa-add {
  margin-top: 3px;
  padding-top: 7px;
  border-top: 1px dashed var(--color-line);
  color: var(--color-accent);
  font-weight: 700;
}
.oa-add.dis {
  color: var(--color-ink-3);
  cursor: default;
}
/* 列表式勾选行 (2026-11-25): 行首方框 + 已选实心对勾; 方框 aria-hidden, 可读名仍是选项文本 */
.oa-opt {
  display: flex;
  align-items: center;
}
.oa-box {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  width: 14px;
  height: 14px;
  margin-right: 8px;
  border: 1px solid var(--color-line-2);
  border-radius: 3px;
  background: var(--color-bg);
}
.oa-opt.sel .oa-box {
  border-color: var(--color-accent);
  background: var(--color-accent);
}
.oa-box-ic {
  width: 10px;
  height: 10px;
  color: var(--color-bg);
}
/* 原站全局 .x-tag（docs/reference/original.css），本仓无同类，收在组件里 */
.x-tag {
  border: 0;
  background: none;
  cursor: pointer;
  padding: 0 0 0 2px;
  line-height: 1;
  color: var(--color-ink-3);
  font-size: 13px;
  font-family: inherit;
}
</style>
