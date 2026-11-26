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

    <div class="card-block">
      <div v-if="profile" class="profile-head">
        <el-avatar :size="64" :src="avatarUrl(profile.userId)">
          {{ profile.realName?.slice(0, 1) }}
        </el-avatar>
        <div>
          <div class="profile-name">{{ profile.realName }}</div>
          <div class="muted">
            {{ profile.college || '未填写学院' }} · {{ profile.major || '未填写专业' }} ·
            {{ profile.className || '未填写班级' }} · {{ profile.studentNo || '未填写学号' }} ·
            {{ genderText[profile.gender || 'UNKNOWN'] }}
          </div>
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
import { profileApi } from '../api'
import { avatarUrl } from '../api/http'
import type { MemberProfileVO } from '../api/types'
import ProfileForm from '../components/ProfileForm.vue'
import { genderText, joinStatusText, joinStatusType } from '../utils/labels'
import { useUserStore } from '../store/user'

const store = useUserStore()
const profile = ref<MemberProfileVO | null>(null)

async function load() {
  profile.value = await profileApi.me()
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
  padding-bottom: 18px;
  margin-bottom: 18px;
  border-bottom: 1px solid #ebeef5;
}

.profile-name {
  font-size: 17px;
  font-weight: 600;
  margin-bottom: 4px;
}

.profile-tags {
  margin-left: auto;
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  max-width: 50%;
  justify-content: flex-end;
}
</style>
