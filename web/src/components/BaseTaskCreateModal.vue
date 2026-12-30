<script setup lang="ts">
// 基地任务下发弹窗 (抄 coding-write-modal 钦定模板): 项目固定, 选基地 + 一条计价配置 (V233
// 一任务一计价配置: 计价组合单选)。计价组合只能选项目计价配置已声明的 (类型×单位×工序,
// self 行) —— 后端 BASE-1013 同闸; 项目×基地×组合唯一由后端 BASE-1008 闸 (同基地不同组合可并存,
// 一人多任务多单位各报各的日报)。V238 定案 20① 下发四要素 = 项目×基地×组合×预估量 (可空仅参考,
// 不设总量上限) —— 保底量不随下发, 任务负责人在任务详情后设。负责人 = 在册员工单选下拉, 可空后补;
// 项目无自营组合 = 禁提交 (计价闸)。
import { computed, reactive, ref, watch, shallowRef } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  fetchBaseComboOptions, loadBases, saveBaseTask, type BaseComboOption, type BaseRow,
} from '@/data/base'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'
import { BASE_ROWS } from '@/data/base'
import { ATT_EMPLOYEES, ensureAttendanceBoot } from '@/data/attendance'

const props = defineProps<{ projectCode: string }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)

const form = reactive({
  baseId: '',
  comboText: '',
  estQty: '',
  title: '',
  leaderEmpId: '',
  remark: '',
})
const { isDirty } = useFormDirty(form, open)

// 负责人候选 = 在册员工 (档案 id, 与后端 leader_emp_id 同域), 弹窗打开即拉 (D4②)
const leaderOpts = computed(() => [
  { v: '', t: '请选择负责人 (可后补)' },
  ...ATT_EMPLOYEES.map((e) => ({ v: e.id, t: e.name })),
])

const comboRows = ref<BaseComboOption[]>([])
const comboErr = shallowRef('')

/** 计价组合下拉 (OaSelect 换装): 词面「类型/单位/工序」, 选中行回查三键 */
const comboSelectOpts = computed(() => comboRows.value.map((c) => ({ v: c.comboText, t: c.comboText })))

function selectedCombo(): BaseComboOption | null {
  return comboRows.value.find((c) => c.comboText === form.comboText) ?? null
}

watch(open, (v) => {
  if (!v) return
  Object.assign(form, { baseId: '', comboText: '', estQty: '', title: '', leaderEmpId: '', remark: '' })
  void loadCombos()
  void loadBases() // 执行基地台账消费点即拉 (D4②): 别页会写、本弹窗吃, 打开即重拉, 失败静默留旧名单
  void ensureAttendanceBoot().catch(() => {}) // 负责人候选同规 (在册员工台账)
})

/** 项目计价配置自营组合 (data/base fetchBaseComboOptions); 打开即拉 D4②; 失败显式警示 + 空列表 (D2),
 * 不与「真没数据」混装 */
const combosSeq = reqSeq()

async function loadCombos(): Promise<void> {
  const my = combosSeq.next()
  comboErr.value = ''
  try {
    const rows = await fetchBaseComboOptions(props.projectCode)
    if (!combosSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖最新一次打开
    comboRows.value = rows
  } catch (e) {
    if (!combosSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    comboRows.value = []
    comboErr.value = e instanceof Error && e.message ? e.message : '读取项目计价配置失败'
  }
}

const baseOptions = (): BaseRow[] => BASE_ROWS.filter((b) => b.status === 1)

// 执行基地下拉 (OaSelect 换装): 空值槽词面照原 option「请选择…」(可反选回空), 词面 = 基地名 (编码);
// BASE_ROWS 随弹窗打开即拉 (上方 D4②), 选项走 computed 免冻结空候选; 台账候选可搜索
const baseSelectOpts = computed(() => [
  { v: '', t: '请选择…' },
  ...baseOptions().map((b) => ({ v: b.id, t: `${b.baseName} (${b.code})` })),
])

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const combo = selectedCombo()
  const okMsg = '任务已下发'
  if (await submitWithToast(() => saveBaseTask({
    id: '',
    projectCode: props.projectCode,
    baseId: form.baseId,
    title: form.title,
    dataType: combo?.dataType ?? '',
    unit: combo?.unit ?? '',
    stage: combo?.stage ?? '',
    estQty: form.estQty.trim() === '' ? undefined : Number(form.estQty),
    leaderEmpId: form.leaderEmpId,
    remark: form.remark,
  }), okMsg)) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    title="下发任务给基地"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      一个任务对应一条计价配置 (类型×单位×工序); 同基地同项目不同组合可并存
    </template>
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">执行基地<span class="text-down">*</span></label>
        <OaSelect
          v-model="form.baseId"
          class="w-full"
          size="md"
          :options="baseSelectOpts"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">计价组合<span class="text-down">*</span></label>
        <OaSelect
          v-model="form.comboText"
          class="w-full"
          size="md"
          :options="comboSelectOpts"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
          预估量
          <span class="font-normal text-ink-3">(整个任务的参考量, 可不填; 超量绩效不受它影响)</span>
        </label>
        <input
          v-model="form.estQty"
          type="number"
          min="0"
          class="inp h-9 w-full text-[13px]"
          placeholder="留空 = 暂不设"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">任务标题</label>
        <input
          v-model="form.title"
          class="inp h-9 w-full text-[13px]"
          maxlength="100"
          placeholder="留空 = 项目名×基地名"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">负责人 (员工, 可后补)</label>
        <OaSelect
          v-model="form.leaderEmpId"
          class="w-full"
          size="md"
          :options="leaderOpts"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <OaTextarea
          v-model="form.remark"
          maxlength="500"
        />
      </div>
      <p
        v-if="!comboRows.length && !comboErr"
        class="text-[12.5px] text-ink-3"
      >
        项目计价配置还没有自营组合
      </p>
      <p
        v-else-if="comboErr"
        class="rounded-[8px] border border-line px-3 py-2 text-[12.5px] text-down"
      >
        计价配置读取失败：{{ comboErr }}
      </p>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <!-- 计价闸: 无自营组合 (或读取失败) 不许提交, 后端 BASE-1013 同闸 -->
        <button
          class="btn primary"
          :disabled="busy || !comboRows.length"
          @click="save"
        >
          <Send class="h-3.5 w-3.5" /> {{ busy ? '下发中…' : '确认下发' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
