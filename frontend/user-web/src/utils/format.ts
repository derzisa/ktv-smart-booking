import dayjs, { type ConfigType } from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'

dayjs.extend(utc)
dayjs.extend(timezone)
dayjs.tz.setDefault('Asia/Shanghai')

/** 展示用时间格式：精确到分钟即可（AGENTS §5.5 秒固定 00） */
const DISPLAY_DATETIME = 'YYYY-MM-DD HH:mm'

/**
 * 金额：后端整数分 → 展示文案（AGENTS §5.6）
 * 用整数运算拼接，避免 `fen / 100` 的浮点误差。
 */
export function formatAmount(amountInFen: number): string {
  if (!Number.isFinite(amountInFen)) {
    return '¥0.00'
  }
  const rounded = Math.round(amountInFen)
  const sign = rounded < 0 ? '-' : ''
  const abs = Math.abs(rounded)
  const yuan = Math.floor(abs / 100)
  const cent = String(abs % 100).padStart(2, '0')
  return `${sign}¥${yuan}.${cent}`
}

/** 展示用时间：ISO-8601（带偏移量）→ yyyy-MM-dd HH:mm，按 Asia/Shanghai 呈现 */
export function formatDateTime(value: string): string {
  return dayjs(value).tz().format(DISPLAY_DATETIME)
}

/** 套餐时长：分钟 → 「2 小时 30 分」这种给人看的写法 */
export function formatDuration(minutes: number): string {
  if (!Number.isFinite(minutes) || minutes <= 0) {
    return '—'
  }
  const total = Math.round(minutes)
  const hours = Math.floor(total / 60)
  const rest = total % 60
  if (hours === 0) {
    return `${rest} 分钟`
  }
  return rest === 0 ? `${hours} 小时` : `${hours} 小时 ${rest} 分`
}

/**
 * 营业时间归一：后端返回 "10:30:00"，契约写的是 HH:mm。
 * 不归一的话页面会显示成 "10:30:00 - 23:30:00"。
 */
export function formatHm(value?: string): string {
  if (!value) {
    return '—'
  }
  const matched = /^(\d{1,2}):(\d{2})/.exec(value)
  if (!matched) {
    return value
  }
  return `${String(Number(matched[1])).padStart(2, '0')}:${matched[2]}`
}


/**
 * 营业时间展示：跨夜（close <= open）带「次日」前缀；缺值或非法格式返回 ''。
 * 例：10:00:00/04:00:00 → 10:00–次日04:00；10:00:00/22:00:00 → 10:00–22:00。
 */
export function formatBusinessHours(openTime?: string, closeTime?: string): string {
  if (!openTime || !closeTime) {
    return ''
  }
  const open = formatHm(openTime)
  const close = formatHm(closeTime)
  if (!/^\d{2}:\d{2}$/.test(open) || !/^\d{2}:\d{2}$/.test(close)) {
    return ''
  }
  return close <= open ? `${open}–次日${close}` : `${open}–${close}`
}

/**
 * 提交用时间：必须是带 +08:00 偏移的 ISO-8601（AGENTS §5.5）
 * 禁止用 new Date().toISOString()，那会变成 UTC，后端按本地时间存会错 8 小时。
 */
export function toApiDateTime(value: ConfigType = new Date()): string {
  return dayjs(value).tz().format('YYYY-MM-DDTHH:mm:ss+08:00')
}
