// 二维码生成纯件 — 前端首枚（2026-12-23 待入职登记二维码刀）：
// 唯一出口封装 qrcode 库的 PNG data URL 生成，固定中等纠错 + 2 格白边 + 240px（抽屉展示 200px 的 1.2 倍，
// 保存图清晰）；业务侧只传文本，不各自拼选项。
import { toDataURL, type QRCodeToDataURLOptions } from 'qrcode'

const QR_OPTIONS: QRCodeToDataURLOptions = {
  errorCorrectionLevel: 'M',
  margin: 2,
  width: 240,
}

/** 文本 → 纯二维码 PNG data URL；空文本拒绝（不生成空白码） */
export async function qrPngDataUrl(text: string): Promise<string> {
  const value = text.trim()
  if (!value) throw new Error('二维码内容为空')
  return toDataURL(value, QR_OPTIONS)
}