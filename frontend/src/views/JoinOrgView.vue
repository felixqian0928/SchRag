<template>
  <div class="join-page">
    <div class="join-card">
      <div class="join-title">加入校园媒体中心</div>
      <div class="join-sub">
        学生和老师注册完成后都需要用组织邀请码申请加入，审核通过后即可参与活动与素材协作
      </div>

      <el-alert v-if="application && application.status === 'PENDING'" type="warning" :closable="false"
        show-icon title="申请已提交，等待老师审批" style="margin-bottom: 16px">
        <div class="muted">
          提交时间：{{ application.createdAt }}
          <template v-if="application.applyRemark"> · 说明：{{ application.applyRemark }}</template>
        </div>
      </el-alert>

      <el-alert v-if="application && application.status === 'REJECTED'" type="error" :closable="false"
        show-icon title="上次申请被拒绝" style="margin-bottom: 16px">
        <div class="muted">理由：{{ application.reviewReason || '未填写' }}，可修改后重新申请</div>
      </el-alert>

      <el-form v-if="!pending" :model="form" label-position="top" @submit.prevent>
        <el-form-item label="组织邀请码" required>
          <el-input v-model="form.inviteCode" size="large" placeholder="向老师或管理员索取邀请码" />
        </el-form-item>
        <el-form-item label="申请说明（选填）">
          <el-input v-model="form.remark" type="textarea" :rows="3"
            placeholder="简单介绍你的专业/所授课程、技能或想参与的方向" maxlength="500" show-word-limit />
        </el-form-item>
        <el-button type="primary" size="large" style="width: 100%" :loading="submitting" @click="submit">
          提交加入申请
        </el-button>
      </el-form>

      <div v-else class="flex-gap" style="justify-content: center; margin-top: 8px">
        <el-button :loading="refreshing" @click="refresh">刷新申请状态</el-button>
        <el-button type="primary" plain @click="signOut">退出登录</el-button>
      </div>

      <div class="muted" style="margin-top: 16px; line-height: 1.8">
        <template v-if="pending">老师审批通过前，这个账号只能停留在本页；可以先退出登录，稍后回来刷新查看结果。</template>
        邀请码只有拥有者和管理员可以查看；申请提交后老师会在「通知中心」收到提醒，并可以直接同意或拒绝。
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { orgApi } from '../api'
import type { JoinApplicationVO } from '../api/types'
import { useUserStore } from '../store/user'

const router = useRouter()
const store = useUserStore()

const form = reactive({ inviteCode: '', remark: '' })
const application = ref<JoinApplicationVO | null>(null)
const submitting = ref(false)
const refreshing = ref(false)
const pending = computed(() => application.value?.status === 'PENDING')

async function load() {
  application.value = await orgApi.myApplication()
  await store.fetchMe()
  if (store.user?.joinStatus === 'ACTIVE') {
    router.replace('/')
  }
}

async function refresh() {
  refreshing.value = true
  try {
    await load()
    if (store.user?.joinStatus === 'ACTIVE') {
      ElMessage.success('你已加入组织')
      return
    }
    if (application.value?.status === 'PENDING') {
      ElMessage.info('仍在等待老师审批，通过后这里会自动跳转')
    } else if (application.value?.status === 'REJECTED') {
      ElMessage.warning('上次申请被拒绝，可修改申请说明后重新提交')
    } else {
      ElMessage.info('当前没有加入申请记录')
    }
  } finally {
    refreshing.value = false
  }
}

async function signOut() {
  await store.logout()
  router.replace('/login')
}

async function submit() {
  if (!form.inviteCode.trim()) {
    ElMessage.warning('请填写组织邀请码')
    return
  }
  submitting.value = true
  try {
    application.value = await orgApi.apply(form.inviteCode.trim(), form.remark.trim() || undefined)
    if (store.user) store.user.joinStatus = 'APPLIED'
    ElMessage.success('申请已提交，请等待老师审批')
  } catch {
    // 统一提示
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.join-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #1f2d3d 0%, #2d70f5 100%);
  padding: 24px;
}

.join-card {
  width: 520px;
  background: #fff;
  border-radius: 12px;
  padding: 28px 32px 24px;
  box-shadow: 0 18px 50px rgba(15, 30, 60, 0.25);
}

.join-title {
  font-size: 20px;
  font-weight: 700;
  margin-bottom: 6px;
}

.join-sub {
  font-size: 13px;
  color: #7a8699;
  margin-bottom: 20px;
  line-height: 1.7;
}
</style>
