<script setup lang="ts">
// 统一日期时间控件 (分钟粒度): 原生 <input type="datetime-local"> 薄封装, 根节点即 input, attrs 透传。
// v-model 值 = 后端线上形「yyyy-MM-dd HH:mm:ss」(空 = 空串); 与 datetime-local 的「T」形互转只在
// 这里一处 (utils/format 单源), 调用方永远不见「T」形; 认不出的串 (如后端兜底文案「未设置」) 显空。
// 跟 v-model 同用 input 事件实时回写: 原生控件分段编辑中途值可能短暂为空, 调用方要按「清空」处理
// 就按清空处理 (任务中心清时间清提醒即此口径)。
// 点击任意处弹原生选择面板 (utils/nativePicker 单源)。
import { computed } from 'vue'
import { dateTimeLocalOf, dateTimeTextOf } from '@/utils/format'
import { openNativePicker } from '@/utils/nativePicker'

const model = defineModel<string>({ default: '' })
const local = computed(() => dateTimeLocalOf(model.value))

function onInput(e: Event): void {
  model.value = dateTimeTextOf((e.target as HTMLInputElement).value)
}
</script>

<template>
  <input
    :value="local"
    type="datetime-local"
    class="inp"
    @input="onInput"
    @click="openNativePicker"
  >
</template>
