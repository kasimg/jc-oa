// @vitest-environment jsdom
// 月度计薪单 Excel 导出 (2026-12-01 月度计薪单导出Excel重构刀): 文件名月份两位补零 / Base64 → Blob 二进制保真 /
// 导出链路吃 {xlsxBase64} 落盘不抛 (缺文件折 Error(人话))。按调用方方式测, mock @/api/http。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { post } from '@/api/http'
import { exportPayrollMonthlies, payrollMonthlyExportFilename } from '@/data/payrollMonthly'
import { base64ToBlob } from '@/utils/csv'

const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const XLSX_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

/** jsdom 无 createObjectURL: 给 downloadBlob 兜底; a.click 不真导航, 只记落盘文件名 */
let savedName = ''

beforeEach(() => {
  postMock.mockReset()
  savedName = ''
  URL.createObjectURL = vi.fn((): string => 'blob:mock')
  URL.revokeObjectURL = vi.fn((): void => {})
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement): void {
    savedName = this.download
  })
})

describe('payrollMonthlyExportFilename — 月份两位补零', () => {
  it('两位月份原样: 2026-11 → 月度计薪单_2026_11.xlsx', () => {
    expect(payrollMonthlyExportFilename('2026', '11')).toBe('月度计薪单_2026_11.xlsx')
  })

  it('一位月份补零: 2026-3 → 月度计薪单_2026_03.xlsx', () => {
    expect(payrollMonthlyExportFilename('2026', '3')).toBe('月度计薪单_2026_03.xlsx')
  })
})

describe('base64ToBlob — 二进制保真', () => {
  it('xlsx 魔数 PK\\x03\\x04 字节与 MIME 原样落 Blob', async () => {
    const blob = base64ToBlob(btoa('PK\x03\x04'), XLSX_MIME)
    expect(blob.size).toBe(4)
    expect(blob.type).toBe(XLSX_MIME)
    const bytes = new Uint8Array(await blob.arrayBuffer())
    expect([...bytes]).toEqual([0x50, 0x4B, 0x03, 0x04])
  })
})

describe('exportPayrollMonthlies — Excel 内联回包落盘', () => {
  it('{xlsxBase64} 回包下载为 月度计薪单_2026_11.xlsx 且不抛', async () => {
    postMock.mockResolvedValue(ok({ xlsxBase64: btoa('PK\x03\x04'), rowCount: 1 }))
    await expect(exportPayrollMonthlies('1', '2026', '11')).resolves.toBeUndefined()
    expect(savedName).toBe('月度计薪单_2026_11.xlsx')
  })

  it('服务端未回文件折 Error(人话)', async () => {
    postMock.mockResolvedValue(ok({ rowCount: 0 }))
    await expect(exportPayrollMonthlies('1', '2026', '11')).rejects.toThrow('导出失败：服务端未返回文件')
  })
})