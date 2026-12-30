<script setup lang="ts">
import type { ChainStep } from "@/biz/states";

withDefaults(defineProps<{ steps: ChainStep[]; inverse?: boolean }>(), { inverse: false });
</script>

<template>
  <view class="chain" :class="{ 'chain--inverse': inverse }">
    <template v-for="(step, i) in steps" :key="step.label">
      <view v-if="i > 0" class="chain__sep" />
      <view class="chain__step" :class="`chain__step--${step.state}`">
        <view class="chain__dot" />
        <text class="chain__label">{{ step.label }}</text>
      </view>
    </template>
  </view>
</template>

<style scoped>
.chain {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8rpx;
  margin-top: 18rpx;
}

.chain__sep {
  width: 20rpx;
  height: 2rpx;
  background-color: var(--oa-color-line);
}

.chain__step {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
}

.chain__dot {
  width: 12rpx;
  height: 12rpx;
  border-radius: 50%;
  background-color: var(--oa-tint-neutral);
}

.chain__label {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.chain__step--done .chain__dot {
  background-color: var(--oa-color-primary);
}
.chain__step--done .chain__label {
  color: var(--oa-color-text-secondary);
}

.chain__step--now .chain__dot {
  background-color: var(--oa-color-primary);
  box-shadow: 0 0 0 6rpx var(--oa-tint-primary);
}
.chain__step--now .chain__label {
  color: var(--oa-color-primary);
  font-weight: 500;
}

.chain__step--back .chain__dot {
  background-color: var(--oa-color-danger);
  box-shadow: 0 0 0 6rpx var(--oa-tint-danger);
}
.chain__step--back .chain__label {
  color: var(--oa-color-danger);
  font-weight: 500;
}

/* 深色 hero 卡内反白款：label/已过节点走白色系，回退节点用浅珊瑚保持语义。 */
.chain--inverse .chain__sep {
  background-color: rgba(255, 255, 255, 0.35);
}

.chain--inverse .chain__label {
  color: var(--oa-on-hero-dim);
}

.chain--inverse .chain__step--done .chain__dot {
  background-color: var(--oa-color-on-primary);
}
.chain--inverse .chain__step--done .chain__label {
  color: var(--oa-color-on-primary);
}

.chain--inverse .chain__step--now .chain__dot {
  background-color: var(--oa-color-on-primary);
  box-shadow: 0 0 0 6rpx rgba(255, 255, 255, 0.3);
}
.chain--inverse .chain__step--now .chain__label {
  color: var(--oa-color-on-primary);
}

.chain--inverse .chain__step--back .chain__dot {
  background-color: #ffc2ba;
  box-shadow: 0 0 0 6rpx rgba(255, 194, 186, 0.3);
}
.chain--inverse .chain__step--back .chain__label {
  color: #ffc2ba;
}
</style>
