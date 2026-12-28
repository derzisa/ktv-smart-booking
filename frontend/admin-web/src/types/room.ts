// 包厢字段以 openapi v1.4.0（读）+ backend RoomSaveDTO/RoomUpdateDTO（写）为准。
export type RoomStatus = 'ENABLED' | 'DISABLED' | 'MAINTENANCE'

export interface RoomVO {
  id: string
  storeId: string
  roomTypeId: string
  name: string
  capacity: number
  status: RoomStatus
  roomTypeName: string
  minCapacity: number
  maxCapacity: number
}

export interface RoomSaveDTO {
  storeId: string
  name: string
  roomTypeId: string
  status: RoomStatus
  remark?: string
}

export interface RoomUpdateDTO {
  storeId?: string
  name?: string
  roomTypeId?: string
  status?: RoomStatus
  remark?: string
}

export interface RoomQuery {
  page?: number
  size?: number
  storeId?: string
  roomTypeId?: string
  status?: RoomStatus
  capacityMin?: number
}
