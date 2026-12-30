<script setup lang="ts">
import BizButton from "@/components/BizButton.vue";

/** 审批动作成对规格单源（红线 B7 审批成对规格）：同尺寸同高、驳回左（danger-plain 描边）、通过右（primary 实底），
 *  与 BizFab 圆钮款共享同一语义规格。只收「通过/驳回」成对场景，单动作仍用 BizButton。 */
const props = withDefaults(defineProps<{ passText?: string; rejectText?: string; disabled?: boolean }>(), {
  passText: "通过",
  rejectText: "驳回",
  disabled: false,
});
const emit = defineEmits<{ pass: []; reject: [] }>();
</script>

<template>
  <view class="apair">
    <BizButton variant="danger-plain" size="small" class="apair__btn" :disabled="props.disabled" @click="emit('reject')">
      {{ props.rejectText }}
    </BizButton>
    <BizButton size="small" class="apair__btn" :disabled="props.disabled" @click="emit('pass')">
      {{ props.passText }}
    </BizButton>
  </view>
</template>

<style scoped>
.apair {
  display: flex;
  gap: 16rpx;
}

.apair__btn {
  flex: 1;
}
</style>
