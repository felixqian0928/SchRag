<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">组织与成员</h2>
        <div class="page-subtitle">邀请码只对拥有者/管理员可见；学生提交邀请码后在这里或通知中心审批</div>
      </div>
      <el-button @click="loadAll">刷新</el-button>
    </div>

    <div class="card-block">
      <div class="flex-between">
        <div>
          <b>{{ invite?.orgName || '校园媒体中心' }}</b>
          <span class="muted" style="margin-left: 10px">组织邀请码</span>
          <el-tag size="large" type="warning" effect="dark" style="margin-left: 8px; letter-spacing: 2px">
            {{ invite?.inviteCode || '未生成' }}
          </el-tag>
        </div>
        <div class="flex-gap">
          <el-button size="small" @click="copyCode">复制邀请码</el-button>
          <el-button size="small" type="warning" plain @click="rotate">更换邀请码</el-button>
        </div>
      </div>
      <div class="muted" style="margin-top: 10px">学生注册后用这个邀请码提交加入申请；更换后旧邀请码立即失效。</div>
    </div>

    <div class="card-block">
      <div class="flex-between" style="margin-bottom: 12px">
        <b>待审批加入申请</b>
        <span class="muted">同意后对方会收到通知，并在下次进入系统时被要求完善档案</span>
      </div>
      <el-table :data="applications" size="small" empty-text="暂无待审批申请">
        <el-table-column label="申请人" min-width="180">
          <template #default="{ row }">
            <div class="member-cell">
              <el-avatar :size="30" :src="avatarUrl(row.userId)">{{ row.realName?.slice(0, 1) }}</el-avatar>
              <div>
                <div>{{ row.realName }}</div>
                <div class="muted" style="font-size: 12px">{{ row.username }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="studentNo" label="学号/工号" width="130" />
        <el-table-column prop="college" label="学院" min-width="150" />
        <el-table-column label="性别" width="80">
          <template #default="{ row }">{{ genderText[row.gender || 'UNKNOWN'] }}</template>
        </el-table-column>
        <el-table-column prop="applyRemark" label="申请说明" min-width="180" show-overflow-tooltip />
        <el-table-column prop="createdAt" label="提交时间" width="170" />
        <el-table-column label="操作" width="170">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="approve(row)">同意</el-button>
            <el-button text type="danger" size="small" @click="reject(row)">拒绝</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card-block">
      <div class="flex-between" style="margin-bottom: 12px">
        <b>组织成员</b>
        <el-input v-model="keyword" placeholder="姓名/账号/学号" clearable style="width: 220px"
          @keyup.enter="loadMembers" @clear="loadMembers" />
      </div>
      <el-table :data="members" size="small" empty-text="还没有正式成员">
        <el-table-column label="成员" min-width="180">
          <template #default="{ row }">
            <div class="member-cell">
              <el-avatar :size="30" :src="avatarUrl(row.userId)">{{ row.realName?.slice(0, 1) }}</el-avatar>
              <div>
                <div>{{ row.realName }}</div>
                <div class="muted" style="font-size: 12px">{{ row.username }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="studentNo" label="学号/工号" width="130" />
        <el-table-column prop="college" label="学院" min-width="140" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.workStatus === 'OFF' ? 'info' : 'success'">
              {{ workStatusText[row.workStatus] }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="标签" min-width="260">
          <template #default="{ row }">
            <div class="tag-list">
              <el-tag v-for="tag in row.tags" :key="tag" size="small" effect="plain">{{ tag }}</el-tag>
              <span v-if="!row.tags?.length" class="muted">未填写档案</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="openProfile(row)">查看档案</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-drawer v-model="profileDrawer" title="成员档案" size="420px">
      <template v-if="current">
        <div class="member-cell" style="margin-bottom: 16px">
          <el-avatar :size="52" :src="avatarUrl(current.userId)">{{ current.realName?.slice(0, 1) }}</el-avatar>
          <div>
            <div style="font-weight: 600">{{ current.realName }}</div>
            <div class="muted">{{ current.college || '未填写学院' }} · {{ current.studentNo || '未填写学号' }}</div>
          </div>
        </div>
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="性别">{{ genderText[current.gender || 'UNKNOWN'] }}</el-descriptions-item>
          <el-descriptions-item label="工作状态">{{ workStatusText[current.workStatus] }}</el-descriptions-item>
          <el-descriptions-item label="工作意向">{{ current.workIntents.join('、') || '未填写' }}</el-descriptions-item>
          <el-descriptions-item label="个人特长">{{ current.specialties || '未填写' }}</el-descriptions-item>
          <el-descriptions-item label="每天可投入">{{ current.dailyHours ?? '-' }} 小时</el-descriptions-item>
          <el-descriptions-item label="可参与时段">
            {{ current.availableFrom || '-' }} 至 {{ current.availableTo || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="工作经历">{{ current.workExperience || '未填写' }}</el-descriptions-item>
          <el-descriptions-item label="技能">
            <div class="tag-list">
              <el-tag v-for="skill in current.skills" :key="skill.name" size="small">
                {{ skill.name }} · {{ ['', '入门', '入门', '熟练', '精通', '精通'][skill.proficiency] }}
              </el-tag>
            </div>
          </el-descriptions-item>
        </el-descriptions>
      </template>
    </el-drawer>

    <el-dialog v-model="rejectDialog" title="拒绝加入申请" width="460px">
      <el-input v-model="rejectReason" type="textarea" :rows="3" placeholder="请填写拒绝理由（必填）" maxlength="500" />
      <template #footer>
        <el-button @click="rejectDialog = false">取消</el-button>
        <el-button type="danger" :loading="reviewing" @click="confirmReject">确认拒绝</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { orgApi, profileApi } from '../api'
import { avatarUrl } from '../api/http'
import type { InviteVO, JoinApplicationVO, MemberProfileVO } from '../api/types'
import { genderText, workStatusText } from '../utils/labels'

const invite = ref<InviteVO | null>(null)
const applications = ref<JoinApplicationVO[]>([])
const members = ref<MemberProfileVO[]>([])
const keyword = ref('')
const current = ref<MemberProfileVO | null>(null)
const profileDrawer = ref(false)
const rejectDialog = ref(false)
const rejectReason = ref('')
const rejecting = ref<JoinApplicationVO | null>(null)
const reviewing = ref(false)

async function loadAll() {
  const [inviteData, applicationList, memberList] = await Promise.all([
    orgApi.invite(), orgApi.applications('PENDING'), profileApi.members(keyword.value || undefined)
  ])
  invite.value = inviteData
  applications.value = applicationList
  members.value = memberList
}

async function loadMembers() {
  members.value = await profileApi.members(keyword.value || undefined)
}

async function copyCode() {
  if (!invite.value?.inviteCode) return
  try {
    await navigator.clipboard.writeText(invite.value.inviteCode)
    ElMessage.success('邀请码已复制')
  } catch {
    ElMessage.warning(`请手动复制：${invite.value.inviteCode}`)
  }
}

async function rotate() {
  try {
    await ElMessageBox.confirm('更换后旧邀请码立即失效，确定继续？', '更换邀请码', { type: 'warning' })
    invite.value = await orgApi.rotateInvite()
    ElMessage.success(`新邀请码：${invite.value.inviteCode}`)
  } catch {
    // 取消
  }
}

async function approve(row: JoinApplicationVO) {
  try {
    await ElMessageBox.confirm(`同意「${row.realName}」加入组织？`, '审批加入申请')
    await orgApi.review(row.id, 'APPROVED')
    ElMessage.success('已同意，对方会收到通知')
    await loadAll()
  } catch {
    // 取消
  }
}

function reject(row: JoinApplicationVO) {
  rejecting.value = row
  rejectReason.value = ''
  rejectDialog.value = true
}

async function confirmReject() {
  if (!rejecting.value) return
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写拒绝理由')
    return
  }
  reviewing.value = true
  try {
    await orgApi.review(rejecting.value.id, 'REJECTED', rejectReason.value.trim())
    ElMessage.success('已拒绝，对方会收到理由')
    rejectDialog.value = false
    await loadAll()
  } finally {
    reviewing.value = false
  }
}

function openProfile(member: MemberProfileVO) {
  current.value = member
  profileDrawer.value = true
}

onMounted(loadAll)
</script>

<style scoped>
.member-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.tag-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
</style>
