<script setup lang="ts">
// 搜索框唯一件 (2026-11-16 三轮定案 3): 此前全站 36 处手写「.inp + pl-9 + Search 图标」复制,
// 图标位有 left-[9px]/left-3/left-2.5/left-3.5 四种、清除钮两种, 已漂 —— 收成一件。
// 与 .inp / OaSelect / MultiSelect 同族: 同边框、同高度档、同宽度四档。
// 落值时机: 防抖 300ms 单源; 回车/失焦/清空立即。
import { onBeforeUnmount, shallowRef, watch } from 'vue'
import { Search, X } from 'lucide-vue-next'

withDefaults(defineProps<{
  placeholder?: string
  disabled?: boolean
  /** 34 = 表单档 (与 .inp 同高) / 36 = 筛选条档 (与 OaSelect md 同高) */
  size?: 34 | 36
  /** 宽度四档; fill = 撑满容器 (缺省) */
  width?: 's' | 'm' | 'l' | 'fill'
  /** 有值时出 ×, 点它回空 */
  clearable?: boolean
}>(), {
  placeholder: '搜索…',
  disabled: false,
  size: 34,
  width: 'fill',
  clearable: false,
})

const model = defineModel<string>({ default: '' })

/** 输入防抖时长: 全站唯一定义处 (行内单源, 不暴露 props) */
const DEBOUNCE_MS = 300

/** 本地草稿: 打字只动这里, 静默满 300ms 才落回 model; 外部改 model 时由 watch 回显同步 */
const draft = shallowRef(model.value)
const composing = shallowRef(false)
let pendingTimer: ReturnType<typeof setTimeout> | undefined

function cancelPending(): void {
  if (pendingTimer !== undefined) {
    clearTimeout(pendingTimer)
    pendingTimer = undefined
  }
}

/** 防抖排队: 静默满 300ms 才落值; 已有 pending 以最后一次输入为准 */
function schedule(): void {
  cancelPending()
  pendingTimer = setTimeout(() => {
    pendingTimer = undefined
    if (draft.value !== model.value) model.value = draft.value
  }, DEBOUNCE_MS)
}

/** 立即落值 (回车/失焦/清空共用): 取消 pending 后写回 model, 相同值不重复 emit */
function flush(): void {
  cancelPending()
  if (draft.value !== model.value) model.value = draft.value
}

function onInput(e: Event): void {
  if (composing.value) return // 输入法组词期间由浏览器托管, 组词结束统一取
  draft.value = (e.target as HTMLInputElement).value
  if (draft.value === '') {
    flush() // 删光/原生搜索清除 = 立即落空串, 并取消旧值 pending
    return
  }
  schedule()
}

/** 组词期间 input 已忽略, 结束时取最终词面再走防抖 (不落中间拼音串) */
function onCompositionEnd(e: Event): void {
  composing.value = false
  draft.value = (e.target as HTMLInputElement).value
  if (draft.value === '') {
    flush()
    return
  }
  schedule()
}

/** 输入法选词回车不算提交 (仓内 MenuSearch 同款先例); 普通回车立即落值 */
function onEnter(e: KeyboardEvent): void {
  if (e.isComposing) return
  flush()
}

function onBlur(e: Event): void {
  composing.value = false
  const v = (e.target as HTMLInputElement).value
  if (draft.value !== v) draft.value = v
  flush()
}

function clearText(): void {
  draft.value = ''
  flush()
}

// 外部程序改 model (父级重置/查询钮回灌) → 草稿回显同步并取消 pending;
// 只写草稿不写 model, 反向不触发落值循环。
watch(model, (v) => {
  cancelPending()
  if (draft.value !== v) draft.value = v
})

onBeforeUnmount(cancelPending)
</script>

<template>
  <span
    class="relative block"
    :class="width === 'fill' ? 'w-full' : width === 's' ? 'iw-s' : width === 'm' ? 'iw-m' : 'iw-l'"
  >
    <Search class="pointer-events-none absolute left-[9px] top-1/2 h-[15px] w-[15px] -translate-y-1/2 text-ink-3" />
    <input
      :value="draft"
      type="search"
      class="inp pl-9"
      :class="[size === 36 ? 'h-9 rounded-[9px]' : '', clearable && draft ? 'pr-8' : '']"
      :placeholder="placeholder"
      :disabled="disabled"
      @input="onInput"
      @compositionstart="composing = true"
      @compositionend="onCompositionEnd"
      @keydown.enter="onEnter"
      @blur="onBlur"
    >
    <button
      v-if="clearable && draft && !disabled"
      type="button"
      class="absolute right-1.5 top-1/2 grid h-5 w-5 -translate-y-1/2 cursor-pointer place-items-center rounded-[5px] text-ink-3 hover:bg-panel-2 hover:text-ink"
      aria-label="清空"
      @click="clearText"
    >
      <X class="h-3 w-3" />
    </button>
  </span>
</template>
