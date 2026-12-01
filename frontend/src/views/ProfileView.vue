<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">个人档案</h2>
        <div class="page-subtitle">档案会被提炼成技能/意向标签，指派活动时老师可以看到，用于匹配合适的人</div>
      </div>
      <div class="flex-gap">
        <el-tag v-if="profile" :type="joinStatusType[profile.joinStatus] as any" effect="plain">
          {{ joinStatusText[profile.joinStatus] }}
        </el-tag>
        <el-tag v-if="profile" :type="profile.profileCompleted ? 'success' : 'warning'" effect="plain">
          {{ profile.profileCompleted ? '档案已完善' : '档案待完善' }}
        </el-tag>
      </div>
    </div>

    <div v-reveal class="card-block">
      <div v-if="profile" class="profile-head">
        <el-upload class="avatar-upload" :auto-upload="false" :show-file-list="false" accept="image/*"
          :on-change="onAvatarChange">
          <div v-loading="avatarUploading" class="avatar-box" title="点击更换头像">
            <el-avatar :size="64" :src="avatarUrl(profile.userId, profile.avatarPath)">
              {{ profile.realName?.slice(0, 1) }}
            </el-avatar>
            <div class="avatar-mask">更换头像</div>
          </div>
        </el-upload>
        <div>
          <div class="profile-name">{{ profile.realName }}</div>
          <div class="muted">
            {{ profile.college || '未填写学院' }} · {{ profile.major || '未填写专业' }} ·
            {{ profile.className || '未填写班级' }} · {{ profile.studentNo || '未填写学号' }} ·
            {{ genderText[profile.gender || 'UNKNOWN'] }}
          </div>
          <div class="avatar-hint">点击头像可上传新的头像图片（jpg / png / webp，不超过 5MB）</div>
        </div>
        <div class="profile-tags">
          <el-tag v-for="tag in profile.tags" :key="tag" size="small" effect="plain">{{ tag }}</el-tag>
        </div>
      </div>
      <ProfileForm :profile="profile" @saved="onSaved" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { UploadFile } from 'element-plus'
import { profileApi } from '../api'
import { avatarUrl } from '../api/http'
import type { MemberProfileVO } from '../api/types'
import ProfileForm from '../components/ProfileForm.vue'
import { genderText, joinStatusText, joinStatusType } from '../utils/labels'
import { useUserStore } from '../store/user'

const store = useUserStore()
const profile = ref<MemberProfileVO | null>(null)
const avatarUploading = ref(false)

async function load() {
  profile.value = await profileApi.me()
}

const AVATAR_MAX_BYTES = 5 * 1024 * 1024

async function onAvatarChange(file: UploadFile) {
  const raw = file.raw
  if (!raw) return
  if (!raw.type.startsWith('image/')) {
    ElMessage.warning('头像只能是图片文件（jpg / png / webp）')
    return
  }
  if (raw.size > AVATAR_MAX_BYTES) {
    ElMessage.warning('头像不能超过 5MB')
    return
  }
  const form = new FormData()
  form.append('avatar', raw)
  avatarUploading.value = true
  try {
    const updated = await profileApi.uploadAvatar(form)
    ElMessage.success('头像已更新')
    if (profile.value) {
      profile.value.avatarPath = updated.avatarPath
    }
    // 顶栏头像读的是 store.user，这里同步一下
    if (store.user) {
      store.user.avatarPath = updated.avatarPath
    }
  } finally {
    avatarUploading.value = false
  }
}

function onSaved(saved: MemberProfileVO) {
  profile.value = saved
  if (store.user) {
    store.user.profileCompleted = saved.profileCompleted
    store.user.studentNo = saved.studentNo
    store.user.college = saved.college
    store.user.major = saved.major
    store.user.className = saved.className
    store.user.gender = saved.gender
  }
}

onMounted(load)
</script>

<style scoped>
.profile-head {
  display: flex;
  align-items: center;
  gap: 16px;
  padding-bottom: 20px;
  margin-bottom: 20px;
  border-bottom: 1px solid var(--line-2);
}

.profile-name {
  margin-bottom: 5px;
  font-size: 18px;
  font-weight: 650;
  letter-spacing: -0.01em;
  color: var(--ink-900);
}

.profile-tags {
  margin-left: auto;
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  max-width: 50%;
  justify-content: flex-end;
}

.avatar-upload :deep(.el-upload) {
  display: block;
}

.avatar-box {
  position: relative;
  width: 64px;
  height: 64px;
  border-radius: 50%;
  overflow: hidden;
  cursor: pointer;
  box-shadow: 0 0 0 1px var(--line-1), 0 6px 16px -10px rgba(22, 32, 47, 0.5);
  transition: box-shadow 0.18s ease;
}

.avatar-box:hover {
  box-shadow: 0 0 0 3px var(--brand-100), 0 8px 20px -10px rgba(61, 107, 255, 0.6);
}

.avatar-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.45);
  color: #fff;
  font-size: 12px;
  opacity: 0;
  transition: opacity 0.2s;
}

.avatar-box:hover .avatar-mask {
  opacity: 1;
}

.avatar-hint {
  margin-top: 5px;
  font-size: 12px;
  color: var(--ink-400);
}
</style>
