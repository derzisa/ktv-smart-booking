/**
 * AI 智能预约助手类型 —— 逐字段对齐 `docs/api/openapi.yaml` v4.4.0
 */

export interface AiChatRequest {
  sessionId?: string | null
  /** v4.3.0 本轮对话唯一标识（前端 UUID，≤64 字符），用于取消关联 */
  turnId?: string | null
  /** 1~500 字 */
  message: string
}

/** v4.3.0 POST /api/ai/chat/cancel 请求体 */
export interface AiChatCancelRequest {
  turnId: string
  sessionId?: string | null
}

export interface AiBookProposalSummary {
  storeName: string
  roomName: string
  roomTypeName: string
  setMealName: string
  startTime: string
  endTime: string
  durationMinutes: number
  /** 预估金额（整数分）；确认时以后端重算为准 */
  payableAmount: number
}

export interface AiBookProposal {
  type: 'BOOK'
  confirmToken: string
  expiresAt: string
  summary: AiBookProposalSummary
}

export interface AiCancelProposalSummary {
  bookingId: string
  bookingNo: string
  storeName: string
  roomName: string
  startTime: string
  bookingStatus: string
}

export interface AiCancelProposal {
  type: 'CANCEL'
  confirmToken: string
  expiresAt: string
  summary: AiCancelProposalSummary
}

export type AiProposal = AiBookProposal | AiCancelProposal

export type AiAttachmentType = 'STORES' | 'ROOMS' | 'PACKAGES' | 'BOOKINGS'

export interface AiStoreItem {
  id: string
  name: string
  city?: string | null
  district?: string | null
  address?: string | null
  contactNumber?: string | null
  openTime?: string | null
  closeTime?: string | null
  status?: string | null
}

export interface AiStoresAttachment {
  type: 'STORES'
  stores: AiStoreItem[]
  total?: number | null
  truncated?: boolean | null
  hint?: string | null
}

export interface AiRoomItem {
  roomId: string
  roomName: string
  roomTypeId?: string | null
  roomTypeName: string
  minCapacity: number
  maxCapacity: number
  status?: string | null
  available?: boolean | null
  reason?: string | null
}

export interface AiRoomsAttachment {
  type: 'ROOMS'
  mode: 'LIST' | 'AVAILABILITY'
  storeId?: string | null
  storeName: string
  openTime?: string | null
  closeTime?: string | null
  startTime?: string | null
  endTime?: string | null
  durationMinutes?: number | null
  totalRooms?: number | null
  availableCount?: number | null
  rooms: AiRoomItem[]
}

export interface AiPackageItem {
  id: string
  name: string
  priceAmount: number
  durationMinutes: number
  roomTypeIds?: string[]
}

export interface AiPackagesAttachment {
  type: 'PACKAGES'
  storeName?: string | null
  total?: number | null
  packages: AiPackageItem[]
}

export interface AiBookingItem {
  bookingId: string
  bookingNo: string
  storeName: string
  roomName: string
  roomTypeName?: string | null
  setMealName?: string | null
  startTime: string
  endTime?: string | null
  bookingStatus: string
  paymentStatus?: string | null
  payableAmount?: number | null
  expiresAt?: string | null
}

export interface AiBookingsAttachment {
  type: 'BOOKINGS'
  total?: number | null
  bookings: AiBookingItem[]
}

/** 收敛后 4 种只读附件（openapi v4.4.0），仅作展示（STORES 条目可跳转门店详情） */
export type AiAttachment =
  | AiStoresAttachment
  | AiRoomsAttachment
  | AiPackagesAttachment
  | AiBookingsAttachment

export interface AiChatResponse {
  sessionId: string
  reply: string
  proposal?: AiProposal | null
  attachments?: AiAttachment[] | null
}

export interface AiConfirmRequest {
  confirmToken: string
}
