export type Role = 'OWNER' | 'TEACHER' | 'STUDENT'
export type MaterialStatus = 'DRAFT' | 'PENDING' | 'APPROVED' | 'REJECTED' | 'ARCHIVED' | 'DELETED'
export type ArticleStatus = 'DRAFT' | 'PENDING' | 'APPROVED' | 'REJECTED'
export type WorkStatus = 'WORKING' | 'OFF'
export type JoinStatus = 'PENDING' | 'APPLIED' | 'ACTIVE' | 'REJECTED'
export type Availability = 'IDLE' | 'BUSY' | 'OFF'

export interface UserVO {
  id: number
  username: string
  realName: string
  role: Role
  status: number
  gender?: string
  studentNo?: string
  college?: string
  major?: string
  className?: string
  admin: boolean
  avatarPath?: string
  workStatus: WorkStatus
  joinStatus: JoinStatus
  profileCompleted: boolean
  createdAt: string
}

export interface TagVO {
  name: string
  source: 'AI' | 'MANUAL'
}

export interface SkillVO {
  name: string
  proficiency: number
}

export interface MemberProfileVO {
  userId: number
  username: string
  realName: string
  role: Role
  admin: boolean
  gender?: string
  studentNo?: string
  college?: string
  major?: string
  className?: string
  avatarPath?: string
  workStatus: WorkStatus
  joinStatus: JoinStatus
  specialties?: string
  workIntents: string[]
  dailyHours?: number
  availableFrom?: string
  availableTo?: string
  workExperience?: string
  skills: SkillVO[]
  tags: string[]
  profileCompleted: boolean
}

export interface NodeWorkerVO {
  userId: number
  realName: string
  avatarPath?: string
  forceAssigned: boolean
  assignedAt?: string
}

export interface CandidateVO {
  userId: number
  realName: string
  username: string
  avatarPath?: string
  workStatus: WorkStatus
  availability: Availability
  availabilityText: string
  tags: string[]
  conflictNodes: string[]
  matchScore: number
  aiComment: string
  recommended: boolean
  assigned: boolean
}

export interface AssignmentPlanVO {
  nodeId: number
  activityTitle: string
  nodeName: string
  startTime?: string
  endTime?: string
  analysis: string
  keyPoints: string[]
  requiredSkills: string[]
  aiGenerated: boolean
  model: string
  notice: string
  candidates: CandidateVO[]
}

export interface InviteVO {
  orgName: string
  inviteCode: string
}

export interface JoinApplicationVO {
  id: number
  userId: number
  username?: string
  realName?: string
  role?: Role
  gender?: string
  studentNo?: string
  college?: string
  major?: string
  className?: string
  avatarPath?: string
  inviteCode: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  applyRemark?: string
  reviewReason?: string
  reviewerName?: string
  reviewedAt?: string
  createdAt: string
}

export interface ActivityVO {
  id: number
  title: string
  description?: string
  startTime?: string
  location?: string
  status: 'ONGOING' | 'ARCHIVED'
  createdBy: number
  creatorName: string
  nodeCount: number
  materialCount: number
  articleCount: number
  pendingCount: number
  createdAt: string
}

export interface NodeVO {
  id: number
  activityId: number
  activityTitle: string
  name: string
  type: string
  assigneeId: number
  assigneeName: string
  startTime?: string
  endTime?: string
  status: 'ASSIGNED' | 'IN_PROGRESS' | 'DONE'
  remark?: string
  materialCount: number
  workers: NodeWorkerVO[]
  createdAt: string
}

export interface MaterialVO {
  id: number
  activityId: number
  activityTitle: string
  workNodeId: number
  nodeName: string
  uploaderId: number
  uploaderName: string
  uploaderRole: Role
  title: string
  fileType: 'IMAGE' | 'VIDEO' | 'DOC'
  fileName: string
  fileSize: number
  mimeType?: string
  description?: string
  currentVersion: number
  status: MaterialStatus
  tags: TagVO[]
  lastReviewReason?: string
  selfReviewed: boolean
  createdAt: string
  updatedAt: string
}

export interface ArticleVO {
  id: number
  activityId: number
  activityTitle: string
  title: string
  authorId: number
  authorName: string
  authorRole: Role
  currentVersion: number
  status: ArticleStatus
  content: string
  lastReviewReason?: string
  selfReviewed: boolean
  createdAt: string
  updatedAt: string
}

export interface ArticleVersionVO {
  versionNo: number
  content?: string
  changeNote?: string
  submitterName: string
  submittedAt: string
  current: boolean
  deletable: boolean
}

export interface VersionVO {
  versionNo: number
  fileName: string
  fileSize: number
  description?: string
  changeNote?: string
  submitterName: string
  submittedAt: string
}

export interface ReviewVO {
  versionNo: number
  submitterName?: string
  submittedAt?: string
  reviewerName: string
  result: string
  reason?: string
  selfReview: boolean
  reviewedAt: string
}

export interface NotificationVO {
  id: number
  type: string
  bizId: number
  bizType: string
  content: string
  isRead: boolean
  actionType: string
  createdAt: string
}

export interface AiTagSuggestion {
  materialId: number
  tags: TagVO[]
  recognition?: string
  aiGenerated: boolean
  model: string
  notice: string
}

export interface AiDraft {
  title: string
  content: string
  referenceMaterialIds: number[]
  aiGenerated: boolean
  model: string
  notice: string
}

export interface AiPolish {
  content: string
  aiGenerated: boolean
  model: string
  notice: string
}

export interface AiSearchHit {
  bizType: string
  bizId: number
  title: string
  content: string
  score: number
}

export interface DashboardVO {
  activities: number
  pendingMaterials: number
  pendingArticles: number
  myNodes: number
  approvedMaterials: number
  unreadNotifications: number
}

export interface AiTaskLog {
  id: number
  materialId?: number
  taskType: string
  modelName: string
  inputSummary?: string
  outputSummary?: string
  operatorId?: number
  createdAt: string
}
