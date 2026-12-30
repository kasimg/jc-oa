<script setup lang="ts">
// 统一纯时分控件 (HH:mm, 无日期锚点): 原生 <input type="time"> 薄封装, 排班作息这类「每日循环」
// 时刻专用; 带日期的时刻用 OaDateTimeField。值形与后端同款不转换, 根节点即 input, attrs 透传。
// 点击任意处弹原生选择面板 (utils/nativePicker 单源)。
import { openNativePicker } from '@/utils/nativePicker'

const model = defineModel<string>({ default: '' })
</script>

<template>
  <input
    v-model="model"
    type="time"
    class="inp"
    @click="openNativePicker"
  >
</template>
