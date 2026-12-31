<script setup lang="ts">
// 统一纯时分控件 (HH:mm, 无日期锚点, ADR 0028 工单 02):
// 委托 OaDateField(kind="time") 渲染全自绘触发框 + Teleport 视口定位弹层，
// 彻底移除原生 <input type="time"> 外观。值形与后端同款不转换，保留 focus() 暴露。
import { useTemplateRef } from 'vue'
import OaDateField from '@/components/OaDateField.vue'

const model = defineModel<string>({ default: '' })
const fieldRef = useTemplateRef<InstanceType<typeof OaDateField>>('fieldRef')

function focus(): void {
  fieldRef.value?.focus()
}
defineExpose({ focus })
</script>

<template>
  <OaDateField
    ref="fieldRef"
    v-model="model"
    kind="time"
  />
</template>
