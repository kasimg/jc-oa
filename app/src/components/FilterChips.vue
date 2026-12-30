<script setup lang="ts">
export interface ChipOption {
  label: string;
  value: string;
  count?: number;
}

const props = defineProps<{ options: ChipOption[]; modelValue: string }>();
const emit = defineEmits<{ "update:modelValue": [value: string] }>();

function tap(option: ChipOption): void {
  if (option.value !== props.modelValue) emit("update:modelValue", option.value);
}
</script>

<template>
  <!-- 筛选条单源（红线 B6）：多行平铺不横滑，count 角标随选项传入。 -->
  <view class="chips">
    <view
      v-for="opt in props.options"
      :key="opt.value"
      class="chips__chip"
      :class="{ 'chips__chip--on': opt.value === props.modelValue }"
      hover-class="chips__chip--hover"
      :hover-start-time="40"
      @click="tap(opt)"
    >
      <text>{{ opt.label }}</text>
      <text v-if="opt.count != null" class="chips__count">{{ opt.count }}</text>
    </view>
  </view>
</template>

<style scoped>
.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  width: 100%;
}

.chips__chip {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
  padding: 10rpx 26rpx;
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-color-surface);
  box-shadow: 0 2rpx 8rpx rgba(20, 40, 60, 0.06);
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.chips__chip--on {
  background-color: var(--oa-color-primary);
  color: #ffffff;
  font-weight: 500;
}

.chips__chip--hover {
  opacity: 0.85;
}

.chips__count {
  font-size: 22rpx;
  opacity: 0.75;
}
</style>
