// @vitest-environment jsdom
// 待入职登记链接抽屉二维码 (2026-12-23 待入职登记二维码刀):
// 仅待填写且未过期展示二维码 + 纯二维码 PNG 下载; 已提交/过期隐藏码; 生成失败内联提示不挡链接复制。
// 后端零改动: 复用既有 /personnel/intent/entry-link 与 /entry-submission 契约。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const qrMock = vi.hoisted(() => vi.fn())
vi.mock('qrcode', () => ({ toDataURL: qrMock }))
vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, defineComponent, h, nextTick, ref, type Ref } from 'vue'
import PersonnelEntryLinkDrawer from '@/components/PersonnelEntryLinkDrawer.vue'
import { get, post } from '@/api/http'
import { entryLinkUrl, entryQrFileName, type EntryLink } from '@/data/personnelEntryLink'
import { qrPngDataUrl } from '@/utils/qrcode'
import { toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const FUTURE = '2099-01-01T00:00:00'
const PAST = '2000-01-01T00:00:00'
const QR_DATA_URL = 'data:image/png;base64,FAKEQR'

interface Host {
  host: HTMLDivElement
  open: Ref<boolean>
  unmount: () => void
}

function mountDrawer(employeeId = 'emp-1', employeeName = '张三'): Host {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const open = ref(false)
  const Shell = defineComponent(() => () => h(PersonnelEntryLinkDrawer as never, {
    open: open.value,
    'onUpdate:open': (v: boolean) => { open.value = v },
    employeeId,
    employeeName,
  }))
  const app = createApp(Shell)
  app.mount(host)
  return { host, open, unmount: () => { app.unmount(); host.remove() } }
}

async function openDrawer(m: Host): Promise<void> {
  m.open.value = true
  await flushPromises()
  await flushPromises()
  await nextTick()
}

function linkView(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    employeeId: 'emp-1',
    token: 'tok-abcdef',
    path: '/entry/tok-abcdef',
    expiresAt: FUTURE,
    submittedAt: '',
    ...overrides,
  }
}

/** 期望链接 = 数据层单源（Vitest 同样吃本机 web/.env.local 的 VITE_ENTRY_BASE，不写死 origin） */
function urlOf(overrides: Partial<EntryLink> = {}): string {
  return entryLinkUrl({
    employeeId: 'emp-1',
    token: 'tok-abcdef',
    path: '/entry/tok-abcdef',
    expiresAt: FUTURE,
    submittedAt: '',
    ...overrides,
  })
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  qrMock.mockReset()
  qrMock.mockResolvedValue(QR_DATA_URL)
  getMock.mockResolvedValue(ok({ rows: [] }) as never)
})

afterEach(() => {
  document.body.innerHTML = ''
  toasts.splice(0, toasts.length)
  vi.clearAllMocks()
})

describe('待入职登记链接抽屉 · 二维码', () => {
  it('待填写有效链接: 展示二维码 + 保存 PNG + 原链接复制, 二维码编码同链接', async () => {
    postMock.mockResolvedValue(ok(linkView()) as never)
    const m = mountDrawer()
    await openDrawer(m)

    const expectedUrl = urlOf()
    const img = m.host.querySelector<HTMLImageElement>('[data-test="entry-qr-img"]')
    expect(img, '待填写未过期时应渲染二维码').toBeTruthy()
    expect(img!.getAttribute('src')).toBe(QR_DATA_URL)
    const download = m.host.querySelector<HTMLAnchorElement>('[data-test="entry-qr-download"]')
    expect(download, '二维码应提供保存按钮').toBeTruthy()
    expect(download!.getAttribute('href')).toBe(QR_DATA_URL)
    expect(download!.getAttribute('download')).toBe('入职登记二维码-张三.png')
    expect(m.host.textContent).toContain('待填写')
    const input = m.host.querySelector<HTMLInputElement>('input[aria-label="入职登记链接"]')
    expect(input?.value).toBe(expectedUrl)
    expect([...m.host.querySelectorAll('button')].some((b) => b.textContent?.includes('复制'))).toBe(true)
    expect(qrMock).toHaveBeenCalledWith(expectedUrl, { errorCorrectionLevel: 'M', margin: 2, width: 240 })
    expect(postMock).toHaveBeenCalledWith('/personnel/intent/entry-link', { id: 'emp-1' })
    m.unmount()
  })

  it('已提交: 不渲染二维码/保存钮, 该区域换成提交摘要', async () => {
    postMock.mockResolvedValue(ok(linkView({ submittedAt: '2026-12-23T09:00:00' })) as never)
    getMock.mockResolvedValue(ok({
      rows: [{
        state: 'submitted',
        submittedAt: '2026-12-23T10:20:00',
        fields: { mobile: '13800000000', email: 'a@b.com', residentialAddress: '北京' },
        blockRows: {
          5: [{ school: '北大', profession: '计科' }],
          6: [{ workName: '某司', workDuty: '开发' }],
        },
      }],
    }) as never)
    const m = mountDrawer()
    await openDrawer(m)

    expect(m.host.querySelector('[data-test="entry-qr-img"]')).toBeNull()
    expect(m.host.querySelector('[data-test="entry-qr-download"]')).toBeNull()
    expect(qrMock).not.toHaveBeenCalled()
    expect(getMock).toHaveBeenCalledWith('/personnel/intent/entry-submission?id=emp-1')
    const summary = m.host.querySelector('[data-test="entry-submission-summary"]')
    expect(summary, '已提交应在原二维码区域展示提交摘要').toBeTruthy()
    expect(summary?.textContent).toContain('提交摘要')
    expect(summary?.textContent).toContain('13800000000')
    expect(summary?.textContent).toContain('北大')
    expect(summary?.textContent).toContain('某司')
    expect(m.host.textContent).toContain('已提交')
    m.unmount()
  })

  it('链接生成失败: 只展示错误文案, 不出二维码与保存钮', async () => {
    postMock.mockRejectedValue(new Error('PER-1050 仅待入职状态可生成登记链接'))
    const m = mountDrawer()
    await openDrawer(m)

    expect(m.host.textContent).toContain('登记链接生成失败')
    expect(m.host.querySelector('[data-test="entry-qr-img"]')).toBeNull()
    expect(m.host.querySelector('[data-test="entry-qr-download"]')).toBeNull()
    expect(qrMock).not.toHaveBeenCalled()
    const last = toasts[toasts.length - 1]
    expect(last?.kind).toBe('err')
    expect(last?.msg).toContain('PER-1050')
    m.unmount()
  })

  it('二维码生成失败: 内联失败文案, 不出保存钮, 链接仍可复制', async () => {
    postMock.mockResolvedValue(ok(linkView()) as never)
    qrMock.mockRejectedValue(new Error('canvas unavailable'))
    const m = mountDrawer()
    await openDrawer(m)

    const errBox = m.host.querySelector('[data-test="entry-qr-err"]')
    expect(errBox?.textContent).toContain('二维码生成失败')
    expect(m.host.querySelector('[data-test="entry-qr-img"]')).toBeNull()
    expect(m.host.querySelector('[data-test="entry-qr-download"]')).toBeNull()
    const input = m.host.querySelector<HTMLInputElement>('input[aria-label="入职登记链接"]')
    expect(input?.value).toBe(urlOf())
    expect([...m.host.querySelectorAll('button')].some((b) => b.textContent?.includes('复制'))).toBe(true)
    m.unmount()
  })

  it('过期链接: 不渲染二维码与保存钮, 展示过期态', async () => {
    postMock.mockResolvedValueOnce(ok(linkView({ expiresAt: PAST })) as never)
      .mockResolvedValueOnce(ok(linkView({ token: 'tok-new', path: '/entry/tok-new' })) as never)
    const m = mountDrawer()
    await openDrawer(m)

    expect(m.host.textContent).toContain('已过期')
    expect(m.host.querySelector('[data-test="entry-qr-img"]')).toBeNull()
    expect(m.host.querySelector('[data-test="entry-qr-download"]')).toBeNull()
    expect(qrMock).not.toHaveBeenCalled()
    const input = m.host.querySelector<HTMLInputElement>('input[aria-label="入职登记链接"]')
    expect(input?.value).toBe(urlOf())

    const refresh = [...m.host.querySelectorAll('button')].find((b) => b.textContent?.includes('刷新状态'))
    expect(refresh, '抽屉底部应有刷新状态按钮').toBeTruthy()
    refresh!.click()
    await flushPromises()
    await flushPromises()
    await nextTick()

    const newUrl = urlOf({ token: 'tok-new', path: '/entry/tok-new' })
    const img = m.host.querySelector<HTMLImageElement>('[data-test="entry-qr-img"]')
    expect(img?.getAttribute('src')).toBe(QR_DATA_URL)
    expect(m.host.querySelector('[data-test="entry-qr-download"]')).toBeTruthy()
    expect(qrMock).toHaveBeenLastCalledWith(newUrl, { errorCorrectionLevel: 'M', margin: 2, width: 240 })
    m.unmount()
  })

  it('保存文件名: 非法字符换下划线, 姓名空回退员工编号, 全空回退员工', () => {
    expect(entryQrFileName('  张三  ', 'emp-1')).toBe('入职登记二维码-张三.png')
    expect(entryQrFileName('张/三:测试*', 'emp-1')).toBe('入职登记二维码-张_三_测试.png')
    expect(entryQrFileName('', 'emp-1')).toBe('入职登记二维码-emp-1.png')
    expect(entryQrFileName('', '')).toBe('入职登记二维码-员工.png')
  })

  it('二维码纯件: 空文本拒绝, 不调渲染库', async () => {
    await expect(qrPngDataUrl('   ')).rejects.toThrow('二维码内容为空')
    expect(qrMock).not.toHaveBeenCalled()
  })
})