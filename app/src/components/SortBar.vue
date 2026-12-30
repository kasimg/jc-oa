<script setup lang="ts">
import type { SortOption, SortState } from "@/biz/sort";

/** 排序条（列表公共件）：列出该页全部可排字段，点未选中项 = 按它默认方向排；
 *  点已选中项 = 切换升/降。方向用箭头文字标在字段后面，不另占一行。 */
const props = defineProps<{ options: SortOption[]; modelValue: SortState }>();
const emit = defineEmits<{ "update:modelValue": [value: SortState] }>();

function tap(option: SortOption): void {
  if (option.key === props.modelValue.key) {
    emit("update:modelValue", { key: option.key, desc: !props.modelValue.desc });
    return;
  }
  emit("update:modelValue", { key: option.key, desc: option.desc !== false });
}
</script>

<template>
  <view class="sorts">
    <view
      v-for="opt in props.options"
      :key="opt.key"
      class="sorts__chip"
      :class="{ 'sorts__chip--on': opt.key === props.modelValue.key }"
      hover-class="sorts__chip--hover"
      :hover-start-time="40"
      @click="tap(opt)"
    >
      <text>{{ opt.label }}</text>
      <text v-if="opt.key === props.modelValue.key" class="sorts__arrow">
        {{ props.modelValue.desc ? "↓" : "↑" }}
      </text>
    </view>
  </view>
</template>

<style scoped>
.sorts {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  width: 100%;
}

.sorts__chip {
  display: inline-flex;
  align-items: center;
  gap: 6rpx;
  padding: 8rpx 22rpx;
  border-radius: var(--oa-radius-pill);
  border: 2rpx solid var(--oa-color-line);
  background-color: transparent;
  font-size: 22rpx;
  color: var(--oa-color-text-secondary);
}

.sorts__chip--on {
  border-color: var(--oa-color-primary);
  color: var(--oa-color-primary);
  font-weight: 500;
}

.sorts__chip--hover {
  opacity: 0.85;
}

.sorts__arrow {
  font-size: 22rpx;
}
</style>
