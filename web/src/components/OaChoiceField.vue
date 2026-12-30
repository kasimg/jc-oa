<script lang="ts">
export type ChoiceLayout = 'col' | 'row' | 'grid-2' | 'grid-3' | 'grid-4'
export interface ChoiceOption { v: string, t: string }
</script>

<script setup lang="ts">
// 单选/勾选统一件 (2026-11-16 三轮定案 6): 此前原生 radio/checkbox 散落 76 处 / 41 文件,
// 每处各自写 h-4 w-4 accent-accent 与 gap —— 布局也各写一套。本件收口: 16px + accent 唯一,
// 布局五档 (col 竖排缺省 / row 横排换行 / grid-2/3/4), 间距组件定死 (消费方禁写 gap-*)。
import { computed } from 'vue'

const props = withDefaults(defineProps<{
  type?: 'radio' | 'check'
  options: (string | ChoiceOption)[]
  layout?: ChoiceLayout
  disabled?: boolean
  /** 单选 radio 的 name (同页多组单选时给, 不给则按浏览器默认分组) */
  name?: string
}>(), {
  type: 'radio',
  layout: 'col',
  disabled: false,
  name: undefined,
})

const model = defineModel<string | string[]>({ default: '' })

const opts = computed<ChoiceOption[]>(() => props.options.map((o) => (typeof o === 'string' ? { v: o, t: o } : o)))
const LAYOUT_CLS: Record<ChoiceLayout, string> = {
  col: 'flex flex-col gap-2',
  row: 'flex flex-wrap items-center gap-x-5 gap-y-2',
  'grid-2': 'grid grid-cols-2 gap-x-5 gap-y-2',
  'grid-3': 'grid grid-cols-3 gap-x-5 gap-y-2',
  'grid-4': 'grid grid-cols-4 gap-x-5 gap-y-2',
}
const layoutCls = computed(() => LAYOUT_CLS[props.layout])

function isOn(v: string): boolean {
  return props.type === 'radio' ? model.value === v : (model.value as string[]).includes(v)
}

function toggle(v: string): void {
  if (props.disabled) return
  if (props.type === 'radio') {
    model.value = v
    return
  }
  const cur = model.value as string[]
  model.value = cur.includes(v) ? cur.filter((x) => x !== v) : [...cur, v]
}
</script>

<template>
  <div
    :class="layoutCls"
    role="group"
  >
    <label
      v-for="o in opts"
      :key="o.v"
      class="flex items-center gap-2 text-[12.5px] text-ink-2"
      :class="disabled ? 'cursor-not-allowed opacity-60' : 'cursor-pointer'"
    >
      <input
        :type="type === 'radio' ? 'radio' : 'checkbox'"
        :name="type === 'radio' ? name : undefined"
        :checked="isOn(o.v)"
        :disabled="disabled"
        class="h-4 w-4 shrink-0 accent-accent"
        @change="toggle(o.v)"
      >
      <span>{{ o.t }}</span>
    </label>
  </div>
</template>
