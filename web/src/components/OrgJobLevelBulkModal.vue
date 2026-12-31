<script setup lang="ts">
// 职级批量建级弹窗 — 原站 bulk_add 按「职等数组」批量造级, 命名「分组名-职等」;
// 已占用的职等由服务端跳过 (重复点击幂等), 结果提示实际新建数。
import { computed, reactive, ref, watch } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { ORG_JOB_CHANNELS, ORG_JOB_GROUPS, bulkAddJobLevels } from '@/data/org'
import { submitWithToast, toast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ channelId: '', groupId: '', gradeText: '1,2,3' })
const { isDirty } = useFormDirty(form, open)

const groupOptions = computed(() => ORG_JOB_GROUPS.filter(
  (g) => g.supChannelId === form.channelId,
))

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 通道原 <option value="" disabled> 请选择通道 →
// 改 placeholder 不加空值槽; 分组头留空值槽 (词面照原「不分组（直挂通道）」), 值域不动
const channelSelectOpts = ORG_JOB_CHANNELS.map((c) => ({ v: c.id, t: c.name }))
const groupSelectOpts = computed(() => [
  { v: '', t: '不分组（直挂通道）' },
  ...groupOptions.value.map((g) => ({ v: g.id, t: g.name })),
])

/** 逗号/空格分隔 → 去重升序整数数组; 越界元素由服务端原句兜底, 前端先给一句人话 */
const grades = computed<number[]>(() => {
  const out = new Set<number>()
  for (const part of form.gradeText.split(/[\s,，]+/)) {
    if (!part) continue
    const n = Number(part)
    if (Number.isInteger(n)) out.add(n)
  }
  return [...out].sort((a, b) => a - b)
})

watch(open, (isOpen) => {
  if (!isOpen) return
  Object.assign(form, {
    channelId: ORG_JOB_CHANNELS[0]?.id ?? '',
    groupId: '',
    gradeText: '1,2,3',
  })
})

function onChannelChange(): void {
  if (!groupOptions.value.some((g) => g.id === form.groupId)) form.groupId = ''
}

function fillRange(start: number, end: number): void {
  form.gradeText = Array.from({ length: end - start + 1 }, (_, i) => start + i).join(',')
}

async function save(): Promise<void> {
  if (busy.value) return
  if (!grades.value.length) {
    toast('请填写至少一个职等', 'warn')
    return
  }
  busy.value = true
  let created = 0
  const ok = await submitWithToast(async () => {
    created = await bulkAddJobLevels(form.channelId, form.groupId, grades.value)
  }, '')
  if (ok) {
    toast(created ? `已新建 ${created} 个职级` : '所选职等都已存在，未新建')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    title="按职等批量建级"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="所属通道"
          required
        >
          <OaSelect
            v-model="form.channelId"
            class="w-full"
            size="md"
            :options="channelSelectOpts"
            placeholder="请选择通道"
            @update:model-value="onChannelChange"
          />
        </OaFormField>
        <OaFormField label="所属分组">
          <OaSelect
            v-model="form.groupId"
            class="w-full"
            size="md"
            :disabled="!form.channelId || !groupOptions.length"
            :options="groupSelectOpts"
          />
        </OaFormField>
        <OaFormField
          label="职等（1~100）"
          required
          span="full"
        >
          <input
            v-model="form.gradeText"
            class="inp h-9 w-full text-[13px]"
            placeholder="如 1,2,3,4"
          >
          <div class="mt-2 flex flex-wrap gap-1.5">
            <button
              class="btn xs"
              type="button"
              @click="fillRange(1, 6)"
            >
              1~6
            </button>
            <button
              class="btn xs"
              type="button"
              @click="fillRange(1, 10)"
            >
              1~10
            </button>
            <button
              class="btn xs"
              type="button"
              @click="fillRange(11, 20)"
            >
              11~20
            </button>
          </div>
        </OaFormField>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy || !form.channelId || !grades.length"
          @click="save"
        >
          <Plus class="h-3.5 w-3.5" /> {{ busy ? '创建中…' : '批量创建' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
