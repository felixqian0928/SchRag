<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">通知中心</h2>
        <div class="page-subtitle">加入申请、待审批、审批结果、派工与角色变更都会通知；点击后仍会做权限校验</div>
      </div>
      <div class="flex-gap">
        <el-switch v-model="unreadOnly" active-text="只看未读" @change="load" />
        <el-button @click="markAll">全部标记已读</el-button>
        <el-button @click="load">刷新</el-button>
      </div>
    </div>

    <div class="card-block">
      <div v-if="notifications.length === 0" class="muted" style="text-align: center; padding: 30px 0">暂无通知</div>
      <div v-for="item in notifications" :key="item.id" class="notice-item" :class="{ unread: !item.isRead }"
        @click="open(item)">
        <div class="flex-between">
          <div>
            <el-tag size="small" :type="tagType(item.type)">{{ typeText(item.type) }}</el-tag>
            <span style="margin-left: 8px">{{ item.content }}</span>
          </div>
          <div class="flex-gap">
            <template
              v-if="item.type === 'JOIN_APPLIED' && item.actionType === 'REVIEW_APPLICATION' && !processed.has(item.id)">
              <el-button size="small" type="primary" @click.stop="approve(item)">同意</el-button>
              <el-button size="small" type="danger" plain @click.stop="reject(item)">拒绝</el-button>
            </template>
            <span class="notice-time">{{ item.createdAt }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { notificationApi, orgApi } from '../api'
import type { NotificationVO } from '../api/types'
import { notifyRoute } from '../utils/labels'
import { useUserStore } from '../store/user'

const router = useRouter()
const store = useUserStore()

const notifications = ref<NotificationVO[]>([])
const unreadOnly = ref(false)
const processed = ref<Set<number>>(new Set())

const TYPE_TEXT: Record<string, string> = {
  MATERIAL_SUBMITTED: '待审批素材',
  MATERIAL_APPROVED: '素材通过',
  MATERIAL_REJECTED: '素材驳回',
  ARTICLE_SUBMITTED: '待审核稿件',
  ARTICLE_APPROVED: '稿件通过',
  ARTICLE_REJECTED: '稿件驳回',
  ROLE_CHANGED: '角色变更',
  NODE_ASSIGNED: '派工通知',
  NODE_WORKER_ASSIGNED: '加入工作队伍',
  JOIN_APPLIED: '加入申请',
  JOIN_APPROVED: '加入通过',
  JOIN_REJECTED: '加入被拒'
}

function typeText(type: string) {
  return TYPE_TEXT[type] || type
}

function tagType(type: string) {
  if (type.endsWith('REJECTED')) return 'danger'
  if (type.endsWith('APPROVED')) return 'success'
  if (type.endsWith('SUBMITTED') || type === 'JOIN_APPLIED') return 'warning'
  return 'info'
}

async function load() {
  notifications.value = await notificationApi.list(unreadOnly.value)
}

async function open(item: NotificationVO) {
  if (!item.isRead) {
    await notificationApi.markRead(item.id)
    item.isRead = true
    await store.refreshUnread()
  }
  const path = notifyRoute(item.actionType, item.bizType, item.bizId)
  if (path !== '/notifications') {
    router.push(path)
  }
}

async function approve(item: NotificationVO) {
  try {
    await ElMessageBox.confirm('确认同意该学生加入组织？', '审批加入申请')
    await orgApi.review(item.bizId, 'APPROVED')
    ElMessage.success('已同意，对方会收到通知')
    processed.value.add(item.id)
    await notificationApi.markRead(item.id)
    await Promise.all([load(), store.refreshUnread()])
  } catch {
    // 取消
  }
}

async function reject(item: NotificationVO) {
  try {
    const { value } = await ElMessageBox.prompt('请填写拒绝理由（必填）', '拒绝加入申请', {
      inputType: 'textarea',
      inputValidator: (input) => (input && input.trim() ? true : '拒绝理由不能为空')
    })
    await orgApi.review(item.bizId, 'REJECTED', value.trim())
    ElMessage.success('已拒绝，对方会收到理由')
    processed.value.add(item.id)
    await notificationApi.markRead(item.id)
    await Promise.all([load(), store.refreshUnread()])
  } catch {
    // 取消
  }
}

async function markAll() {
  await notificationApi.markAllRead()
  await store.refreshUnread()
  await load()
}

onMounted(load)
</script>
