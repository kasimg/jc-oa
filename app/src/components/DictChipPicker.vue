<script setup lang="ts">
import { shallowRef } from "vue";

import BizButton from "@/components/BizButton.vue";
import { submitWithToast } from "@/data/feedback";
import { useDictStore } from "@/data/dict";

/** 字典 chips 选择器（对齐 web 验收环节/项目标签交互，UI 按 app 习惯）：
 *  点选切换；ordered 时已选项带序号徽标（顺序=点选顺序，与 web 语义一致）；
 *  dictCode + canAdd 齐备时出「+ 新增」就地快捷添加（存字典并自动勾上，权限闸在挂点）。 */
const props = defineProps<{
  modelValue: string[];
  options: string[];
  label: string;
  placeholder?: string;
  ordered?: boolean;
  disabled?: boolean;
  dictCode?: string;
  canAdd?: boolean;
}>();
const emit = defineEmits<{ "update:modelValue": [value: string[]] }>();

const dict = useDictStore();
const adding = shallowRef(false);
const newName = shallowRef("");
const saving = shallowRef(false);

function toggle(opt: string): void {
  if (props.disabled) return;
  const has = props.modelValue.includes(opt);
  emit("update:modelValue", has ? props.modelValue.filter((x) => x !== opt) : [...props.modelValue, opt]);
}

function orderOf(opt: string): number {
  return props.modelValue.indexOf(opt) + 1;
}

function cancelAdd(): void {
  adding.value = false;
  newName.value = "";
}

async function saveNew(): Promise<void> {
  if (saving.value || props.dictCode == null) return;
  try {
    saving.value = true;
    const name = await submitWithToast(`已添加「${newName.value.trim()}」`, () => dict.appendDict(props.dictCode!, newName.value));
    emit("update:modelValue", [...props.modelValue, name]);
    cancelAdd();
  } catch {
    // 拒因（重名等）已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <view class="dcp">
    <view class="dcp__head">
      <text class="dcp__label">{{ label }}</text>
    </view>
    <view v-if="options.length > 0 || canAdd" class="dcp__chips">
      <view
        v-for="opt in options"
        :key="opt"
        class="dcp__chip"
        :class="{ 'dcp__chip--on': modelValue.includes(opt), 'dcp__chip--disabled': disabled }"
        @click="toggle(opt)"
      >
        <text v-if="ordered && orderOf(opt) > 0" class="dcp__chip-idx">{{ orderOf(opt) }}.</text>
        <text>{{ opt }}</text>
      </view>
      <template v-if="canAdd && dictCode != null && !disabled">
        <view v-if="!adding" class="dcp__chip dcp__chip--add" @click="adding = true">
          <text>+ 新增</text>
        </view>
        <template v-else>
          <input v-model="newName" class="dcp__input" placeholder="新名称" maxlength="32" />
          <BizButton size="small" :loading="saving" @click="saveNew">存</BizButton>
          <BizButton size="small" variant="plain" @click="cancelAdd">取消</BizButton>
        </template>
      </template>
    </view>
    <text v-else class="dcp__empty">{{ placeholder ?? "暂无可选项" }}</text>
  </view>
</template>

<style scoped>
.dcp {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
  padding: 24rpx 0;
}

.dcp__head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.dcp__label {
  font-size: 28rpx;
  color: var(--oa-color-text);
}

.dcp__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  align-items: center;
}

.dcp__chip {
  display: flex;
  align-items: center;
  gap: 6rpx;
  padding: 10rpx 26rpx;
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-tint-neutral);
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.dcp__chip--on {
  background-color: var(--oa-tint-primary);
  color: var(--oa-color-primary);
  font-weight: 500;
}

.dcp__chip--disabled {
  opacity: 0.6;
}

.dcp__chip--add {
  border: 2rpx dashed var(--oa-color-line);
  background-color: transparent;
}

.dcp__chip-idx {
  font-variant-numeric: tabular-nums;
}

.dcp__input {
  flex: 1;
  min-width: 200rpx;
  padding: 10rpx 20rpx;
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-tint-neutral);
  font-size: 24rpx;
}

.dcp__empty {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}
</style>
