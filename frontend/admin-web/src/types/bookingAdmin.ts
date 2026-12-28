import type { PageResult } from '@/types/api'

/** 与 openapi v2.0.0 对齐：预约/订单/开门事件管理端查询（M4-07） */

export type BookingStatus =
  | 'PENDING_PAYMENT'
  | 'CONFIRMED'
  | 'IN_USE'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'EXPIRED'

export type PaymentStatus = 'PENDING_PAYMENT' | 'PAID' | 'CLOSED' | 'REFUNDED'

export type PaymentChannel = 'PLATFORM_MOCK'

export type DeviceEventType = 'OPEN_DOOR'

export type DeviceEventStatus = 'SUCCESS' | 'FAILED'

export interface BookingManageQuery {
  page?: number
  size?: number
  storeId?: string
  status?: BookingStatus
  /** 按 start_time 所在自然日筛选，YYYY-MM-DD */
  date?: string
}

export interface BookingManageVO {
  bookingId: string
  bookingNo: string
  /** v2.1.0：关联订单 ID，可为空（openapi 2.1.1 nullable） */
  orderId: string | null
  orderNo: string | null
  /** v2.1.0：顾客 ID（手机号/昵称等 M4-08 资料接口） */
  customerId: string
  paymentStatus: PaymentStatus | null
  storeId: string
  storeName: string
  roomId: string
  roomName: string
  roomTypeName: string
  setMealId: string
  setMealName: string
  packagePrice: number
  durationMinutes: number
  startTime: string
  endTime: string
  bookingStatus: BookingStatus
  expiresAt: string | null
  createdAt: string
}

export interface OrderManageQuery {
  page?: number
  size?: number
  storeId?: string
  paymentStatus?: PaymentStatus
}

export interface OrderManageVO {
  orderId: string
  orderNo: string
  bookingId: string
  bookingNo: string
  storeId: string
  storeName: string
  roomName: string
  setMealName: string
  startTime: string
  endTime: string
  totalAmount: number
  payableAmount: number
  paidAmount: number
  paymentStatus: PaymentStatus
  paymentChannel: PaymentChannel
  expiresAt: string
  paidAt: string | null
  createdAt: string
}

export interface DeviceEventQuery {
  bookingId?: string
  storeId?: string
}

export interface DeviceEventVO {
  id: string
  bookingId: string
  /** v2.1.0：预约号 */
  bookingNo: string
  roomId: string
  /** v2.1.0：包厢名称 */
  roomName: string
  eventType: DeviceEventType
  eventStatus: DeviceEventStatus
  occurredAt: string
}

export type BookingPage = PageResult<BookingManageVO>
export type OrderPage = PageResult<OrderManageVO>
