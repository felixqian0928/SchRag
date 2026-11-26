package com.campus.media.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.media.domain.MemberProfile;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MemberProfileMapper extends BaseMapper<MemberProfile> {
}
