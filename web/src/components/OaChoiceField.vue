<script lang="ts">
export type ChoiceLayout = 'col' | 'row' | 'grid-2' | 'grid-3' | 'grid-4' | 'segmented'
export type ChoiceTone = 'accent' | 'up' | 'down' | 'warn'
export interface ChoiceOption { v: string, t: string, tone?: ChoiceTone }
</script>

<script setup lang="ts">
// 单选/勾选统一件 (2026-11-16 三轮定案 6): 此前原生 radio/checkbox 散落 76 处 / 41 文件,
// 每处各自写 h-4 w-4 accent-accent 与 gap —— 布局也各写一套。本件收口: 16px + accent 唯一,
// 布局五档 (col 竖排缺省 / row 横排换行 / grid-2/3/4) + segmented 分段器 (ADR 0023: 2–4 项短枚举)。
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
const LAYOUT_CLS: Record<Exclude<ChoiceLayout, 'segmented'>, string> = {
  col: 'flex flex-col gap-2',
  row: 'flex flex-wrap items-center gap-x-5 gap-y-2',
  'grid-2': 'grid grid-cols-2 gap-x-5 gap-y-2',
  'grid-3': 'grid grid-cols-3 gap-x-5 gap-y-2',
  'grid-4': 'grid grid-cols-4 gap-x-5 gap-y-2',
}
const layoutCls = computed(() => (props.layout === 'segmented' ? '' : LAYOUT_CLS[props.layout]))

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

function segToneCls(o: ChoiceOption): string {
  if (!isOn(o.v)) return ''
  return `is-on is-${o.tone ?? 'accent'}`
}
</script>

<template>
  <div
    v-if="layout === 'segmented'"
    class="oa-seg"
    :class="{ dis: disabled }"
    :role="type === 'radio' ? 'radiogroup' : 'group'"
  >
    <button
      v-for="o in opts"
      :key="o.v"
      type="button"
      class="oa-seg-btn"
      :class="segToneCls(o)"
      :role="type === 'radio' ? 'radio' : undefined"
      :aria-checked="type === 'radio' ? isOn(o.v) : undefined"
      :aria-pressed="type === 'check' ? isOn(o.v) : undefined"
      :disabled="disabled"
      @click="toggle(o.v)"
    >
      {{ o.t }}
    </button>
  </div>
  <div
    v-else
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

<style scoped>
.oa-seg {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 2px;
  border-radius: 7px;
  background: var(--color-panel-2);
}
.oa-seg.dis {
  opacity: 0.6;
}
.oa-seg-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 24px;
  padding: 0 10px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-ink-2);
  white-space: nowrap;
  transition: background-color 0.14s, color 0.14s, box-shadow 0.14s;
}
.oa-seg-btn:hover:not(:disabled):not(.is-on) {
  color: var(--color-ink);
}
.oa-seg-btn.is-on {
  font-weight: 600;
  box-shadow: var(--shadow-card);
}
.oa-seg-btn.is-accent {
  background: var(--color-bg);
  color: var(--color-accent);
}
.oa-seg-btn.is-up {
  background: var(--color-up-soft);
  color: var(--color-up);
}
.oa-seg-btn.is-down {
  background: var(--color-down-soft);
  color: var(--color-down);
}
.oa-seg-btn.is-warn {
  background: var(--color-warn-soft);
  color: var(--color-warn);
}
.oa-seg-btn:disabled {
  cursor: not-allowed;
}
</style>
