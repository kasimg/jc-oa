<script setup lang="ts">
import { computed } from "vue";

/** 按钮样式单源（红线 B4）：全 app 按钮只许五种语义变体，圆角形状内建死。
 *  <p><b>钦定样板 (仓根模板映射表引用)</b>: app 按钮照此五变体两档尺寸，禁裸 wd-button 自拼样式。</p>
 *  页面不许裸用 wd-button（arch-guard 机拦），统一从本组件出。 */
const props = withDefaults(
  defineProps<{
    /** primary 主操作 / plain 次要·取消 / danger 危险主操作 / danger-plain 危险次要 / on-hero 蓝(青)渐变卡上的主操作（白底反白） */
    variant?: "primary" | "plain" | "danger" | "danger-plain" | "on-hero";
    /** 两档尺寸：small 紧凑（卡片/成对钮）/ 缺省 medium；large 全仓未用不开放（要用先改本类型与契约测试） */
    size?: "small" | "medium";
    block?: boolean;
    loading?: boolean;
    disabled?: boolean;
  }>(),
  { variant: "primary", block: false, loading: false, disabled: false },
);

const emit = defineEmits<{ click: [] }>();

/** on-hero：白底+深主蓝字（token 内联压过 wd 主题色），浮在蓝/青渐变卡上；白底上字色对比 ≥5.6:1。 */
const heroStyle = computed(() =>
  props.variant === "on-hero"
    ? { background: "var(--oa-color-surface)", color: "var(--oa-color-primary-press)", border: "none" }
    : {},
);
</script>

<template>
  <wd-button
    round
    :plain="variant === 'plain' || variant === 'danger-plain'"
    :type="variant.startsWith('danger') ? 'error' : 'primary'"
    :custom-style="heroStyle"
    :size="size"
    :block="block"
    :loading="loading"
    :disabled="disabled"
    @click="emit('click')"
  >
    <slot />
  </wd-button>
</template>
