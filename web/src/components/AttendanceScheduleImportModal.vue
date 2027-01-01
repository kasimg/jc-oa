<script setup lang="ts">
// 排班 Excel 矩阵导入弹窗 (排班改造刀): 下载模板 + 上传解析 + 整批校验错误清单。
// 契约: 空白格=清空该员工当天已有排班; 任意错误整批不写入 (错误清单原样展示)。
import { ref, watch } from 'vue'
import { Download, Upload, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  downloadScheduleImportTemplate,
  importAttendanceSchedule,
  type ScheduleImportError,
} from '@/data/attendanceScheduleImport'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  groupId: string
  groupName: string
  month: string
  rangeText: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const file = ref<File | null>(null)
const errors = ref<ScheduleImportError[]>([])
const { isDirty } = useFormDirty(() => `${file.value?.name ?? ''}|${errors.value.length}`, open)

watch(open, (isOpen) => {
  if (isOpen) {
    file.value = null
    errors.value = []
  }
})

function onPick(e: Event): void {
  const input = e.target as HTMLInputElement
  const picked = input.files?.[0] ?? null
  file.value = picked
  errors.value = []
}

async function downloadTemplate(): Promise<void> {
  if (busy.value) return
  await submitWithToast(() => downloadScheduleImportTemplate(props.groupId, props.month),
    '已下载排班导入模板')
}

async function doImport(): Promise<void> {
  const picked = file.value
  if (!picked || busy.value) return
  if (!props.groupId || !props.month) {
    toast('请先选择排班制考勤组与周期', 'err')
    return
  }
  busy.value = true
  const ok = await submitWithToast(async () => {
    const res = await importAttendanceSchedule(props.groupId, props.month, picked)
    if (!res.imported) {
      errors.value = res.errors
      throw new Error('导入校验未通过，请按错误清单修正后重试')
    }
    errors.value = []
    toast(`已导入排班：写入 ${res.filled} 格，清空 ${res.cleared} 格`, 'ok')
  }, '')
  busy.value = false
  if (ok) {
    emit('saved')
    open.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    title="导入排班"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-3 space-y-4">
      <div class="rounded-[10px] border border-line bg-panel px-3.5 py-3 text-[12.5px] leading-[1.8] text-ink-2">
        <div>考勤组：<strong class="text-ink">{{ groupName || '—' }}</strong></div>
        <div>当前周期：<strong class="text-ink">{{ month }}（{{ rangeText }}）</strong></div>
      </div>

      <div class="rounded-[10px] border border-dashed border-line px-3.5 py-3 text-[12px] leading-[1.7] text-ink-3">
        <p>
          按模板填写「姓名 / 账号」与各日期班次（如「白班」「十七班」「休息」）；
          班次名须与班次库一致。整批全量校验，任一格错误整批不写入。
        </p>
        <p class="mt-1 font-semibold text-warn">
          注意：空白单元格会清空该员工当天已有排班，请填好全部日期后再导入。
        </p>
        <button
          type="button"
          class="btn sm mt-2"
          :disabled="busy || !groupId"
          data-test="download-template"
          @click="downloadTemplate"
        >
          <Download class="h-3.5 w-3.5" />下载模板
        </button>
      </div>

      <div class="flex flex-wrap items-center gap-2">
        <label class="btn primary cursor-pointer">
          <Upload class="h-3.5 w-3.5" />选择 Excel 文件
          <input
            type="file"
            class="hidden"
            accept=".xlsx,.xls"
            data-test="import-file"
            @change="onPick"
          >
        </label>
        <span
          v-if="file"
          class="text-[12.5px] text-ink-2"
          data-test="picked-file"
        >{{ file.name }}</span>
        <span
          v-else
          class="text-[12.5px] text-ink-3"
        >仅支持 .xlsx / .xls，不超过 10MB</span>
      </div>

      <div
        v-if="errors.length"
        class="rounded-[10px] border border-down/40 bg-down-soft/40 px-3 py-2"
        data-test="import-errors"
      >
        <div class="mb-1.5 text-[12.5px] font-semibold text-down">
          共 {{ errors.length }} 处错误，本次未写入任何排班：
        </div>
        <div class="max-h-60 overflow-auto">
          <div class="text-[12px]">
            <div class="grid grid-cols-[54px_1fr_1fr_2fr] gap-2 text-ink-3">
              <span>行</span>
              <span>员工</span>
              <span>日期</span>
              <span>原因</span>
            </div>
            <div
              v-for="(e, i) in errors"
              :key="i"
              class="grid grid-cols-[54px_1fr_1fr_2fr] gap-2 border-t border-line/60 py-1"
            >
              <span class="text-ink-3">{{ e.row ? `第${e.row}行` : '表头' }}</span>
              <span>{{ e.employeeName || '—' }}</span>
              <span>{{ e.workDate || '—' }}</span>
              <span class="text-down">{{ e.message }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          :disabled="busy"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" />取消
        </button>
        <button
          class="btn primary"
          :disabled="busy || !file || !groupId"
          data-test="do-import"
          @click="doImport"
        >
          <Upload class="h-3.5 w-3.5" />{{ busy ? '导入中…' : '开始导入' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>