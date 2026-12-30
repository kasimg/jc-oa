// 人事员工详情数据层 — /personnel 详情页与「添加在职员工」多行明细共用
// 契约照 server com.jc.oa.hros.personnel:
//   读 GET /api/personnel/employee/full-detail?id= (data.rows = EmployeeFullDetailView)、
//   写 POST /api/personnel/employee/{education|work-exp|emergency|family}/save|delete
//     (id 空 = 新增, 有 id = 全量编辑; 失败走信封 PER-1xxx 原句, 本层折 Error)。
// 明细行 id 为 Long, 经全局 Jackson 序列化成字符串, 本层统一成 string。
import { get, post } from '@/api/http'
import type { Envelope } from '@/data/helpers'
import { unwrap, unwrapVoid } from '@/data/helpers'
import { toLeaveSlip, toPersonnelRow, type PersonnelLeaveSlip, type PersonnelRow } from '@/data/personnel'

// ──── 枚举与值域常量 (红线 A3: 标签映射只住 data 层) ────

/** 亲属关系选项 (RelationshipEnum 全 7 档) */
export const RELATIONSHIP_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '父亲' },
  { code: 2, label: '母亲' },
  { code: 3, label: '配偶' },
  { code: 4, label: '子女' },
  { code: 5, label: '兄弟姐妹' },
  { code: 6, label: '朋友' },
  { code: 7, label: '其他' },
]

/** 学位选项 (DegreeEnum 全 4 档) */
export const DEGREE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 0, label: '无' },
  { code: 1, label: '学士' },
  { code: 2, label: '硕士' },
  { code: 3, label: '博士' },
]

// ──── 行形状 ────

export interface EducationRow {
  id: string
  school: string
  education: number | null
  educationText: string
  enrollmentDate: string
  graduationDate: string
  major: string
  degree: number | null
  degreeText: string
}

export interface WorkExpRow {
  id: string
  companyName: string
  departmentName: string
  positionName: string
  startDate: string
  endDate: string
  workDesc: string
}

export interface ContactRow {
  id: string
  name: string
  relationship: number | null
  relationshipText: string
  mobile: string
  address: string
  /** 家庭成员专属: 出生年月 (yyyy-MM) / 工作单位 / 任职职位 */
  birthdayMonth: string
  company: string
  jobTitle: string
  /** 紧急联系人专属: 是否主要联系人 */
  isPrimary: boolean | null
}

export interface AttachmentRow {
  id: string
  bizType: number | null
  bizTypeText: string
  fileName: string
  storedPath: string
  contentType: string
  fileSize: number | null
}

interface EmployeeContractRow {
  id: string
  contractNo: string
  contractTypeTitle: string
  contractCompanyName: string
  startDate: string
  endDate: string
  statusText: string
  expiring: boolean
}

/** 工龄/司龄 (后端 PersonnelAgeView): 有效展示 + 自动值 + 手改标记 */
export interface EmployeeAges {
  workAge: string
  serviceAge: string
  workAgeAuto: string
  serviceAgeAuto: string
  workAgeManual: boolean
  serviceAgeManual: boolean
}

export interface EmployeeFullDetail {
  employee: PersonnelRow
  jobPositionName: string
  jobLevelName: string
  jobCategoryName: string
  workPlaceName: string
  leaderName: string
  contractCompanyName: string
  account: string
  seatNo: string
  /** 绑定的登录账号名 (2026-11-01 F8; 未绑定空串) */
  boundUsername: string
  /** 绑定的登录账号 id (未绑定 null) */
  boundUserId: number | null
  entrySourceText: string
  educations: EducationRow[]
  workExps: WorkExpRow[]
  emergencies: ContactRow[]
  families: ContactRow[]
    attachments: AttachmentRow[]
    contracts: EmployeeContractRow[]
    /** 最近一张离职单 (LeaveView 同形; 未办过离职 = null) */
    latestLeave: PersonnelLeaveSlip | null
    transferPending: boolean
    pendingTransferId: string
    /** 工龄/司龄 (基本信息卡 + 编辑弹窗; 后端缺省时全空) */
    ages: EmployeeAges
}

// ──── 归一化 ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function num(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

function listOf<T>(v: unknown): T[] {
  return Array.isArray(v) ? v as T[] : []
}

function toEducation(r: Record<string, unknown>): EducationRow {
  return {
    id: text(r.id),
    school: text(r.school),
    education: num(r.education),
    educationText: text(r.educationText),
    enrollmentDate: text(r.enrollmentDate),
    graduationDate: text(r.graduationDate),
    major: text(r.major),
    degree: num(r.degree),
    degreeText: text(r.degreeText),
  }
}

function toWorkExp(r: Record<string, unknown>): WorkExpRow {
  return {
    id: text(r.id),
    companyName: text(r.companyName),
    departmentName: text(r.departmentName),
    positionName: text(r.positionName),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
    workDesc: text(r.workDesc),
  }
}

function toContact(r: Record<string, unknown>, nameKey: string): ContactRow {
  return {
    id: text(r.id),
    name: text(r[nameKey]),
    relationship: num(r.relationship),
    relationshipText: text(r.relationshipText),
    mobile: text(r.mobile),
    address: text(r.address),
    birthdayMonth: text(r.birthdayMonth),
    company: text(r.company),
    jobTitle: text(r.jobTitle),
    isPrimary: typeof r.isPrimary === 'boolean' ? r.isPrimary : null,
  }
}

function toAttachment(r: Record<string, unknown>): AttachmentRow {
  return {
    id: text(r.id),
    bizType: num(r.bizType),
    bizTypeText: text(r.bizTypeText),
    fileName: text(r.fileName),
    storedPath: text(r.storedPath),
    contentType: text(r.contentType),
    fileSize: num(r.fileSize),
  }
}

function toContract(r: Record<string, unknown>): EmployeeContractRow {
  return {
    id: text(r.id),
    contractNo: text(r.contractNo),
    contractTypeTitle: text(r.contractTypeTitle),
    contractCompanyName: text(r.contractCompanyName),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
    statusText: text(r.statusText),
    expiring: r.expiring === true,
  }
}

function toAges(v: unknown): EmployeeAges {
  const r = v !== null && typeof v === 'object' ? v as Record<string, unknown> : {}
  return {
    workAge: text(r.workAge),
    serviceAge: text(r.serviceAge),
    workAgeAuto: text(r.workAgeAuto),
    serviceAgeAuto: text(r.serviceAgeAuto),
    workAgeManual: r.workAgeManual === true,
    serviceAgeManual: r.serviceAgeManual === true,
  }
}

/** Void 端点 (ApiResult<Void>, data 恒 null): 只判信封 code, 不走 okData 的非空闸 (照 personnel.removeEmployee 口径) */

// ──── 读 ────

export async function fetchEmployeeFullDetail(id: string): Promise<EmployeeFullDetail> {
  const shell = unwrap(
    await get<Envelope<{ rows?: Record<string, unknown> }>>(
      `/personnel/employee/full-detail?id=${encodeURIComponent(id)}`,
    ),
    '读取员工详情',
  )
  const view = shell.rows ?? {}
  const employee = view.employee && typeof view.employee === 'object'
    ? toPersonnelRow(view.employee as Record<string, unknown>) : null
  if (!employee) throw new Error('读取员工详情失败：服务端没有返回主档')
  return {
    employee,
    jobPositionName: text(view.jobPositionName),
    jobLevelName: text(view.jobLevelName),
    jobCategoryName: text(view.jobCategoryName),
    workPlaceName: text(view.workPlaceName),
    leaderName: text(view.leaderName),
    contractCompanyName: text(view.contractCompanyName),
    account: text(view.account),
    seatNo: text(view.seatNo),
    boundUsername: text(view.boundUsername),
    boundUserId: num(view.boundUserId),
    entrySourceText: text(view.entrySourceText),
    educations: listOf<Record<string, unknown>>(view.educations).map(toEducation),
    workExps: listOf<Record<string, unknown>>(view.workExps).map(toWorkExp),
    emergencies: listOf<Record<string, unknown>>(view.emergencies)
      .map((r) => toContact(r, 'contactName')),
    families: listOf<Record<string, unknown>>(view.families)
      .map((r) => toContact(r, 'memberName')),
    attachments: listOf<Record<string, unknown>>(view.attachments).map(toAttachment),
    contracts: listOf<Record<string, unknown>>(view.contracts).map(toContract),
    latestLeave: view.latestLeave
      ? toLeaveSlip(view.latestLeave as Record<string, unknown>) : null,
    transferPending: view.transferPending === true,
    pendingTransferId: text(view.pendingTransferId),
    ages: toAges(view.ages),
  }
}

// ──── 写: 多行明细 (id 空 = 新增, 有 id = 全量编辑) ────

interface EducationInput {
  employeeId: string
  id?: string
  school: string
  education: number | null
  enrollmentDate: string
  graduationDate: string
  major: string
  degree: number | null
}

interface WorkExpInput {
  employeeId: string
  id?: string
  companyName: string
  departmentName: string
  positionName: string
  startDate: string
  endDate: string
  workDesc: string
}

interface ContactInput {
  employeeId: string
  id?: string
  name: string
  relationship: number | null
  mobile: string
  address: string
  birthdayMonth?: string
  company?: string
  jobTitle?: string
  isPrimary?: boolean | null
}

export async function saveEducation(input: EducationInput): Promise<EducationRow> {
  const body = {
    employeeId: input.employeeId,
    id: input.id || undefined,
    school: input.school.trim(),
    education: input.education,
    enrollmentDate: input.enrollmentDate,
    graduationDate: input.graduationDate,
    major: input.major.trim(),
    degree: input.degree,
  }
  const view = unwrap(
    await post<Envelope<Record<string, unknown>>>('/personnel/employee/education/save', body),
    '保存教育经历',
  )
  return toEducation(view)
}

export async function deleteEducation(id: string): Promise<void> {
  unwrapVoid(await post<Envelope<null>>('/personnel/employee/education/delete', { id }), '删除教育经历')
}

// ──── 写: 登录账号绑定 (2026-11-01 F8) ────

/** 候选登录账号行 (未被任何员工关联的内部启用账号) */
export interface AccountOption {
  id: string
  username: string
  nickname: string
}

/** 候选账号列表: 绑定弹窗下拉数据源 */
export async function fetchAccountCandidates(): Promise<AccountOption[]> {
  const shell = unwrap(
    await get<Envelope<{ rows?: Record<string, unknown> }>>(
      '/personnel/employee/account/candidates',
    ),
    '读取候选账号',
  )
  const view = shell.rows ?? {}
  return listOf<Record<string, unknown>>(view.rows).map((r) => ({
    id: text(r.id),
    username: text(r.username),
    nickname: text(r.nickname),
  }))
}

/** 绑定登录账号: 返回绑定后的账号名 */
export async function bindAccount(employeeId: string, userId: string): Promise<void> {
  unwrap(
    await post<Envelope<string>>('/personnel/employee/account/bind', {
      employeeId,
      userId: Number(userId),
    }),
    '绑定登录账号',
  )
}

/** 解除登录账号绑定 (幂等) */
export async function unbindAccount(employeeId: string): Promise<void> {
  unwrapVoid(
    await post<Envelope<null>>('/personnel/employee/account/unbind', { employeeId }),
    '解除绑定',
  )
}

export async function saveWorkExp(input: WorkExpInput): Promise<WorkExpRow> {
  const body = {
    employeeId: input.employeeId,
    id: input.id || undefined,
    companyName: input.companyName.trim(),
    departmentName: input.departmentName.trim(),
    positionName: input.positionName.trim(),
    startDate: input.startDate,
    endDate: input.endDate,
    workDesc: input.workDesc.trim(),
  }
  const view = unwrap(
    await post<Envelope<Record<string, unknown>>>('/personnel/employee/work-exp/save', body),
    '保存工作经历',
  )
  return toWorkExp(view)
}

export async function deleteWorkExp(id: string): Promise<void> {
  unwrapVoid(await post<Envelope<null>>('/personnel/employee/work-exp/delete', { id }), '删除工作经历')
}

export async function saveEmergency(input: ContactInput): Promise<ContactRow> {
  const view = unwrap(
    await post<Envelope<Record<string, unknown>>>('/personnel/employee/emergency/save', {
      employeeId: input.employeeId,
      id: input.id || undefined,
      contactName: input.name.trim(),
      relationship: input.relationship,
      mobile: input.mobile.trim(),
      address: input.address.trim(),
      isPrimary: input.isPrimary ?? null,
    }),
    '保存紧急联系人',
  )
  return toContact(view, 'contactName')
}

export async function deleteEmergency(id: string): Promise<void> {
  unwrapVoid(await post<Envelope<null>>('/personnel/employee/emergency/delete', { id }), '删除紧急联系人')
}

export async function saveFamily(input: ContactInput): Promise<ContactRow> {
  const view = unwrap(
    await post<Envelope<Record<string, unknown>>>('/personnel/employee/family/save', {
      employeeId: input.employeeId,
      id: input.id || undefined,
      memberName: input.name.trim(),
      relationship: input.relationship,
      mobile: input.mobile.trim(),
      address: input.address.trim(),
      birthdayMonth: (input.birthdayMonth ?? '').trim(),
      company: (input.company ?? '').trim(),
      jobTitle: (input.jobTitle ?? '').trim(),
    }),
    '保存家庭成员',
  )
  return toContact(view, 'memberName')
}

export async function deleteFamily(id: string): Promise<void> {
  unwrapVoid(await post<Envelope<null>>('/personnel/employee/family/delete', { id }), '删除家庭成员')
}

// ──── 写: 附件 (两步 —— 文件本体先走 /api/file/upload?biz=personnel 落盘, 这里只登记元数据) ────

/** 详情页四类子行的 kind 判别 (PersonnelSubRowDrawer 与详情页共用) */
export type SubRowKind = 'education' | 'work' | 'emergency' | 'family'

/** kind → 中文名 (区块标题 / 弹窗标题 / 回执文案单源) */
export const SUB_ROW_LABELS: Record<SubRowKind, string> = {
  education: '教育经历',
  work: '工作经历',
  emergency: '紧急联系人',
  family: '家庭成员',
}

/** 附件材料类型选项 (AttachmentBizTypeEnum 全 10 档) */
export const ATTACHMENT_BIZ_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 0, label: '其他' },
  { code: 1, label: '员工照片' },
  { code: 2, label: '身份证人像面' },
  { code: 3, label: '身份证国徽面' },
  { code: 4, label: '学位证书' },
  { code: 5, label: '毕业证书' },
  { code: 6, label: '前公司离职证明' },
  { code: 7, label: '奖励证明' },
  { code: 8, label: '无犯罪证明' },
  { code: 9, label: '合同附件' },
]

export interface AttachmentInput {
  employeeId: string
  bizType: number | null
  fileName: string
  /** /api/file/upload 落盘后的受控相对路径 (必须 personnel/ 前缀, 后端 PER 闸) */
  storedPath: string
  contentType: string
  fileSize: number | null
}

export async function addAttachment(input: AttachmentInput): Promise<AttachmentRow> {
  const view = unwrap(
    await post<Envelope<Record<string, unknown>>>('/personnel/employee/attachment/add', {
      employeeId: input.employeeId,
      bizType: input.bizType,
      fileName: input.fileName,
      storedPath: input.storedPath,
      contentType: input.contentType,
      fileSize: input.fileSize,
    }),
    '登记附件',
  )
  return toAttachment(view)
}

export async function deleteAttachment(id: string): Promise<void> {
  unwrapVoid(await post<Envelope<null>>('/personnel/employee/attachment/delete', { id }), '删除附件')
}
