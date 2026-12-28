import type { BookingStatus, DeviceEventStatus, PaymentStatus } from '@/types/bookingAdmin'

export interface StatusMeta {
  label: string
  dot: string
}

export const BOOKING_STATUS_META: Record<BookingStatus, StatusMeta> = {
  PENDING_PAYMENT: { label: '待支付', dot: 'dot-orange' },
  CONFIRMED: { label: '已确认', dot: 'dot-green' },
  IN_USE: { label: '使用中', dot: 'dot-blue' },
  COMPLETED: { label: '已完成', dot: 'dot-gray' },
  CANCELLED: { label: '已取消', dot: 'dot-gray' },
  EXPIRED: { label: '已过期', dot: 'dot-gray' }
}

export const PAYMENT_STATUS_META: Record<PaymentStatus, StatusMeta> = {
  PENDING_PAYMENT: { label: '待支付', dot: 'dot-orange' },
  PAID: { label: '已支付', dot: 'dot-green' },
  CLOSED: { label: '已关闭', dot: 'dot-gray' },
  REFUNDED: { label: '已退款', dot: 'dot-gray' }
}

export const DEVICE_EVENT_STATUS_META: Record<DeviceEventStatus, StatusMeta> = {
  SUCCESS: { label: '成功', dot: 'dot-green' },
  FAILED: { label: '失败', dot: 'dot-red' }
}

export const PAYMENT_CHANNEL_LABEL: Record<string, string> = {
  PLATFORM_MOCK: '模拟支付'
}
