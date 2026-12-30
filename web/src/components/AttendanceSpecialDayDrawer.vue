<script setup lang="ts">
// 组级特殊日期抽屉 — 按组列出台账 (日期/类型) + 新增编辑表单 + 行内删除
// 判定优先级单源在后端日历服务: 特殊日期 > 全局节假日 > 工作日位图; 同组同日期唯一 ATT-1058 原句上屏。
// 照 coding-write-modal 收口: 新增/编辑与删除都经 submitWithToast; 行内删除照成员抽屉先例不挂确认框
// (轻台账单行、逻辑删、误删可再建回)。
import { ref, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  SPECIAL_DAY_TYPES, deleteAttendanceSpecialDay,
  fetchAttendanceSpecialDays, saveAttendanceSpecialDay,
  type AttendanceSpecialDayRow,
} from '@/data/attendanceconfig'
import { attendanceSpecialDayTypeOpts as dayTypeSelectOpts } from '@/data/filters/attendance'
import type { AttendanceGroupRow } from '@/data/attendance'
import { readWithToast, submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标组 (列表「特殊日期」传入); null = 未选中 */
  group?: AttendanceGroupRow | null
}>()
const open = defineModel<boolean>('open', { default: false })

const rows = ref<AttendanceSpecialDayRow[]>([])
const loading = ref(false)

// ──── 台账表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页
// (批2 详情子表先例), 换组回第一页; 原自绘轻量表随壳统一 .tbl 形态 (批5 board 先例); 行「编辑/删除」
// 收编 actions (原 btn xs blue/danger → 壳标准 btn sm 蓝/红, xs→sm 微差点名); loading/空态外置
// 分支照原保留 (指引词面原位, guide-hint 基线不受影响) ────
const spPage = shallowRef(1)
const spPageSize = shallowRef(20)
watch(() => props.group, () => { spPage.value = 1 })
const spCols: OaCol<AttendanceSpecialDayRow>[] = [
  { key: 'specialDate', title: '日期', strong: true, text: (r) => r.specialDate },
  { key: 'dayType', title: '类型', type: 'badge', text: (r) => r.dayTypeText, tone: (r) => (r.dayType === SPECIAL_DAY_TYPES.work ? 'warn' : 'mute') },
  { key: 'op', title: '操作', width: 'w-[110px]', type: 'actions', acts: (r) => [{ k: 'edit', t: '编辑', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true, disabled: deleteBusy.value === r.id }] },
]

function onSpAct(r: AttendanceSpecialDayRow, k: string): void {
  if (k === 'edit') openEdit(r)
  else if (k === 'del') remove(r)
}

const form = ref<{ id: string; specialDate: string; dayType: number }>({ id: '', specialDate: '', dayType: SPECIAL_DAY_TYPES.off })
const saveBusy = ref(false)
const deleteBusy = ref('')
const { isDirty, capture, refill } = useFormDirty(() => form.value, open)

// 类型下拉换装 OaSelect (2026-11-05 全仓统一刀): 数字 code String 入 / Number 出桥接 (照 PayrollItemModal), 选项在 data/filters
function onDayType(v: string): void { form.value.dayType = Number(v) }

async function reload(): Promise<void> {
  const id = props.group?.id
  if (!id) {
    rows.value = []
    return
  }
  loading.value = true
  await readWithToast(async () => {
    rows.value = await fetchAttendanceSpecialDays(id)
  }, '读取特殊日期失败，请重试')
  loading.value = false
}

watch(() => [open.value, props.group?.id] as const, ([isOpen]) => {
  if (isOpen) {
    form.value = { id: '', specialDate: '', dayType: SPECIAL_DAY_TYPES.off }
    void reload()
  }
}, { immediate: true })

function openEdit(row: AttendanceSpecialDayRow): void {
  refill(() => {
    form.value = { id: row.id, specialDate: row.specialDate, dayType: row.dayType }
  })
}

function resetForm(): void {
  form.value = { id: '', specialDate: '', dayType: SPECIAL_DAY_TYPES.off }
}

async function save(): Promise<void> {
  const group = props.group
  if (!group || saveBusy.value) return
  saveBusy.value = true
  const okMsg = form.value.id ? '特殊日期已保存' : '特殊日期已新增'
  if (await submitWithToast(
    () => saveAttendanceSpecialDay({ ...form.value, groupId: group.id }),
    okMsg,
  )) {
    resetForm()
    capture()
    await reload()
  }
  saveBusy.value = false
}

async function remove(row: AttendanceSpecialDayRow): Promise<void> {
  if (deleteBusy.value) return
  deleteBusy.value = row.id
  if (await submitWithToast(() => deleteAttendanceSpecialDay(row.id), '特殊日期已删除')) {
    // 删的是正被编辑的行时退回新增态, 避免表单继续顶着已删 id
    if (form.value.id === row.id) {
      resetForm()
      capture()
    }
    await reload()
  }
  deleteBusy.value = ''
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="`特殊日期 · ${group?.name ?? ''}`"
    :dirty="isDirty"
    :busy="saveBusy"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <!-- 新增/编辑表单 -->
      <section class="rounded-[10px] border border-line p-3">
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          {{ form.id ? '编辑特殊日期' : '新增特殊日期' }}
        </div>
        <div class="flex flex-wrap items-end gap-2">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">日期<span class="text-down">*</span></label>
            <OaDateField
              v-model="form.specialDate"
              class="h-9 iw-m text-[13px]"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">类型<span class="text-down">*</span></label>
            <OaSelect
              class="iw-s"
              size="md"
              :options="dayTypeSelectOpts"
              :model-value="String(form.dayType)"
              @update:model-value="onDayType"
            />
          </div>
          <button
            class="btn primary sm"
            :disabled="saveBusy || !form.specialDate"
            @click="save"
          >
            {{ saveBusy ? '保存中…' : form.id ? '保存' : '添加' }}
          </button>
          <button
            v-if="form.id"
            class="btn ghost sm"
            @click="resetForm"
          >
            取消编辑
          </button>
        </div>
      </section>

      <!-- 台账 -->
      <section>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          已设特殊日期（{{ rows.length }}）
        </div>
        <p
          v-if="loading"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!rows.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          本组暂无特殊日期；上面选日期后「添加」
        </p>
        <OaTable
          v-else
          v-model:page="spPage"
          v-model:page-size="spPageSize"
          :cap="false"
          :cols="spCols"
          :rows="rows"
          :row-key="(r: AttendanceSpecialDayRow) => r.id"
          @act="onSpAct"
        />
      </section>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
