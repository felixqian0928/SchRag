export const materialStatusText: Record<string, string> = {
  DRAFT: '草稿',
  PENDING: '待审批',
  APPROVED: '已通过',
  REJECTED: '已驳回',
  ARCHIVED: '已归档',
  DELETED: '已被删除'
}

export const materialStatusType: Record<string, string> = {
  DRAFT: 'info',
  PENDING: 'warning',
  APPROVED: 'success',
  REJECTED: 'danger',
  ARCHIVED: 'info',
  DELETED: 'info'
}

export const articleStatusText: Record<string, string> = {
  DRAFT: '草稿',
  PENDING: '待审核',
  APPROVED: '已通过',
  REJECTED: '已驳回'
}

export const articleStatusType: Record<string, string> = {
  DRAFT: 'info',
  PENDING: 'warning',
  APPROVED: 'success',
  REJECTED: 'danger'
}

export const nodeStatusText: Record<string, string> = {
  ASSIGNED: '待开始',
  IN_PROGRESS: '进行中',
  DONE: '已完成'
}

export const nodeStatusType: Record<string, string> = {
  ASSIGNED: 'info',
  IN_PROGRESS: 'warning',
  DONE: 'success'
}

export const nodeTypeText: Record<string, string> = {
  PRE_PROMOTION: '活动前宣传',
  ON_SITE: '现场实拍',
  WRITING: '宣传稿撰写',
  LAYOUT: '排版发布',
  OTHER: '其他'
}

export const roleText: Record<string, string> = {
  OWNER: '超级管理员',
  TEACHER: '老师',
  STUDENT: '学生'
}

export const roleType: Record<string, string> = {
  OWNER: 'danger',
  TEACHER: 'warning',
  STUDENT: 'info'
}

export const workStatusText: Record<string, string> = {
  WORKING: '工作',
  OFF: '不工作'
}

export const joinStatusText: Record<string, string> = {
  PENDING: '待填写邀请码',
  APPLIED: '待审批',
  ACTIVE: '已加入',
  REJECTED: '被拒绝'
}

export const joinStatusType: Record<string, string> = {
  PENDING: 'warning',
  APPLIED: 'warning',
  ACTIVE: 'success',
  REJECTED: 'danger'
}

export const availabilityText: Record<string, string> = {
  IDLE: '空闲',
  BUSY: '忙碌',
  OFF: '不工作'
}

export const availabilityType: Record<string, string> = {
  IDLE: 'success',
  BUSY: 'danger',
  OFF: 'info'
}

export const availabilityColor: Record<string, string> = {
  IDLE: '#67c23a',
  BUSY: '#f56c6c',
  OFF: '#909399'
}

export const genderText: Record<string, string> = {
  MALE: '男',
  FEMALE: '女',
  OTHER: '其他',
  UNKNOWN: '未填写'
}

export const workIntentOptions = [
  '摄影', '摄像', '视频剪辑', '新闻写作', '平面设计', '采访', '主持', '排版', '新媒体运营'
]

export const fileTypeText: Record<string, string> = {
  IMAGE: '图片',
  VIDEO: '视频',
  DOC: '文档'
}

export function formatSize(size?: number): string {
  if (!size || size <= 0) return '-'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

export function notifyRoute(actionType: string, bizType: string, bizId: number): string {
  switch (actionType) {
    case 'REVIEW_MATERIAL':
    case 'REVIEW_ARTICLE':
      return '/review'
    case 'EDIT_MATERIAL':
      return '/my-materials'
    case 'EDIT_ARTICLE':
      return `/articles/${bizId}/edit`
    case 'VIEW_ACTIVITY':
      return bizType === 'MATERIAL' ? '/library' : `/activities/${bizId}`
    case 'EDIT_PROFILE':
      return '/profile'
    case 'JOIN_ORG':
      return '/join'
    default:
      return '/notifications'
  }
}

/** 把后端的模型标识翻成老师能看懂的说法，避免 local-rule 这类内部标识直接暴露 */
export function modelLabel(model?: string | null): string {
  if (!model) return '未调用大模型'
  if (model === 'local-rule') return '本地规则（未调用大模型）'
  if (model === 'local-template') return '本地模板（未调用大模型）'
  return model
}
