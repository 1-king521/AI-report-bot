import axios from 'axios'
import type {
  Filing,
  FilingDetail,
  FilingQuery,
  NotificationRecord,
  PageResponse,
} from './types'

const request = axios.create({ baseURL: 'http://192.168.13.71:8081', timeout: 15000 })

export const fetchFilings = async (query: FilingQuery) => {
  const params = Object.fromEntries(
    Object.entries(query).filter(([, value]) => value !== '' && value !== undefined),
  )
  const { data } = await request.get<PageResponse<Filing>>('/api/filings', { params })
  return data
}

export const fetchFilingDetail = async (id: number) => {
  const { data } = await request.get<FilingDetail>(`/api/filings/${id}`)
  return data
}

export const retryNotification = async (id: number) => {
  const { data } = await request.post<NotificationRecord>(`/api/notifications/${id}/retry`)
  return data
}

export const retryOa = async (id: number) => {
  const { data } = await request.post<Filing>(`/api/filings/${id}/oa/retry`)
  return data
}
