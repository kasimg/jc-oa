<script setup lang="ts">
defineProps<{ expanded: boolean }>()
defineEmits<{ toggle: [] }>()
</script>

<template>
  <button
    type="button"
    class="btn xs shrink-0"
    :aria-expanded="expanded"
    @click.stop="$emit('toggle')"
  >
    {{ expanded ? '收起执行明细' : '展开执行明细' }}
  </button>
</template>
