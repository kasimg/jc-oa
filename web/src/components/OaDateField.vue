<script setup lang="ts">
// 统一日期控件 (样式统一 刀1 收编四形态): kind = date(默认) / datetime / time / month。
// 根节点即 input, class/disabled/min/max 走 attrs 透传 (存量消费方零改动); 右侧 📅 由原生
// picker indicator 承担, 点框任意处即弹面板 (utils/nativePicker 单源)。
// 值形与后端线上形同款, 不转换 —— 唯一例外是 datetime 的 T 形互转 (utils/format 单源,
// 调用方永远不见「T」形)。收编原 OaDateTimeField/OaTimeField 两独立件 (存量迁移归刀6)。
// year (页面模板统一 刀0): 年份只有 number 一种原生表达, text 输入易落非数字 —— 原生 type="number"
// + min 1970 / max 2100 / step 1, 值仍是字符串。
import { computed, useTemplateRef } from 'vue'
import { dateTimeLocalOf, dateTimeTextOf } from '@/utils/format'
import { openNativePicker } from '@/utils/nativePicker'

const props = withDefaults(defineProps<{
  kind?: 'date' | 'datetime' | 'time' | 'month' | 'year'
}>(), { kind: 'date' })

const model = defineModel<string>({ default: '' })

const nativeType = computed(() => (props.kind === 'datetime' ? 'datetime-local' : props.kind === 'year' ? 'number' : props.kind))
const shown = computed(() => (props.kind === 'datetime' ? dateTimeLocalOf(model.value) : model.value))

/** year 档的数值边界 (仅 year 时透传, 其余形态零新增属性) */
const yearAttrs = computed(() => (props.kind === 'year' ? { min: '1970', max: '2100', step: '1' } : {}))

function onInput(e: Event): void {
  const v = (e.target as HTMLInputElement).value
  model.value = props.kind === 'datetime' ? dateTimeTextOf(v) : v
}

// 面板收起冷却 (2026-11-16 三轮定案 5): 原生面板被外部点击收起时会先 blur 输入框, 紧随的那一下
// click 又落回框上 showPicker() —— 用户看到「收起后立刻又弹出」。blur 后 200ms 内不再弹。
const COOLDOWN = 200
let coolUntil = 0

function onPickerClick(e: MouseEvent): void {
  if (Date.now() < coolUntil) return
  openNativePicker(e)
}
function onBlur(): void {
  coolUntil = Date.now() + COOLDOWN
}

// 模板 ref 落在 input 上 (ProjNewModal/ProjEditDrawer/AssetFormModal「必填缺失聚焦」的用法)
const root = useTemplateRef<HTMLInputElement>('root')
function focus(): void {
  root.value?.focus()
}
defineExpose({ focus })
</script>

<template>
  <input
    ref="root"
    v-bind="yearAttrs"
    :value="shown"
    :type="nativeType"
    class="inp"
    @input="onInput"
    @click="onPickerClick"
    @blur="onBlur"
  >
</template>
