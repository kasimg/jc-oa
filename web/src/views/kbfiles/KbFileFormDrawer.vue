<script setup lang="ts">
// 公司资料 新增/编辑抽屉 (KB7, 任务计划 2026-10-19 刀③): 同表单双形态, open/editId 由父层控制
// (AssetFormModal 同款; 站内表单已按走查口径收抽屉壳)。附件多选走 upload.ts biz=kbfile
// (KB5 后端分闸), 编辑态回显已有附件可增删, 保存传全量新数组 —— 后端整行覆写。
// 白名单前端选择器限 pdf/jpg/jpeg/png/webp/gif/doc/docx/xls/xlsx (accept + 逐文件校验,
// 不符 toast 拒单不中断已传的); 上传中进度/禁用照 ArSettleFileModal (FX8 多文件顺序传口径)。
// 2026-12-23: 附件下方内嵌下载分配区 (部门含下级/角色/员工), 保存时先 save 再自动 assign;
// 新增上传默认可见部门全选, 编辑已分配行回填原值, 编辑未分配行保持三维全空。
import { computed, nextTick, reactive, ref, shallowRef, watch } from 'vue'
import { Download, Eye, Paperclip, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import DictQuickAdd from '@/components/DictQuickAdd.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import KbFileAssignFields from '@/components/KbFileAssignFields.vue'
import {
  KBFILES, KBFILES_API_ON, KBFILE_ASSIGN_ROLES, accountDeptId, assignKbFile,
  ensureKbfilesBoot, isHqHrDept, kbVisibleDeptNodes, loadKbfileAssignOptions, saveKbFile,
  type KbFileItem,
} from '@/data/kbfiles'
import { findDictRow } from '@/data/system'
import { dictLabels } from '@/biz/dict'
import { uploadAttach } from '@/data/attach'
import { MAX_FILE_MB } from '@/utils/file'
import { sizeText as fileSize } from '@/utils/format'
import { useFormDirty } from '@/composables/useFormDirty'
import { useDialogForm } from '@/composables/useDialogForm'
import { deptTreeIds, ensureOrgBoot, expandDeptIds, type OrgDeptNode } from '@/data/org'
import { ensurePersonBoot } from '@/data/personSource'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { downloadLink, previewLink } from '@/biz/preview'

const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ editId: string }>()
const emit = defineEmits<{ done: [] }>()

const titleInp = ref<HTMLInputElement | null>(null)
const input = ref<HTMLInputElement | null>(null)
const secBasicOpen = ref(true)
const secAssignOpen = ref(true)
const titleErr = ref('')
const catErr = ref('')
/** 多文件顺序传进度 (FX8 口径): 空串=闲, '2/5'=正在传第 2 个 */
const upProg = ref('')

const EMPTY_FORM = { title: '', cat: '', note: '' }
const form = reactive({ ...EMPTY_FORM })
/** 附件工作区 = 已回显的库行附件 + 本次新传的; 保存传全量新数组 */
const files = ref<KbFileItem[]>([])
/** 保存已落库行 id: 新建首次 save 回写后, 分配失败重试按同 id 更新不重复建行 */
const savedId = shallowRef('')
/** 表单内嵌分配三维 (2026-12-23); 保存时先 save 再自动 assign */
const assign = reactive({ deptIds: [] as string[], roleIds: [] as string[], userIds: [] as string[] })
const auth = useAuthStore()
const myDeptId = computed(() => accountDeptId(auth.account?.id))
const editRow = computed(() => (props.editId ? KBFILES.find((x) => x.id === props.editId) : undefined))
/** 可见部门树: admin / 总部人事部全量; 其余编辑按上传人部门子树, 新增按登录人部门子树 */
const visibleDeptNodes = computed<OrgDeptNode[]>(() => kbVisibleDeptNodes(
  [props.editId ? (editRow.value?.createdByDeptId ?? '') : myDeptId.value],
  { admin: auth.isAdminSession(), hqHr: isHqHrDept(myDeptId.value) },
))
const visibleDeptIds = computed(() => deptTreeIds(visibleDeptNodes.value))
const assignEmptyText = computed(() => (props.editId ? '上传人未挂部门，暂无可选部门' : '当前账号未挂部门，暂无可选部门'))
const basicErrCount = computed(() => (titleErr.value ? 1 : 0) + (catErr.value ? 1 : 0))
const { isDirty, refill } = useFormDirty(
  () => ({
    title: form.title, cat: form.cat, note: form.note, files: [...files.value],
    deptIds: [...assign.deptIds], roleIds: [...assign.roleIds], userIds: [...assign.userIds],
  }),
  open,
)

/** 类目选项 = kbfileCat 字典行现读 (KB6 同源); 字典没配时下拉只剩「请选择」——
 *  优雅退化, 不在前端硬编码六类目兜底 (字典就是字典) */
const catOptions = computed(() => dictLabels(findDictRow('kbfileCat')))

/** 附件白名单 (oa-src 基线, 计划拍板「只做文本类型材料」; accept 双写给选择器过滤) */
const ACCEPT_EXTS = ['pdf', 'jpg', 'jpeg', 'png', 'webp', 'gif', 'doc', 'docx', 'xls', 'xlsx']
const ACCEPT_ATTR = ACCEPT_EXTS.map((e) => `.${e}`).join(',')

function extOf(name: string): string {
  const i = name.lastIndexOf('.')
  return i >= 0 ? name.slice(i + 1).toLowerCase() : ''
}

/** 分配初值: 编辑已分配回填原值 (部门展开到可见子树), 编辑未分配保持全空; 新增默认可见部门全选 */
function applyAssignInitial(): void {
  assign.deptIds = []
  assign.roleIds = []
  assign.userIds = []
  if (props.editId) {
    const row = KBFILES.find((x) => x.id === props.editId)
    const assigned = !!row && (row.assign.deptIds.length > 0 || row.assign.roleIds.length > 0
      || row.assign.userIds.length > 0)
    if (!row || !assigned) return
    const enabled = new Set(KBFILE_ASSIGN_ROLES.map((x) => x.id))
    const expanded = expandDeptIds(row.assign.deptIds, visibleDeptNodes.value)
    assign.deptIds = [...new Set([...row.assign.deptIds, ...expanded])]
    assign.roleIds = row.assign.roleIds.filter((id) => enabled.has(id))
    assign.userIds = [...row.assign.userIds]
    return
  }
  assign.deptIds = [...visibleDeptIds.value]
}

let assignToken = 0
watch(open, (o) => {
  if (!o) return
  reset()
  titleErr.value = ''
  catErr.value = ''
  secBasicOpen.value = true
  secAssignOpen.value = true
  upProg.value = ''
  savedId.value = props.editId
  assign.deptIds = []
  assign.roleIds = []
  assign.userIds = []
  const token = ++assignToken
  const a = props.editId ? KBFILES.find((x) => x.id === props.editId) : undefined
  if (a) {
    Object.assign(form, { title: a.title, cat: a.cat, note: a.note })
    files.value = a.files.map((f) => ({ ...f }))
  } else {
    Object.assign(form, EMPTY_FORM)
    files.value = []
  }
  void Promise.all([
    ensureOrgBoot().catch(() => {}),
    ensurePersonBoot().catch(() => {}),
    loadKbfileAssignOptions().catch(() => {}),
  ]).then(() => {
    if (!open.value || token !== assignToken) return
    refill(applyAssignInitial)
  })
  void nextTick(() => titleInp.value?.focus())
})

const {
  err: formErr, saving, run: doSave, reset,
} = useDialogForm({
  // ADR 0025: 前端校验落字段下方红字 + 折叠卡头红标 + 底栏 #footer-hint, 不重复弹 toast
  validate: () => {
    titleErr.value = ''
    catErr.value = ''
    if (!form.title.trim()) {
      titleErr.value = '请填写标题'
      secBasicOpen.value = true
      void nextTick(() => titleInp.value?.focus())
      return '请填写标题'
    }
    if (form.title.trim().length > 200) {
      titleErr.value = '标题最长 200 字'
      secBasicOpen.value = true
      void nextTick(() => titleInp.value?.focus())
      return '标题最长 200 字'
    }
    if (!form.cat) {
      catErr.value = '请选择类目'
      secBasicOpen.value = true
      return '请选择类目'
    }
    return ''
  },
  act: async () => {
    const save = { id: savedId.value, title: form.title.trim(), cat: form.cat, note: form.note.trim(), files: files.value }
    try {
      const row = await saveKbFile(save)
      savedId.value = row.id
      await assignKbFile({
        id: row.id,
        deptIds: [...assign.deptIds],
        userIds: [...assign.userIds],
        roleIds: [...assign.roleIds],
      })
    } catch (e) {
      toast(e instanceof Error ? e.message : String(e), 'err') // 服务端原句 (KBF-0001~0004)
      throw e
    }
  },
  after: () => {
    toast(props.editId ? '规章制度已更新' : '规章制度已上传')
    open.value = false
    emit('done')
  },
})

function addAttach(): void {
  input.value?.click()
}

/** 真实文件先落盘拿路径, 再随 save 的附件项入库 (E5 口径; mock 轨不发请求, path 为空) */
async function onFiles(e: Event): Promise<void> {
  const inp = e.target as HTMLInputElement
  const picked = [...(inp.files ?? [])]
  inp.value = ''
  reset()
  for (const [i, f] of picked.entries()) {
    const ext = extOf(f.name)
    if (!ACCEPT_EXTS.includes(ext)) {
      toast(`「${f.name}」不是支持的格式（${ACCEPT_EXTS.join(' / ')}）`, 'err')
      continue // 拒单个不中断后面已排队的
    }
    if (f.size > MAX_FILE_MB * 1024 * 1024) {
      toast(`「${f.name}」超过单文件上限 ${MAX_FILE_MB}MB`, 'err')
      continue
    }
    upProg.value = `${i + 1}/${picked.length}`
    try {
      const meta = await uploadAttach(KBFILES_API_ON, 'kbfile', f)
      files.value.push({ path: meta.path, name: meta.name, size: meta.size, type: meta.type })
    } catch (e2) {
      toast(`文件上传失败：${e2 instanceof Error ? e2.message : String(e2)}`, 'err')
    }
  }
  upProg.value = ''
  // mock 轨上传不发请求 (path 空), 换水兜一次让行 id 对上 (ensureKbfilesBoot 幂等去重)
  if (!KBFILES_API_ON) void ensureKbfilesBoot()
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="admin"
    :title="editId ? '编辑规章制度' : '上传规章制度'"
    :dirty="isDirty"
    :busy="saving"
    @close="open = false"
  >
    <template #subtitle>
      单个不超过 {{ MAX_FILE_MB }}MB · 支持 pdf / 图片 / office 文档
    </template>

    <OaModalCard
      v-model:expanded="secBasicOpen"
      title="基本资料与附件"
      :error-count="basicErrCount"
    >
      <div class="space-y-3.5">
        <OaFormField
          label="标题"
          required
          :error="titleErr"
        >
          <input
            ref="titleInp"
            v-model="form.title"
            placeholder="如：2026 年差旅报销制度"
            maxlength="200"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField
          label="类目"
          required
          :error="catErr"
        >
          <!-- 换装 OaSelect (2026-11-05 统一刀): 原「请选择」是 disabled 占位项 → 走 placeholder, 不落空值槽 (必填判据 !form.cat 不变); 候选吃字典留搜索 -->
          <OaSelect
            v-model="form.cat"
            class="w-full"
            size="md"
            placeholder="请选择"
            :options="catOptions"
          />
          <DictQuickAdd
            code="kbfileCat"
            @added="form.cat = $event"
          />
          <div
            v-if="!catOptions.length"
            class="mt-1 text-[11.5px] leading-[1.6] text-ink-3"
          >
            类目字典（kbfileCat）尚未配置
          </div>
        </OaFormField>
        <OaFormField label="说明">
          <OaTextarea
            v-model="form.note"
            placeholder="选填 —— 用途、版本、适用范围等"
          />
        </OaFormField>
        <OaFormField label="附件">
          <button
            class="btn sm"
            :disabled="!!upProg"
            @click="addAttach"
          >
            <Paperclip class="h-[13px] w-[13px]" /> {{ upProg ? `上传中 ${upProg}…` : '添加附件' }}
          </button>
          <input
            ref="input"
            type="file"
            multiple
            class="hidden"
            :accept="ACCEPT_ATTR"
            @change="onFiles"
          >
          <div
            v-for="(f, i) in files"
            :key="`${f.path}-${i}`"
            class="mt-2 flex items-center justify-between rounded-[9px] border border-line px-3 py-2 text-[12.5px]"
          >
            <span class="min-w-0 flex-1 truncate text-ink">{{ f.name }} <span class="text-ink-3">· {{ fileSize(f.size) }}</span></span>
            <a
              v-if="previewLink(f)"
              class="btn sm shrink-0"
              :href="previewLink(f)"
              target="_blank"
              rel="noopener"
            >
              <Eye class="h-[13px] w-[13px]" /> 预览
            </a>
            <a
              v-if="downloadLink(f)"
              class="btn sm shrink-0"
              :href="downloadLink(f)"
              target="_blank"
              rel="noopener"
            >
              <Download class="h-[13px] w-[13px]" /> 下载
            </a>
            <button
              class="icon-btn"
              :disabled="!!upProg"
              @click="files.splice(i, 1)"
            >
              <X class="h-[14px] w-[14px]" />
            </button>
          </div>
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secAssignOpen"
      title="下载分配"
      desc="部门（含下级）/ 角色 / 员工须同时满足"
    >
      <div class="mb-2 text-[11.5px] leading-[1.6] text-ink-3">
        全部不选时仅上传人与管理员可见/可下载
      </div>
      <KbFileAssignFields
        v-model:dept-ids="assign.deptIds"
        v-model:role-ids="assign.roleIds"
        v-model:user-ids="assign.userIds"
        :nodes="visibleDeptNodes"
        :empty-text="assignEmptyText"
      />
    </OaModalCard>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-[14px] w-[14px]" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="!!upProg || saving"
          @click="doSave"
        >
          <Save class="h-[14px] w-[14px]" /> {{ saving ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
    <template
      v-if="formErr"
      #footer-hint
    >
      <span class="text-down">{{ formErr }}</span>
    </template>
  </Drawer>
</template>
