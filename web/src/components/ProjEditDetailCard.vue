<script setup lang="ts">
// 执行计价明细单卡 (自 ProjEditDrawer.vue 拆出控巨文件, ADR 0011 单源锁定展示)
import { toRef } from 'vue'
import { Trash2 } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import type { DetailDraft } from '@/biz/projPricingDraft'

const props = defineProps<{
  detail: DetailDraft
  index: number
  canDeleteSlot: boolean
  parentDisabled?: boolean
  typeOpts: Array<{ v: string; t: string }>
  unitOpts: Array<{ v: string; t: string }>
}>()
const emit = defineEmits<{ remove: [] }>()
const d = toRef(props, 'detail')
</script>

<template>
  <div class="mt-2 grid grid-cols-2 gap-x-4 gap-y-3 rounded-md border border-line bg-panel-2 p-2.5">
    <div class="col-span-2 flex items-center justify-between gap-2 text-[12px] font-semibold text-ink-2">
      <div class="flex flex-wrap items-center gap-2">
        <span>执行计价明细 {{ index + 1 }}</span>
        <span
          v-if="d.disabled"
          class="badge plain"
        >已停用</span>
        <span
          v-if="parentDisabled"
          class="text-[11px] font-normal text-ink-3"
        >所属客户计价行已停用</span>
        <span
          v-if="d.keyLocked === true"
          class="text-[11px] font-normal text-ink-3"
        >{{ (d.keyLockReasons ?? [])[0] || '关键字段已锁定' }}</span>
      </div>
      <div class="flex items-center gap-2">
        <button
          type="button"
          class="text-[11.5px] font-semibold text-accent hover:underline"
          @click="d.disabled = !d.disabled"
        >
          {{ d.disabled ? '恢复' : '停用' }}
        </button>
        <button
          v-if="canDeleteSlot && d.deleteLocked !== true"
          v-oa-tip="'删除本条明细'"
          class="rounded-md border border-line bg-panel p-1 text-down"
          @click="emit('remove')"
        >
          <Trash2 class="h-[13px] w-[13px]" />
        </button>
        <span
          v-else-if="d.deleteLocked === true"
          class="text-[11.5px] font-normal text-ink-3"
          :title="(d.deleteLockReasons ?? []).join('、')"
        >{{ (d.deleteLockReasons ?? [])[0] || '当前不可删除' }}</span>
      </div>
    </div>
    <div>
      <label class="text-[12px] font-semibold text-ink-2">数据类型 <span class="text-down">*</span></label>
      <input
        v-if="d.keyLocked === true"
        class="inp mt-1 h-9 w-full bg-panel text-[13px] text-ink-3"
        :value="d.type"
        :title="(d.keyLockReasons ?? []).join('、')"
        readonly
      >
      <OaSelect
        v-else
        v-model="d.type"
        class="mt-1 w-full"
        size="md"
        :options="typeOpts"
      />
    </div>
    <div>
      <label class="text-[12px] font-semibold text-ink-2">计价单位 <span class="text-down">*</span></label>
      <input
        v-if="d.keyLocked === true"
        class="inp mt-1 h-9 w-full bg-panel text-[13px] text-ink-3"
        :value="d.unit"
        :title="(d.keyLockReasons ?? []).join('、')"
        readonly
      >
      <OaSelect
        v-else
        v-model="d.unit"
        class="mt-1 w-full"
        size="md"
        :options="unitOpts"
      />
    </div>
    <div>
      <label class="text-[12px] font-semibold text-ink-2">队列</label>
      <input
        v-model="d.queue"
        class="inp mt-1 h-8 w-full text-[12.5px]"
        maxlength="100"
        placeholder="选填"
      >
    </div>
    <div>
      <label class="text-[12px] font-semibold text-ink-2">项目执行参考价</label>
      <input
        v-model="d.ap"
        class="inp mt-1 h-8 w-full text-[12.5px]"
        placeholder="项目 → 供应商"
      >
    </div>
    <div>
      <label class="text-[12px] font-semibold text-ink-2">手填完成量</label>
      <input
        v-model="d.doneManual"
        class="inp mt-1 h-8 w-full text-[12.5px]"
      >
    </div>
    <div>
      <label class="text-[12px] font-semibold text-ink-2">计价备注</label>
      <input
        v-model="d.remark"
        class="inp mt-1 h-8 w-full text-[12.5px]"
        maxlength="500"
        placeholder="选填"
      >
    </div>
  </div>
</template>
