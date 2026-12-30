<script setup lang="ts" generic="T">
// 批量赋值控件 (薪资档案编辑形态刀 2026-11-29): 选中条内联一行 —— 列选择 + 值输入 + 应用/取消。
// 只出无 options 的 number/text 可编辑列 (下拉列值域固定, 批量塞同一个值对不上选项; D5);
// 值为空或数字列非有限数字时应用钮禁用。确认框与逐格保存归 OaTable (本件不弹窗、不写业务文案)。
import { computed, shallowRef } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'

const props = defineProps<{
  /** 可赋值列 (父级已过滤: type editable && onSave && 无 options) */
  cols: OaCol<T>[]
}>()

const emit = defineEmits<{
  apply: [{ col: OaCol<T>; value: string | number }]
  cancel: []
}>()

const colKey = shallowRef('')
const raw = shallowRef('')
const col = computed(() => props.cols.find((c) => c.key === colKey.value))
const numeric = computed(() => col.value?.num === true)
const colOpts = computed(() => props.cols.map((c) => ({ v: c.key, t: c.title })))
const canApply = computed(() => {
  if (!col.value) return false
  const v = raw.value.trim()
  if (v === '') return false
  return !numeric.value || Number.isFinite(Number(v))
})

/** 换列清值: 数字/文本输入形态不同, 旧串可能不合法 */
function onColChange(v: string): void {
  colKey.value = v
  raw.value = ''
}

function apply(): void {
  if (!canApply.value || !col.value) return
  emit('apply', { col: col.value, value: numeric.value ? Number(raw.value) : raw.value.trim() })
}
</script>

<template>
  <div class="flex flex-wrap items-center gap-2">
    <OaSelect
      class="iw-m"
      placeholder="选择工资项目"
      :options="colOpts"
      :model-value="colKey"
      @update:model-value="onColChange"
    />
    <input
      v-model="raw"
      class="inp h-8 iw-s"
      :type="numeric ? 'number' : 'text'"
      :placeholder="numeric ? '数值' : '文本'"
    >
    <button
      type="button"
      class="btn primary h-8"
      :disabled="!canApply"
      @click="apply"
    >
      应用
    </button>
    <button
      type="button"
      class="btn h-8"
      @click="emit('cancel')"
    >
      取消
    </button>
  </div>
</template>