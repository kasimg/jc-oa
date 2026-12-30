<script setup lang="ts">
// 金额/数值原子件 (ADR 0023): 等宽 tabular-nums 右对齐 + 可选前缀/后缀/步进器。
// 独立态自带描边与 34px 高; 置于 .oa-vgrid 凭证栅格内自动切换无框嵌入态。
import { ref } from 'vue'
import { Minus, Plus } from 'lucide-vue-next'

const props = withDefaults(defineProps<{
  prefix?: string
  suffix?: string
  min?: number
  max?: number
  step?: number
  placeholder?: string
  disabled?: boolean
  readonly?: boolean
  stepper?: boolean
  align?: 'right' | 'left'
}>(), {
  prefix: '',
  suffix: '',
  min: undefined,
  max: undefined,
  step: 1,
  placeholder: '',
  disabled: false,
  readonly: false,
  stepper: false,
  align: 'right',
})

const model = defineModel<number | null>({ default: 0 })
const inp = ref<HTMLInputElement | null>(null)

function clamp(v: number): number {
  let n = v
  if (props.min !== undefined && n < props.min) n = props.min
  if (props.max !== undefined && n > props.max) n = props.max
  return n
}

function onInput(e: Event): void {
  const raw = (e.target as HTMLInputElement).value
  if (raw === '') {
    model.value = null
    return
  }
  const n = Number(raw)
  if (!Number.isNaN(n)) model.value = n
}

function bump(dir: -1 | 1): void {
  if (props.disabled || props.readonly) return
  const base = model.value ?? 0
  // 消除浮点尾数误差 (如 0.1 + 0.2)
  const next = Number((base + dir * props.step).toFixed(6))
  model.value = clamp(next)
}

function focus(): void {
  inp.value?.focus()
}
defineExpose({ focus })
</script>

<template>
  <div
    class="oanf"
    :class="{ dis: disabled, ro: readonly }"
  >
    <span
      v-if="prefix"
      class="oanf-pre"
    >{{ prefix }}</span>
    <input
      ref="inp"
      type="number"
      class="oanf-inp font-mono tabular-nums"
      :class="align === 'left' ? 'text-left' : 'text-right'"
      :value="model ?? ''"
      :min="min"
      :max="max"
      :step="step"
      :placeholder="placeholder"
      :disabled="disabled"
      :readonly="readonly"
      @input="onInput"
    >
    <span
      v-if="suffix"
      class="oanf-suf"
    >{{ suffix }}</span>
    <div
      v-if="stepper"
      class="oanf-steps"
    >
      <button
        type="button"
        class="oanf-step"
        aria-label="减少"
        :disabled="disabled || readonly || (min !== undefined && (model ?? 0) <= min)"
        @click="bump(-1)"
      >
        <Minus class="h-3 w-3" />
      </button>
      <button
        type="button"
        class="oanf-step"
        aria-label="增加"
        :disabled="disabled || readonly || (max !== undefined && (model ?? 0) >= max)"
        @click="bump(1)"
      >
        <Plus class="h-3 w-3" />
      </button>
    </div>
  </div>
</template>

<style scoped>
.oanf {
  display: flex;
  align-items: center;
  gap: 5px;
  width: 100%;
  height: 34px;
  padding: 0 9px;
  border: 1px solid var(--color-line-2);
  border-radius: var(--radius-sm);
  background: var(--color-bg);
  transition: border-color 0.15s, box-shadow 0.15s;
}
.oanf:hover:not(.dis):not(.ro) {
  border-color: var(--color-ink-3);
}
.oanf:focus-within:not(.dis):not(.ro) {
  border-color: var(--color-accent);
  box-shadow: 0 0 0 3px var(--color-accent-soft);
}
.oanf.dis {
  background: var(--color-panel-2);
  color: var(--color-ink-3);
  cursor: not-allowed;
}
.oanf.ro {
  background: var(--color-page);
}
.oanf-pre,
.oanf-suf {
  flex: none;
  font-size: 12px;
  color: var(--color-ink-3);
  user-select: none;
}
.oanf-inp {
  flex: 1 1 0%;
  min-width: 0;
  width: 100%;
  border: 0;
  outline: 0;
  background: transparent;
  font-size: 12.5px;
  color: var(--color-ink);
  padding: 0;
}
.oanf-inp:disabled {
  color: var(--color-ink-3);
  cursor: not-allowed;
}
/* 隐藏浏览器原生上下箭头，步进统一走显式 stepper 按钮 */
.oanf-inp::-webkit-outer-spin-button,
.oanf-inp::-webkit-inner-spin-button {
  -webkit-appearance: none;
  margin: 0;
}
.oanf-inp[type='number'] {
  -moz-appearance: textfield;
}
.oanf-steps {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin-left: 2px;
}
.oanf-step {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border: 1px solid var(--color-line);
  border-radius: 5px;
  background: var(--color-page);
  color: var(--color-ink-2);
  transition: background-color 0.15s, color 0.15s;
}
.oanf-step:hover:not(:disabled) {
  background: var(--color-accent-soft);
  color: var(--color-accent);
  border-color: var(--color-accent);
}
.oanf-step:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
</style>
