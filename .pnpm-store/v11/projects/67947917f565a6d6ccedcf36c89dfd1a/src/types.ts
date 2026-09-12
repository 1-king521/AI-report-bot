export type NotifyStatus =
  | 'PENDING'
  | 'SUCCESS'
  | 'PARTIAL_FAILURE'
  | 'FAILED'
  | 'NO_RECIPIENT'
  | 'NOT_REQUIRED'

export type NotificationStatus = 'PENDING' | 'SUCCESS' | 'FAILED'
export type RiskLevel = 'GENERAL' | 'HIGH'
export type OaStatus = 'NOT_REQUIRED' | 'NOT_CONFIGURED' | 'PENDING' | 'CREATE_FAILED'

export interface DepartmentSummary {
  id: number | null
  name: string | null
}

export interface UserSummary {
  userId: string
  name: string
}

export interface Filing {
  id: number
  filingNo: string
  reporterId: string
  reporterName: string
  departmentId: number | null
  departmentName: string | null
  departments: DepartmentSummary[]
  ccRecipients: UserSummary[]
  aiTool: string
  purpose: string
  usageScenario: string | null
  riskQ1: boolean
  riskQ2: boolean
  riskQ3: boolean
  riskQ4: boolean
  riskQ5: boolean
  riskSignalCount: number
  riskLevel: RiskLevel
  riskRuleVersion: string
  oaStatus: OaStatus
  oaProcessInstanceId: string | null
  oaErrorMessage: string | null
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
  riskLevel?: RiskLevel | ''
  startDate?: string
  endDate?: string
  page: number
  size: number
}
