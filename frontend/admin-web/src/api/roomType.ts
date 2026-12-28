import type { RoomTypeQuery, RoomTypeSaveDTO, RoomTypeUpdateDTO, RoomTypeVO } from '@/types/roomType'
import { del, get, patch, post } from '@/utils/request'

/** 包厢类型为全局配置，返回数组、不分页（backend RoomTypeQueryDTO：name 模糊） */
export function getRoomTypeList(params: RoomTypeQuery = {}): Promise<RoomTypeVO[]> {
  return get<RoomTypeVO[]>('/room-types', { ...params })
}

export function getRoomType(id: string): Promise<RoomTypeVO> {
  return get<RoomTypeVO>(`/room-types/${id}`)
}

export function createRoomType(data: RoomTypeSaveDTO): Promise<null> {
  return post<null>('/room-types', data)
}

export function updateRoomType(id: string, data: RoomTypeUpdateDTO): Promise<null> {
  return patch<null>(`/room-types/${id}`, data)
}

export function deleteRoomType(id: string): Promise<null> {
  return del<null>(`/room-types/${id}`)
}
