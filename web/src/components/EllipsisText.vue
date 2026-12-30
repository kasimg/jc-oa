<script setup lang="ts">
// 表格长文本单行省略 + title 悬浮全量 (问题汇总 :56 点名公共组件: 一行放不下省略号+悬浮, 客户标签/项目名称·人名列共用)。
// text 既做悬浮文案; 默认槽可换富内容 (如名称列的详情链接, 悬浮仍出全量名称)。
// 空值显示「—」且不挂 title (与列表单元格空档惯例一致); 宿主 td 自带 max-w 才会触发省略。
withDefaults(defineProps<{ text?: string | null }>(), { text: '' })
</script>

<template>
  <span
    class="block truncate"
    :title="text || undefined"
  ><slot>{{ text || '—' }}</slot></span>
</template>
