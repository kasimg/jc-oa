<script setup lang="ts">
// 紧凑行内开关原子件 (ADR 0023): 复用全局 .switch 令牌体系，提供 role="switch" 语义与启停词面。
const props = withDefaults(defineProps<{
  label?: string
  onText?: string
  offText?: string
  disabled?: boolean
}>(), {
  label: '',
  onText: '',
  offText: '',
  disabled: false,
})

const model = defineModel<boolean>({ default: false })

function toggle(): void {
  if (props.disabled) return
  model.value = !model.value
}
</script>

<template>
  <label
    class="oa-sw"
    :class="{ dis: disabled }"
  >
    <button
      type="button"
      role="switch"
      class="oa-sw-btn"
      :class="{ 'is-on': model }"
      :aria-checked="model"
      :disabled="disabled"
      @click="toggle"
    />
    <span
      v-if="model ? onText : offText"
      class="oa-sw-txt"
    >{{ model ? onText : offText }}</span>
    <span
      v-else-if="label"
      class="oa-sw-txt"
    >{{ label }}</span>
  </label>
</template>

<style scoped>
.oa-sw {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  color: var(--color-ink-2);
  cursor: pointer;
  user-select: none;
}
.oa-sw.dis {
  opacity: 0.55;
  cursor: not-allowed;
}
.oa-sw-btn {
  position: relative;
  flex: none;
  width: 32px;
  height: 18px;
  padding: 0;
  border: 0;
  border-radius: 999px;
  background: var(--color-line-2);
  cursor: pointer;
  transition: background-color 0.16s ease;
}
.oa-sw-btn::after {
  content: '';
  position: absolute;
  left: 2px;
  top: 2px;
  width: 14px;
  height: 14px;
  border-radius: 999px;
  background: var(--color-bg);
  box-shadow: var(--shadow-card);
  transition: transform 0.16s ease;
}
.oa-sw-btn.is-on {
  background: var(--color-accent);
}
.oa-sw-btn.is-on::after {
  transform: translateX(14px);
}
.oa-sw-btn:disabled {
  cursor: not-allowed;
}
.oa-sw-txt {
  white-space: nowrap;
}
</style>
