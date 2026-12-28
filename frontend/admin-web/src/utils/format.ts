import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'

dayjs.extend(utc)

// 全链路时区 Asia/Shanghai（AGENTS §5.5）
const OFFSET_MINUTES = 8 * 60

/**
 * 金额：后端统一整数分（Long），展示时除以 100。
 * 注意：分可能超过 Number.MAX_SAFE_INTEGER 的场景不存在于本项目，直接 Number 转换即可。
 */
export function formatAmount(amountInFen: number | string | null | undefined): string {
  if (amountInFen === null || amountInFen === undefined || amountInFen === '') {
    return '-'
  }
  const fen = Number(amountInFen)
  if (Number.isNaN(fen)) {
    return '-'
  }
  return `¥${(fen / 100).toFixed(2)}`
}

/** 展示用：2026-11-19 19:00:00 */
export function formatDateTime(value: string | number | Date | null | undefined): string {
  if (!value) {
    return '-'
  }
  return dayjs(value).utcOffset(OFFSET_MINUTES).format('YYYY-MM-DD HH:mm:ss')
}

/** 提交用：ISO-8601 带偏移量，如 2026-11-19T19:00:00+08:00（禁止 toISOString，AGENTS §5.5） */
export function toIsoWithOffset(value: string | number | Date): string {
  return `${dayjs(value).utcOffset(OFFSET_MINUTES).format('YYYY-MM-DDTHH:mm:ss')}+08:00`
}
