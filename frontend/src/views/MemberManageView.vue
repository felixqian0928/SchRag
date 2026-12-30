<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">组织与成员</h2>
        <div class="page-subtitle">
          学生和老师都用组织邀请码申请加入；身份决定你是学生还是老师，管理权限单独授予，两者互不影响
        </div>
      </div>
      <el-button @click="reload">刷新</el-button>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="组织与成员" name="members">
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
          <div class="muted" style="margin-top: 10px">
            学生或老师注册后用这个邀请码提交加入申请；更换后旧邀请码立即失效。
          </div>
        </div>

        <div class="card-block">
          <div class="flex-between" style="margin-bottom: 12px">
            <div class="section-title">待审批加入申请</div>
            <span class="muted">同意后对方会收到通知，并在下次进入系统时被要求完善档案</span>
          </div>
          <el-table :data="applications" size="small" empty-text="暂无待审批申请">
            <el-table-column label="申请人" min-width="170">
              <template #default="{ row }">
                <div class="member-cell">
                  <el-avatar :size="30" :src="avatarUrl(row.userId, row.avatarPath)">{{ row.realName?.slice(0, 1) }}</el-avatar>
                  <div>
                    <div>{{ row.realName }}</div>
                    <div class="muted" style="font-size: 12px">{{ row.username }}</div>
                  </div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="身份" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="roleType[row.role] as any">{{ roleText[row.role] || '-' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="studentNo" label="学号/工号" width="120" />
            <el-table-column prop="college" label="学院" min-width="120" />
            <el-table-column label="专业 / 班级" min-width="160">
              <template #default="{ row }">
                <span v-if="row.major || row.className">{{ row.major || '-' }} · {{ row.className || '-' }}</span>
                <span v-else class="muted">未填写</span>
              </template>
            </el-table-column>
            <el-table-column prop="applyRemark" label="申请说明" min-width="150" show-overflow-tooltip />
            <el-table-column prop="createdAt" label="提交时间" width="165" />
            <el-table-column label="操作" width="150">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="approve(row)">同意</el-button>
                <el-button text type="danger" size="small" @click="reject(row)">拒绝</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="card-block">
          <div class="flex-between" style="margin-bottom: 12px">
            <div class="section-title">组织成员</div>
            <el-input v-model="keyword" placeholder="姓名/账号/学号" clearable style="width: 220px"
              @keyup.enter="loadMembers" @clear="loadMembers" />
          </div>
          <el-table :data="members" size="small" empty-text="还没有正式成员">
            <el-table-column label="成员" min-width="170">
              <template #default="{ row }">
                <div class="member-cell">
                  <el-avatar :size="30" :src="avatarUrl(row.userId, row.avatarPath)">{{ row.realName?.slice(0, 1) }}</el-avatar>
                  <div>
                    <div>
                      {{ row.realName }}
                      <el-tag v-if="row.admin && row.role !== 'OWNER'" size="small" type="warning" effect="plain"
                        style="margin-left: 4px">管理员</el-tag>
                    </div>
                    <div class="muted" style="font-size: 12px">{{ row.username }}</div>
                  </div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="身份" width="80">
              <template #default="{ row }">
                <el-tag size="small" :type="roleType[row.role] as any">{{ roleText[row.role] }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="college" label="学院" min-width="110" />
            <el-table-column label="专业 / 班级" min-width="150">
              <template #default="{ row }">
                <span v-if="row.major || row.className">{{ row.major || '-' }} · {{ row.className || '-' }}</span>
                <span v-else class="muted">未填写</span>
              </template>
            </el-table-column>
            <el-table-column label="工作状态" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="row.workStatus === 'OFF' ? 'info' : 'success'">
                  {{ workStatusText[row.workStatus] }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="标签" min-width="200">
              <template #default="{ row }">
                <div class="tag-list">
                  <el-tag v-for="tag in row.tags" :key="tag" size="small" effect="plain">{{ tag }}</el-tag>
                  <span v-if="!row.tags?.length" class="muted">未填写档案</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="110">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openProfile(row)">查看档案</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane v-if="store.isOwner" label="用户与角色" name="users">
        <div class="card-block">
          <div class="muted" style="margin-bottom: 12px; line-height: 1.7">
            只有超级管理员能改身份和授管理员权限。身份只管「是学生还是老师」，管理员权限才是能审批、能管理部门的凭据，
            所以老师默认没有管理权限，学生也可以被授予。
          </div>
          <div class="filter-bar">
            <el-input v-model="userKeyword" placeholder="账号/姓名搜索" clearable style="width: 200px"
              @keyup.enter="loadUsers" />
            <el-select v-model="userRole" clearable placeholder="身份" style="width: 140px" @change="loadUsers">
              <el-option label="超级管理员" value="OWNER" />
              <el-option label="老师" value="TEACHER" />
              <el-option label="学生" value="STUDENT" />
            </el-select>
            <el-button @click="loadUsers">查询</el-button>
          </div>

          <el-table v-loading="usersLoading" :data="users" size="small">
            <el-table-column prop="id" label="ID" width="60" />
            <el-table-column prop="realName" label="姓名" min-width="130" />
            <el-table-column prop="username" label="账号" min-width="120" />
            <el-table-column label="身份" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="roleType[row.role] as any">{{ roleText[row.role] }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="管理权限" width="110">
              <template #default="{ row }">
                <el-tag v-if="row.role === 'OWNER' || row.admin" size="small" type="warning">管理员</el-tag>
                <span v-else class="muted">普通成员</span>
              </template>
            </el-table-column>
            <el-table-column label="专业 / 班级" min-width="150">
              <template #default="{ row }">
                <span v-if="row.major || row.className">{{ row.major || '-' }} · {{ row.className || '-' }}</span>
                <span v-else class="muted">未填写</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">
                  {{ row.status === 1 ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="230">
              <template #default="{ row }">
                <template v-if="row.role !== 'OWNER'">
                  <el-button v-if="row.role === 'STUDENT'" text type="primary" size="small"
                    @click="changeRole(row, 'TEACHER')">设为老师</el-button>
                  <el-button v-else text type="primary" size="small"
                    @click="changeRole(row, 'STUDENT')">设为学生</el-button>
                  <el-button v-if="!row.admin" text type="success" size="small"
                    @click="changeAdmin(row, true)">授予管理员</el-button>
                  <el-button v-else text type="warning" size="small"
                    @click="changeAdmin(row, false)">撤销管理员</el-button>
                </template>
                <span v-else class="muted">超级管理员不可变更</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-drawer v-model="profileDrawer" append-to-body title="成员档案" size="420px">
      <template v-if="current">
        <div class="member-cell" style="margin-bottom: 16px">
          <el-avatar :size="52" :src="avatarUrl(current.userId, current.avatarPath)">{{ current.realName?.slice(0, 1) }}</el-avatar>
          <div>
            <div style="font-weight: 600">{{ current.realName }}</div>
            <div class="muted">
              {{ current.college || '未填写学院' }} · {{ current.major || '未填写专业' }} ·
              {{ current.className || '未填写班级' }}
            </div>
          </div>
        </div>
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="身份 / 权限">
            {{ roleText[current.role] }}{{ current.role !== 'OWNER' && current.admin ? ' · 管理员' : '' }}
          </el-descriptions-item>
          <el-descriptions-item label="学号/工号">{{ current.studentNo || '未填写' }}</el-descriptions-item>
          <el-descriptions-item label="专业">{{ current.major || '未填写' }}</el-descriptions-item>
          <el-descriptions-item label="班级">{{ current.className || '未填写' }}</el-descriptions-item>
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

    <el-dialog append-to-body v-model="rejectDialog" title="拒绝加入申请" width="460px">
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
import { orgApi, profileApi, userApi } from '../api'
import { avatarUrl } from '../api/http'
import type { InviteVO, JoinApplicationVO, MemberProfileVO, UserVO } from '../api/types'
import { genderText, roleText, roleType, workStatusText } from '../utils/labels'
import { useUserStore } from '../store/user'

const store = useUserStore()

const tab = ref<'members' | 'users'>('members')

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

const users = ref<UserVO[]>([])
const userKeyword = ref('')
const userRole = ref('')
const usersLoading = ref(false)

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

async function loadUsers() {
  if (!store.isOwner) return
  usersLoading.value = true
  try {
    users.value = await userApi.list({
      keyword: userKeyword.value || undefined,
      role: userRole.value || undefined
    })
  } finally {
    usersLoading.value = false
  }
}

async function reload() {
  await loadAll()
  await loadUsers()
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
    await reload()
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
    await reload()
  } finally {
    reviewing.value = false
  }
}

function openProfile(member: MemberProfileVO) {
  current.value = member
  profileDrawer.value = true
}

async function changeRole(row: UserVO, target: 'TEACHER' | 'STUDENT') {
  const action = target === 'TEACHER' ? '设为老师' : '设为学生'
  try {
    await ElMessageBox.confirm(
      `确认把「${row.realName}」${action}？改成学生后会同时撤销管理员权限。`,
      action, { type: 'warning' }
    )
    await userApi.changeRole(row.id, target)
    ElMessage.success('身份已更新，对方会收到通知')
    await reload()
  } catch {
    // 取消
  }
}

async function changeAdmin(row: UserVO, admin: boolean) {
  const action = admin ? '授予管理员' : '撤销管理员'
  try {
    await ElMessageBox.confirm(`确认对「${row.realName}」${action}？`, action, { type: 'warning' })
    await userApi.changeAdmin(row.id, admin)
    ElMessage.success(admin ? '已授予管理员权限' : '已撤销管理员权限')
    await reload()
  } catch {
    // 取消
  }
}

onMounted(reload)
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
