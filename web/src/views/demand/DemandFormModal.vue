<script setup lang="ts">
// 需求表单弹窗 — 提交 / 编辑 / 代录三形态共用 (抄 coding-write-modal 钦定模板):
// Drawer 壳 + 打开即重置 + busy 守卫 + 提交只走 submitWithToast; 字段级必填红字先行, 不发请求。
// 提交人 = 会话人 (提交形态) / 管理员指定 (代录形态); 编辑形态不出现受理人控件 (服务端禁改)。
// 分类候选 = 字典 demandCat 现读 (findDictRow, 字典新增项自然出现); 受理人候选 = personSource
// 账号域在册启用真人, 打开即重拉 (D4②, 禁 length 守卫)。
import { computed, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import type { AttachFile } from '@/biz/attach'
import {
  DEMAND_DEFAULT_CATEGORY, DEMAND_DEFAULT_PRIORITY, DEMAND_DICT_CAT, DEMAND_PRIORITY_OPTIONS,
} from '@/biz/demand'
import { dictLabels } from '@/biz/dict'
import { findDictRow } from '@/data/system'
import {
  DEMAND_API_ON, DEMAND_ATTACH_MAX, DEMAND_DESC_MAX, DEMAND_TITLE_MAX, createDemand, editDemand,
  proxyCreateDemand, demandAttachInputs, type DemandDetail, type DemandFormMode, type DemandRow,
} from '@/data/demand'
import { PERSON_ACCOUNTS, loadPersonCandidates } from '@/data/personSource'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  mode: DemandFormMode
  /** 编辑形态的回填行 (列表页先取详情再开, 保证附件齐全) */
  row?: DemandDetail | DemandRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

interface FormState {
  title: string
  description: string
  category: string
  priority: number
  dueDate: string
  handlerId: string
  submitterId: string
  attachments: AttachFile[]
}

const form = reactive<FormState>({
  title: '', description: '', category: DEMAND_DEFAULT_CATEGORY,
  priority: DEMAND_DEFAULT_PRIORITY, dueDate: '', handlerId: '', submitterId: '', attachments: [],
})
const err = shallowRef('')
const busy = shallowRef(false)
const { isDirty } = useFormDirty(form, open)

const catOptions = computed(() => dictLabels(findDictRow(DEMAND_DICT_CAT)).map((v) => ({ v, t: v })))
const priorityOpts = DEMAND_PRIORITY_OPTIONS.map((p) => ({ v: String(p.code), t: p.label }))
const prioritySel = computed({
  get: () => String(form.priority),
  set: (v: string) => { form.priority = Number(v) || DEMAND_DEFAULT_PRIORITY },
})
const personOptions = computed(() => PERSON_ACCOUNTS.map((r) => ({ v: r.userId, t: r.nickname })))

/** 编辑预填的附件 (只收有 path 的实体件; 空 path 行无法再上送) */
function attachFilesOf(row: DemandDetail | DemandRow | null | undefined): AttachFile[] {
  if (!row || !('attachments' in row) || !Array.isArray(row.attachments)) return []
  return row.attachments
    .filter((a) => a.path)
    .map((a) => ({ id: a.id, name: a.name, size: a.size, type: a.type, path: a.path, at: '', by: '' }))
}

useResetOnOpen(open, () => {
  Object.assign(form, {
    title: '', description: '', category: DEMAND_DEFAULT_CATEGORY,
    priority: DEMAND_DEFAULT_PRIORITY, dueDate: '', handlerId: '', submitterId: '', attachments: [],
  })
  err.value = ''
  if (props.mode === 'edit' && props.row) {
    Object.assign(form, {
      title: props.row.title,
      description: props.row.description,
      category: props.row.category || DEMAND_DEFAULT_CATEGORY,
      priority: props.row.priority || DEMAND_DEFAULT_PRIORITY,
      dueDate: props.row.dueDate,
      attachments: attachFilesOf(props.row),
    })
  }
  if (props.mode !== 'edit') void loadPersonCandidates().catch(() => {})
})

const title = computed(() => (props.mode === 'edit' ? '编辑需求' : props.mode === 'proxy' ? '代录需求' : '提交需求'))
const okText = computed(() => (props.mode === 'edit' ? '保存' : props.mode === 'proxy' ? '代录' : '提交'))

/** 字段级必填/限长 (格式类, 与后端 @Size 同源); 查库/状态机仍由服务端裁决 */
function validate(): string {
  if (!form.title.trim()) return '标题不能为空'
  if (form.title.trim().length > DEMAND_TITLE_MAX) return `标题最长 ${DEMAND_TITLE_MAX} 字`
  if (!form.description.trim()) return '描述不能为空'
  if (form.description.trim().length > DEMAND_DESC_MAX) return `描述最长 ${DEMAND_DESC_MAX} 字`
  if (!form.category) return '请选择分类'
  if (props.mode === 'proxy' && !form.submitterId) return '请选择提交人'
  if (props.mode !== 'edit' && !form.handlerId) return '请选择受理人'
  if (props.mode === 'edit' && !props.row) return '缺少需求 id'
  return ''
}

async function save(): Promise<void> {
  if (busy.value) return
  const msg = validate()
  if (msg) {
    err.value = msg
    return
  }
  err.value = ''
  busy.value = true
  const attachments = demandAttachInputs(form.attachments)
  const common = {
    title: form.title,
    description: form.description,
    category: form.category,
    priority: form.priority,
    dueDate: form.dueDate,
    attachments,
  }
  const ok = props.mode === 'edit'
    ? await submitWithToast(() => editDemand({ id: props.row?.id ?? '', ...common }), '需求已保存')
    : props.mode === 'proxy'
      ? await submitWithToast(() => proxyCreateDemand({
        ...common, handlerId: form.handlerId, submitterId: form.submitterId,
      }), '需求已代录')
      : await submitWithToast(() => createDemand({ ...common, handlerId: form.handlerId }), '需求已提交')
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
    module="personal"
    :title="title"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      <template v-if="mode === 'edit'">
        {{ row?.code || '—' }} · 只有待受理期且提交人本人可编辑
      </template>
      <template v-else-if="mode === 'proxy'">
        代录后仍为待受理，受理人受理后进入处理中
      </template>
      <template v-else>
        受理人必填指定，提交后由受理人受理
      </template>
    </template>
    <OaModalCard
      title="基本信息与描述"
      :error-count="(err.startsWith('标题') ? 1 : 0) + (err.startsWith('描述') ? 1 : 0)"
      body-class="space-y-3.5"
    >
      <OaFormField
        label="标题"
        required
        span="full"
        :error="err.startsWith('标题') ? err : ''"
      >
        <input
          v-model="form.title"
          class="inp h-9 w-full text-[13px]"
          :maxlength="DEMAND_TITLE_MAX"
          placeholder="一句话说清要做什么"
        >
      </OaFormField>
      <OaFormField
        label="描述"
        required
        span="full"
        :error="err.startsWith('描述') ? err : ''"
      >
        <OaTextarea
          v-model="form.description"
          :maxlength="DEMAND_DESC_MAX"
          placeholder="背景、期望结果、验收口径…"
        />
      </OaFormField>
      <AttachPicker
        v-model="form.attachments"
        :api-on="DEMAND_API_ON"
        biz="demand"
        :limit="DEMAND_ATTACH_MAX"
      />
    </OaModalCard>

    <OaModalCard
      title="分类、日期与指派"
      :error-count="(err === '请选择分类' ? 1 : 0) + (err === '请选择受理人' ? 1 : 0) + (err === '请选择提交人' ? 1 : 0)"
      body-class="grid grid-cols-2 gap-3"
    >
      <OaFormField
        label="分类"
        required
        :error="err === '请选择分类' ? err : ''"
      >
        <OaSelect
          v-model="form.category"
          class="w-full"
          size="md"
          :options="catOptions"
          placeholder="请选择分类"
        />
      </OaFormField>
      <OaFormField label="优先级">
        <OaSelect
          v-model="prioritySel"
          class="w-full"
          size="md"
          :options="priorityOpts"
        />
      </OaFormField>
      <OaFormField label="期望完成日期">
        <OaDateField
          v-model="form.dueDate"
          class="h-9 w-full text-[13px]"
        />
      </OaFormField>
      <OaFormField
        v-if="mode !== 'edit'"
        label="受理人"
        required
        :error="err === '请选择受理人' ? err : ''"
      >
        <OaSelect
          v-model="form.handlerId"
          class="w-full"
          size="md"
          :options="personOptions"
          placeholder="请选择受理人"
        />
      </OaFormField>
      <OaFormField
        v-else
        label="受理人"
      >
        <div class="flex h-9 items-center text-[13px] text-ink-2">
          {{ row?.handlerName || '—' }}
        </div>
      </OaFormField>
      <OaFormField
        v-if="mode === 'proxy'"
        label="提交人"
        required
        span="full"
        :error="err === '请选择提交人' ? err : ''"
      >
        <OaSelect
          v-model="form.submitterId"
          class="w-full"
          size="md"
          :options="personOptions"
          placeholder="请选择提交人"
        />
      </OaFormField>
    </OaModalCard>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-[12px] font-semibold text-down">{{ err }}</span>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="mr-1 h-3.5 w-3.5" />取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="mr-1 h-3.5 w-3.5" />{{ busy ? '提交中…' : okText }}
        </button>
      </div>
    </template>
  </Drawer>
</template>