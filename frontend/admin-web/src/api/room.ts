import type { PageResult } from '@/types/api'
import type { RoomQuery, RoomSaveDTO, RoomUpdateDTO, RoomVO } from '@/types/room'
import { del, get, patch, post } from '@/utils/request'

export function getRoomList(params: RoomQuery = {}): Promise<PageResult<RoomVO>> {
  return get<PageResult<RoomVO>>('/rooms', { ...params })
}

export function getRoom(id: string): Promise<RoomVO> {
  return get<RoomVO>(`/rooms/${id}`)
}

export function createRoom(data: RoomSaveDTO): Promise<null> {
  return post<null>('/rooms', data)
}

export function updateRoom(id: string, data: RoomUpdateDTO): Promise<null> {
  return patch<null>(`/rooms/${id}`, data)
}

export function deleteRoom(id: string): Promise<null> {
  return del<null>(`/rooms/${id}`)
}
