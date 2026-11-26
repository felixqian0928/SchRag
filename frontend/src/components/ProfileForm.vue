<template>
  <div class="profile-form">
    <el-form :model="form" label-width="110px" label-position="right">
      <el-row :gutter="16">
        <el-col :span="12">
          <el-form-item label="学号/工号" required>
            <el-input v-model="form.studentNo" placeholder="例如 20230001" maxlength="40" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="性别" required>
            <el-select v-model="form.gender" style="width: 100%">
              <el-option label="男" value="MALE" />
              <el-option label="女" value="FEMALE" />
              <el-option label="其他" value="OTHER" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>

      <el-row :gutter="16">
        <el-col :span="12">
          <el-form-item label="所属二级学院" required>
            <el-input v-model="form.college" placeholder="例如 新闻传播学院" maxlength="80" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="专业" required>
            <el-input v-model="form.major" placeholder="例如 广播电视编导" maxlength="80" />
          </el-form-item>
        </el-col>
      </el-row>

      <el-form-item label="班级" required>
        <el-input v-model="form.className" placeholder="例如 编导2301" maxlength="80" />
      </el-form-item>

      <el-form-item label="个人特长">
        <el-input v-model="form.specialties" placeholder="用逗号分隔，例如 摄影,海报设计" maxlength="500" />
      </el-form-item>

      <el-form-item label="个人技能" required>
        <div class="skill-list">
          <div v-for="(skill, index) in form.skills" :key="index" class="skill-row">
            <el-select v-model="skill.name" filterable allow-create default-first-option
              placeholder="选择或输入技能" style="width: 220px">
              <el-option v-for="option in skillOptions" :key="option" :label="option" :value="option" />
            </el-select>
            <el-rate v-model="skill.proficiency" :max="5" show-text
              :texts="['入门', '入门', '熟练', '精通', '精通']" />
            <el-button text type="danger" @click="removeSkill(index)">删除</el-button>
          </div>
          <el-button text type="primary" :disabled="form.skills.length >= 12" @click="addSkill">
            + 添加技能
          </el-button>
        </div>
      </el-form-item>

      <el-form-item label="工作意向" required>
        <el-checkbox-group v-model="form.workIntents">
          <el-checkbox v-for="option in intentOptions" :key="option" :label="option" :value="option" />
        </el-checkbox-group>
      </el-form-item>

      <el-row :gutter="16">
        <el-col :span="12">
          <el-form-item label="每天可投入" required>
            <el-input-number v-model="form.dailyHours" :min="0.5" :max="24" :step="0.5" />
            <span class="muted" style="margin-left: 6px">小时</span>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="可参与时段" required>
            <el-date-picker v-model="monthRange" type="monthrange" range-separator="至"
              start-placeholder="开始年月" end-placeholder="结束年月" value-format="YYYY-MM"
              style="width: 100%" />
          </el-form-item>
        </el-col>
      </el-row>

      <el-form-item label="工作经历">
        <el-input v-model="form.workExperience" type="textarea" :rows="3"
          placeholder="选填：参与过的活动、负责的工作、作品等" maxlength="4000" show-word-limit />
      </el-form-item>

      <div class="muted" style="margin: 4px 0 14px 110px">
        档案会被提炼成标签（技能·熟练度、意向·方向），指派活动时老师可以看到；不会公开给其他学生。
      </div>

      <el-form-item>
        <el-button type="primary" :loading="saving" @click="save">保存档案</el-button>
        <slot name="footer-extra" />
      </el-form-item>
    </el-form>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { profileApi } from '../api'
import type { MemberProfileVO } from '../api/types'
import { workIntentOptions } from '../utils/labels'

const props = defineProps<{ profile?: MemberProfileVO | null }>()
const emit = defineEmits<{ (e: 'saved', profile: MemberProfileVO): void }>()

const skillOptions = ['摄影', '摄像', '视频剪辑', '新闻写作', '平面设计', '采访', '主持', '排版', '文案', '新媒体运营']
const intentOptions = workIntentOptions

const form = reactive({
  studentNo: '',
  college: '',
  major: '',
  className: '',
  gender: 'MALE',
  specialties: '',
  workIntents: [] as string[],
  dailyHours: 2,
  workExperience: '',
  skills: [] as Array<{ name: string; proficiency: number }>
})
const monthRange = ref<[string, string] | null>(null)
const saving = ref(false)

function fill(profile: MemberProfileVO | null | undefined) {
  if (!profile) return
  form.studentNo = profile.studentNo || ''
  form.college = profile.college || ''
  form.major = profile.major || ''
  form.className = profile.className || ''
  form.gender = profile.gender && profile.gender !== 'UNKNOWN' ? profile.gender : 'MALE'
  form.specialties = profile.specialties || ''
  form.workIntents = [...(profile.workIntents || [])]
  form.dailyHours = profile.dailyHours ? Number(profile.dailyHours) : 2
  form.workExperience = profile.workExperience || ''
  form.skills = (profile.skills || []).map((skill) => ({
    name: skill.name,
    proficiency: skill.proficiency || 3
  }))
  monthRange.value = profile.availableFrom && profile.availableTo
    ? [profile.availableFrom.slice(0, 7), profile.availableTo.slice(0, 7)]
    : null
}

function addSkill() {
  form.skills.push({ name: '', proficiency: 3 })
}

function removeSkill(index: number) {
  form.skills.splice(index, 1)
}

function monthToDate(month: string, endOfMonth: boolean) {
  const [year, value] = month.split('-').map(Number)
  const lastDay = new Date(year, value, 0).getDate()
  const day = endOfMonth ? lastDay : 1
  return `${month}-${String(day).padStart(2, '0')}`
}

async function save() {
  if (!form.studentNo.trim() || !form.college.trim() || !form.major.trim() || !form.className.trim()) {
    ElMessage.warning('请填写学号/工号与所属二级学院')
    return
  }
  const skills = form.skills.filter((skill) => skill.name && skill.name.trim())
  if (skills.length === 0) {
    ElMessage.warning('请至少添加一项个人技能')
    return
  }
  if (form.workIntents.length === 0) {
    ElMessage.warning('请选择工作意向')
    return
  }
  if (!monthRange.value || monthRange.value.length !== 2) {
    ElMessage.warning('请选择愿意参与的时间段')
    return
  }
  saving.value = true
  try {
    const saved = await profileApi.save({
      gender: form.gender,
      studentNo: form.studentNo.trim(),
      college: form.college.trim(),
      major: form.major.trim(),
      className: form.className.trim(),
      specialties: form.specialties.trim() || undefined,
      workIntents: form.workIntents,
      dailyHours: form.dailyHours,
      availableFrom: monthToDate(monthRange.value[0], false),
      availableTo: monthToDate(monthRange.value[1], true),
      workExperience: form.workExperience.trim() || undefined,
      skills: skills.map((skill) => ({ name: skill.name.trim(), proficiency: skill.proficiency }))
    })
    ElMessage.success('个人档案已保存')
    emit('saved', saved)
  } catch {
    // 统一提示
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  if (props.profile) {
    fill(props.profile)
    return
  }
  try {
    fill(await profileApi.me())
  } catch {
    // 未登录时由路由守卫处理
  }
})
</script>

<style scoped>
.skill-list {
  width: 100%;
}

.skill-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
</style>
