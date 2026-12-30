<script setup lang="ts">
import BizButton from "@/components/BizButton.vue";

const props = defineProps<{ text: string; hint?: string; actionText?: string }>();
const emit = defineEmits<{ action: [] }>();

function onAction(): void {
  emit("action");
}
</script>

<template>
  <view class="empty">
    <view class="empty__mark">
      <text class="empty__mark-text">{{ props.text.slice(0, 1) }}</text>
    </view>
    <text class="empty__title">{{ props.text }}</text>
    <text v-if="props.hint" class="empty__hint">{{ props.hint }}</text>
    <BizButton v-if="props.actionText" variant="plain" size="small" class="empty__btn" @click="onAction">
      {{ props.actionText }}
    </BizButton>
  </view>
</template>

<style scoped>
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16rpx;
  padding: 20vh 48rpx 0;
}

.empty__mark {
  width: 108rpx;
  height: 108rpx;
  border-radius: 32rpx;
  background-color: var(--oa-tint-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 8rpx;
}

.empty__mark-text {
  font-size: 44rpx;
  font-weight: 600;
  color: var(--oa-color-primary);
}

.empty__title {
  font-size: 28rpx;
  font-weight: 500;
  color: var(--oa-color-text-secondary);
}

.empty__hint {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
  text-align: center;
}

.empty__btn {
  margin-top: 16rpx;
}
</style>
