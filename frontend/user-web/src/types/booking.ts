/**
 * 预约交易域模型 —— 逐字段对齐 `docs/api/openapi.yaml` v4.6.0
 * 时间一律 ISO-8601 带 +08:00；金额整数分；ID 字符串。
 */

export type BookingStatus =
  | 'PENDING_PAYMENT'
  | 'CONFIRMED'
  | 'IN_USE'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'EXPIRED'

export type PaymentStatus = 'PENDING_PAYMENT' | 'PAID' | 'CLOSED' | 'REFUNDED'

export type RoomLiveStatus = 'FREE' | 'BOOKED' | 'IN_USE'

/** 时间轴阻塞段 */
export interface BlockedIntervalVO {
  startTime: string
  endTime: string
  reason: 'OCCUPIED' | 'CLOSED'
}

export interface CurrentStatusVO {
  status: RoomLiveStatus
  endsAt: string | null
}

/** GET /api/bookings/room-realtime */
export interface RoomRealtimeVO {
  roomId: string
  displayStart: string
  displayEnd: string
  blockedIntervals: BlockedIntervalVO[]
  currentStatus: CurrentStatusVO
}

/** GET /api/bookings/room-realtime/{roomId} */
export interface RoomRealtimeDetailVO extends RoomRealtimeVO {
  /** yyyy-MM-dd */
  date: string
  suggestedStartTime: string | null
}

/** GET /api/bookings/status-counts —— 我的预约按状态统计 */
export interface BookingStatusCountVO {
  pendingPayment: number
  confirmed: number
  inUse: number
  completed: number
  cancelled: number
  expired: number
}

/** POST /api/bookings 请求体：只传这三个字段 */
export interface BookingCreateDTO {
  roomId: string
  setMealId: string
  /** ISO-8601 带 +08:00，分钟精度 */
  startTime: string
}

/** POST /api/bookings 200 同步创建结果 / AI confirm BOOK 200 同步结果 */
export interface BookingCreatedVO {
  bookingId: string
  bookingNo: string
  orderId: string
  orderNo: string
  bookingStatus: 'PENDING_PAYMENT'
  paymentStatus: 'PENDING_PAYMENT'
  startTime: string
  endTime: string
  expiresAt: string
  /** 整数分 */
  payableAmount: number
}

export interface BookingVO {
  bookingId: string
  bookingNo: string
  /** 关联订单ID（v2.1.0 补录）：预约列表可直接发起支付 */
  orderId: string | null
  /** 顾客ID（v2.1.0；手机号/昵称待 M4-08 资料接口） */
  customerId?: string
  orderNo: string | null
  paymentStatus: PaymentStatus | null
  storeId: string
  storeName: string
  roomId: string
  roomName: string
  roomTypeName: string
  setMealId: string
  setMealName: string
  /** 整数分 */
  packagePrice: number
  durationMinutes: number
  startTime: string
  endTime: string
  bookingStatus: BookingStatus
  expiresAt: string | null
  createdAt: string
}

export interface OrderVO {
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
  /** 整数分 */
  totalAmount: number
  /** 整数分 */
  payableAmount: number
  /** 整数分 */
  paidAmount: number
  paymentStatus: PaymentStatus
  paymentChannel: 'PLATFORM_MOCK'
  expiresAt: string
  paidAt: string | null
  createdAt: string
}

export interface PaymentResultVO {
  orderId: string
  orderNo: string
  paymentStatus: PaymentStatus
  paidAmount: number
  paidAt: string | null
}
