<script lang="ts">
/**
 * OaEditableCell — 可编辑格子组件 (刀 C-1 可编辑格子基建 2026-11-11; 定案 19 双层抽象的内层)。
 * 纯编辑单元, 独立于 OaTable 直用 (任务量展开区迷你矩阵), 也被 OaTable `type:'editable'` 列
 * 桥接 (外层列配置即全部 —— 组件 props 不经 OaTable 透传, 三回调见 OaCol)。props+emits 零业务词。
 * 态机 idle→editing→saving→(成功回 idle / fail 红标): 点格就地 input, 回车/Tab 保存并 emit
 * advance 由宿主定位下一格 (组件不定位), Esc 取消, 失焦保存; dirty 检查 —— 值没变不发保存;
 * 保存失败回滚显示原值 + 红标 (下次交互/宿主值更新清除); saving 期 input 禁用防重入。
 * ▲徽标+历史浮层: historyLoader 配置即显, 点开懒加载 (每次打开重拉), 轻浮层照 ActionMenu 形态
 * (absolute 贴触发器, 不做 Teleport/翻转, 不引弹窗库); locked 锁态灰只读不进编辑 (▲ 仍可查)。
 * C-2 补 (2026-11-11, 首个真实业务消费者): marked 覆盖贴片徽标 (值染 warn) + onRevert 恢复回调
 * (贴片格 ↺ 钮, 点恢复不进编辑; 锁态不出钮 —— 写动作随锁走)。
 * 刀 E 补 (2026-11-12): type 'select' 值域下拉编辑器 (options 必配, 显示按值折 label; 点格开
 * 原生 select —— 格内轻编辑器非页面级下拉, 不进 OaSelect 统一口径, 值域白名单由宿主配置)
 * + 默认插槽 (display 态文本旁渲染宿主定制, 如考勤矩阵班次徽标; 编辑态隐藏)。
 * 值受控: 显示随 value prop, 保存成功由宿主行内回灌 (D4①); number 编辑器交数字、空串原样交出。
 * 编辑形态刀 (2026-11-29): 失焦一律退出编辑态 —— 没改值直接回 idle 不发保存; 回车同口径
 * (advance 照发); 已是编辑态时再 enter 直接返回 (输入框内点击冒泡到根节点不重置草稿);
 * locked 变真时在编辑态立刻回 idle (saving 不打断, fail 红标保留)。粘贴入口 pasteBlock:
 * 仅 number/text 编辑器挂 @paste, 剪贴板文本去末尾换行后仍含 tab/换行才拦截并交宿主 (多格块),
 * 单值不拦截照常进输入框; 拦截时落点格未保存草稿直接丢弃 (有意)。
 */
export interface OaCellHistoryItem {
  /** 变更时刻展示文案 */
  time: string
  /** 变更说明展示文案 (旧值→新值/操作人/理由由页面拼装, 组件零业务词) */
  text: string
}

/** select 编辑器选项 (刀 E; 值域白名单由宿主列配置给, 组件零业务词) */
export interface OaCellOption {
  /** 值 (提交给 onSave; 全程 String 键比较) */
  v: string | number
  /** 展示文案 (display 态按值折 label) */
  t: string
}
</script>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { RotateCcw, Triangle } from 'lucide-vue-next'

const props = withDefaults(defineProps<{
  /** 受控显示值 (宿主持有, 保存成功由宿主回灌) */
  value: string | number
  /** 编辑器类型: number 数字 / text 文本 / select 值域下拉 (options 必配; 缺省 text) */
  type?: 'number' | 'text' | 'select'
  /** select 编辑器选项 (值域白名单; 显示按值折 label) */
  options?: OaCellOption[]
  /** 锁态: 灰显只读, 点击不进编辑 (▲ 历史仍可查) */
  locked?: boolean
  /** 历史懒加载: 配置即显 ▲ 徽标, 点开取数 */
  historyLoader?: () => Promise<OaCellHistoryItem[]>
  /** 保存回调: reject = 失败 (回滚显示原值 + 红标) */
  onSave: (v: string | number) => Promise<void>
  /** 覆盖贴片标记 (C-2): 值染 warn 徽标色; 配 onRevert 即出 ↺ 恢复钮 (锁态不出) */
  marked?: boolean
  /** 恢复回调 (C-2 贴片格 ↺): reject 由宿主 toast 收口; 未配置不出钮 */
  onRevert?: () => Promise<void>
  /** 多格粘贴入口 (编辑形态刀): 配了才拦 tab/换行组成的块; 单值不拦 */
  pasteBlock?: (text: string) => void
}>(), { type: 'text', options: undefined, locked: false, historyLoader: undefined, marked: false, onRevert: undefined, pasteBlock: undefined })

const emit = defineEmits<{ advance: [dir: 1 | -1] }>()

type CellState = 'idle' | 'editing' | 'saving' | 'fail'
const state = shallowRef<CellState>('idle')
const draft = shallowRef('')
/** 编辑基准 (进编辑时的原值), dirty = 草稿偏离基准 */
const orig = shallowRef('')
const inp = ref<HTMLInputElement | null>(null)
const sel = ref<HTMLSelectElement | null>(null)
const root = ref<HTMLElement | null>(null)

const dirty = computed(() => draft.value !== orig.value)

/** select 选项值 → 展示文案 (未命中折原值, 照后端 textOf 兜底口径) */
const optionTextOf = (v: string | number): string =>
  props.options?.find((o) => String(o.v) === String(v))?.t ?? String(v)

/** 编辑器值: editing/saving 显草稿 (乐观), 其余显受控 value (fail 时宿主未回灌 = 原值, 即回滚);
 *  select 显示按值折 label */
const display = computed(() => (state.value === 'editing' || state.value === 'saving'
  ? draft.value
  : props.type === 'select' ? optionTextOf(props.value) : String(props.value)))

// 红态清除: 宿主值更新 (失败后他处回灌同格) 即视为新事实
watch(() => props.value, () => {
  if (state.value === 'fail') state.value = 'idle'
})

// 锁态联动 (编辑形态刀): 切查看时编辑中的格立刻退出; saving 不打断, fail 红标保留
watch(() => props.locked, (locked) => {
  if (locked && state.value === 'editing') state.value = 'idle'
})

async function enter(): Promise<void> {
  // 编辑中再 enter (根节点点击冒泡) 直接返回, 不重置草稿
  if (props.locked || state.value === 'saving' || state.value === 'editing') return
  orig.value = String(props.value)
  draft.value = orig.value
  state.value = 'editing'
  await nextTick()
  if (props.type === 'select') {
    sel.value?.focus()
    return
  }
  inp.value?.focus()
  inp.value?.select()
}

/** number 编辑器交数字 (v-model 对 type=number 输入框已自动转数字, 这里兜底字符串数字;
 *  非法输入原样交字符串由宿主侧校验, 空串原样交出) */
function outValue(v: string | number): string | number {
  if (typeof v === 'number') return v
  if (props.type !== 'number' || v.trim() === '') return v
  const n = Number(v)
  return Number.isFinite(n) ? n : v
}

function commit(): void {
  if (state.value !== 'editing') return
  if (!dirty.value) {
    state.value = 'idle' // 没改值不发保存 (失焦/回车一律退出编辑态)
    return
  }
  state.value = 'saving'
  const v = draft.value
  void props.onSave(outValue(v))
    .then(() => {
      if (state.value === 'saving') state.value = 'idle'
    })
    .catch(() => {
      if (state.value === 'saving') state.value = 'fail'
    })
}

function onBlur(): void {
  commit()
}

/** 多格粘贴入口 (编辑形态刀): 去末尾换行后仍含 tab/换行 = 块, 拦截交宿主; 单值照常进输入框 */
function onPaste(e: ClipboardEvent): void {
  const block = props.pasteBlock
  if (!block) return
  const raw = e.clipboardData?.getData('text/plain') ?? ''
  const text = raw.replace(/\r?\n$/, '') // Excel 单格复制末尾带换行
  if (!text.includes('\t') && !text.includes('\n')) return
  e.preventDefault()
  state.value = 'idle' // 未保存草稿直接丢弃 (有意)
  block(text)
}

// ──── ↺ 恢复 (C-2 贴片格): 写动作走宿主回调, 点恢复不进编辑; 进行中防重入 ────

const reverting = shallowRef(false)

async function doRevert(): Promise<void> {
  if (reverting.value || !props.onRevert) return
  reverting.value = true
  try {
    await props.onRevert()
  } finally {
    reverting.value = false
  }
}

function onKeydown(e: KeyboardEvent): void {
  if (e.key === 'Enter') {
    e.preventDefault()
    commit()
    emit('advance', 1)
  } else if (e.key === 'Tab') {
    commit()
    emit('advance', e.shiftKey ? -1 : 1)
  } else if (e.key === 'Escape') {
    state.value = 'idle'
  }
}

// ──── ▲历史浮层 (懒加载; 点外/Esc 关闭, 监听只在打开期间挂载 —— ActionMenu 先例) ────

const histOpen = shallowRef(false)
const histBusy = shallowRef(false)
const histItems = shallowRef<OaCellHistoryItem[] | null>(null)
const histErr = shallowRef('')

async function toggleHistory(): Promise<void> {
  if (histOpen.value) {
    histOpen.value = false
    return
  }
  histOpen.value = true
  const load = props.historyLoader
  if (!load) return
  histBusy.value = true
  histItems.value = null
  histErr.value = ''
  try {
    histItems.value = await load()
  } catch (e) {
    histErr.value = e instanceof Error ? e.message : '历史加载失败'
  } finally {
    histBusy.value = false
  }
}

function onDocClick(e: MouseEvent): void {
  if (histOpen.value && root.value && !root.value.contains(e.target as Node)) histOpen.value = false
}

function onDocKey(e: KeyboardEvent): void {
  if (e.key === 'Escape' && histOpen.value) histOpen.value = false
}

watch(histOpen, (opened) => {
  if (opened) {
    document.addEventListener('click', onDocClick)
    document.addEventListener('keydown', onDocKey)
  } else {
    document.removeEventListener('click', onDocClick)
    document.removeEventListener('keydown', onDocKey)
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onDocKey)
})
</script>

<template>
  <div
    ref="root"
    class="oa-ecell relative inline-flex max-w-full items-center gap-1"
    :class="{ locked, fail: state === 'fail', marked }"
    @click="enter"
  >
    <select
      v-if="type === 'select' && (state === 'editing' || state === 'saving')"
      ref="sel"
      v-model="draft"
      class="oa-ecell-sel"
      :disabled="state === 'saving'"
      @blur="onBlur"
      @change="commit"
      @keydown="onKeydown"
    >
      <option
        v-for="o in options ?? []"
        :key="String(o.v)"
        :value="String(o.v)"
      >
        {{ o.t }}
      </option>
    </select>
    <input
      v-else-if="state === 'editing' || state === 'saving'"
      ref="inp"
      v-model="draft"
      class="oa-ecell-inp"
      :type="type === 'number' ? 'number' : 'text'"
      :disabled="state === 'saving'"
      autocomplete="off"
      spellcheck="false"
      @blur="onBlur"
      @paste="onPaste"
      @keydown="onKeydown"
    >
    <template v-else>
      <span class="oa-ecell-text truncate">{{ display }}</span>
      <!-- 默认槽 (刀 E): display 态文本旁渲染宿主定制 (考勤矩阵班次徽标); 编辑态隐藏 -->
      <slot />
      <button
        v-if="historyLoader !== undefined"
        type="button"
        class="oa-ecell-hist"
        aria-label="修改历史"
        @click.stop="toggleHistory"
      >
        <Triangle class="h-3 w-3" />
      </button>
      <button
        v-if="marked && onRevert !== undefined && !locked"
        type="button"
        class="oa-ecell-revert"
        aria-label="恢复原值"
        :disabled="reverting"
        @click.stop="doRevert"
      >
        <RotateCcw class="h-3 w-3" />
      </button>
    </template>
    <div
      v-if="histOpen"
      class="absolute left-0 top-full z-[var(--z-popover)] mt-1 max-w-[260px] min-w-[140px] overflow-hidden rounded-[10px] border border-line bg-panel py-1 shadow-overlay"
    >
      <div
        v-if="histBusy"
        class="px-3 py-1.5 text-[12px] text-ink-3"
      >
        加载中…
      </div>
      <div
        v-else-if="histErr"
        class="px-3 py-1.5 text-[12px] text-down"
      >
        {{ histErr }}
      </div>
      <div
        v-else-if="!histItems?.length"
        class="px-3 py-1.5 text-[12px] text-ink-3"
      >
        暂无修改记录
      </div>
      <div
        v-else
        class="oa-scroll max-h-[200px] overflow-auto"
      >
        <div
          v-for="(h, i) in histItems"
          :key="i"
          class="border-b border-line px-3 py-1.5 last:border-0"
        >
          <div class="text-[11px] text-ink-3">
            {{ h.time }}
          </div>
          <div class="text-[12.5px] text-ink-2">
            {{ h.text }}
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.oa-ecell {
  cursor: pointer;
  min-height: 20px;
}
/* hover 提示可编辑 (锁态/红态除外) */
.oa-ecell:hover:not(.locked):not(.fail) .oa-ecell-text {
  color: var(--color-accent);
}
/* 覆盖贴片格 (C-2): 值染 warn 徽标色 —— 格底染色由宿主 cellStyle 打 td (网格贴片格) */
.oa-ecell.marked .oa-ecell-text {
  color: var(--color-warn);
  font-weight: 600;
}
.oa-ecell.locked {
  cursor: not-allowed;
  color: var(--color-ink-3);
}
.oa-ecell.fail .oa-ecell-text {
  color: var(--color-down);
}
.oa-ecell-inp {
  width: 100%;
  border: 1px solid var(--color-accent);
  border-radius: 6px;
  padding: 0 4px;
  font: inherit;
  color: var(--color-ink);
  background: var(--color-bg);
  outline: none;
  text-align: inherit; /* 跟随列对齐 (.num 右对齐列编辑中同样右对齐) */
}
/* select 编辑器 (刀 E): 原生下拉贴格宽, 其余对齐 input 编辑器 */
.oa-ecell-sel {
  width: 100%;
  border: 1px solid var(--color-accent);
  border-radius: 6px;
  padding: 0 2px;
  font: inherit;
  color: var(--color-ink);
  background: var(--color-bg);
  outline: none;
}
.oa-ecell-hist {
  flex: none;
  color: var(--color-warn);
  line-height: 0;
}
.oa-ecell-hist:hover {
  color: var(--color-accent);
}
.oa-ecell-revert {
  flex: none;
  color: var(--color-ink-3);
  line-height: 0;
}
.oa-ecell-revert:hover {
  color: var(--color-up);
}
/* 去数字格浏览器微调钮 (2026-11-29 人员筛选刀, 方案 §2.3); 键盘上下键/滚轮行为不动 */
.oa-ecell-inp[type='number']::-webkit-inner-spin-button,
.oa-ecell-inp[type='number']::-webkit-outer-spin-button {
  -webkit-appearance: none;
  margin: 0;
}
.oa-ecell-inp[type='number'] {
  appearance: textfield;
}
</style>
