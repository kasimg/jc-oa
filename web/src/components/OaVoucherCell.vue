<script setup lang="ts">
// 凭证栅格单元格 (ADR 0023): 浅灰右对齐标签列 + 右控件列; 单行 33px，
// 聚焦格内 1.5px 湖蓝内框，报错态红框 + 右侧紧凑报错胶囊 (不增高行高)。
import { computed } from 'vue'

const props = withDefaults(defineProps<{
  label: string
  required?: boolean
  span?: 1 | 2 | 3 | '1' | '2' | '3' | 'full'
  error?: string
  readonly?: boolean
  disabled?: boolean
  /** 多行控件 (OaTextarea / AttachPicker) 允许增高并顶对齐标签 */
  multiline?: boolean
  /** 等宽字体辅助 (账号/编码等) */
  mono?: boolean
}>(), {
  required: false,
  span: 1,
  error: '',
  readonly: false,
  disabled: false,
  multiline: false,
  mono: false,
})

const spanCls = computed(() => {
  const s = String(props.span)
  if (s === 'full') return 'oa-vcell-span-full'
  if (s === '3') return 'oa-vcell-span-3'
  if (s === '2') return 'oa-vcell-span-2'
  return ''
})
</script>

<template>
  <div
    class="oa-vcell"
    :class="[
      spanCls,
      {
        'is-error': !!error,
        'is-readonly': readonly,
        'is-disabled': disabled,
        'is-multi': multiline,
        'is-mono': mono,
      },
    ]"
  >
    <label class="oa-vcell-lbl">
      <span>{{ label }}<span
        v-if="required"
        class="oa-vcell-req text-down"
        aria-hidden="true"
      >*</span></span>
    </label>
    <div class="oa-vcell-ctl">
      <div class="oa-vcell-body">
        <slot />
      </div>
      <span
        v-if="error"
        class="oa-vcell-err"
        role="alert"
      >{{ error }}</span>
    </div>
  </div>
</template>
