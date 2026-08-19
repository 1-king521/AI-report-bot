export type NotifyStatus =
  | 'PENDING'
  | 'SUCCESS'
  | 'PARTIAL_FAILURE'
  | 'FAILED'
  | 'NO_RECIPIENT'

export type NotificationStatus = 'PENDING' | 'SUCCESS' | 'FAILED'

export interface Filing {
  id: number
  filingNo: string
  reporterId: string
  reporterName: string
  departmentId: number | null
  departmentName: string | null
  aiTool: string
  purpose: string
  filingTime: string
  notifyStatus: NotifyStatus
}

export interface NotificationRecord {
  id: number
  receiverId: string
  receiverName: string
  status: NotificationStatus
  errorMessage: string | null
  retryCount: number
  sentTime: string | null
  createdAt: string
}

export interface FilingDetail {
  filing: Filing
  notifications: NotificationRecord[]
}

export interface PageResponse<T> {
  content: T[]
  totalElements: number
  totalPages: number
  size: number
  number: number
  first: boolean
  last: boolean
  empty: boolean
}

export interface FilingQuery {
  reporterName?: string
  departmentName?: string
  notifyStatus?: NotifyStatus | ''
  startDate?: string
  endDate?: string
  page: number
  size: number
}
