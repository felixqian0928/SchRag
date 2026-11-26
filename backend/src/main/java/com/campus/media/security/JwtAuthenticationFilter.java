package com.campus.media.security;

import com.campus.media.domain.SysUser;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.service.CacheService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** 未正式加入组织的学生仍然可以访问的接口：登录态、加入申请、个人档案、头像、通知。 */
    private static final List<String> JOIN_ALLOWED_PREFIXES = List.of(
            "/api/auth/", "/api/org/", "/api/profile", "/api/files/", "/api/notifications");

    private final JwtService jwtService;
    private final SysUserMapper userMapper;
    private final CacheService cacheService;

    public JwtAuthenticationFilter(JwtService jwtService, SysUserMapper userMapper, CacheService cacheService) {
        this.jwtService = jwtService;
        this.userMapper = userMapper;
        this.cacheService = cacheService;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null
                && !cacheService.isTokenBlacklisted(token)) {
            var claims = jwtService.parse(token).orElse(null);
            if (claims != null) {
                SysUser user = userMapper.selectById(claims.id());
                if (user != null && Integer.valueOf(1).equals(user.getStatus())) {
                    Role role = Role.of(user.getRole());
                    boolean admin = Integer.valueOf(1).equals(user.getAdminFlag());
                    AuthUser authUser = new AuthUser(user.getId(), user.getUsername(), user.getRealName(), role, admin);
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(authUser, null,
                                    List.of(new SimpleGrantedAuthority(role.authority())));
                    SecurityContextHolder.getContext().setAuthentication(authentication);

                    // 还没正式加入组织的人（学生和老师都一样），除加入申请相关接口外一律拦截
                    if (role != Role.OWNER && !SysUser.JOIN_ACTIVE.equals(user.getJoinStatus())
                            && !joinAllowed(request.getRequestURI())) {
                        writeJson(response, 403, "请先用组织邀请码申请加入，审批通过后再使用其他功能");
                        return;
                    }
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    private boolean joinAllowed(String uri) {
        return JOIN_ALLOWED_PREFIXES.stream().anyMatch(uri::startsWith);
    }

    private void writeJson(HttpServletResponse response, int code, String message) throws IOException {
        response.setStatus(code);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"code\":" + code + ",\"message\":\"" + message + "\",\"data\":null}");
    }

    /**
     * 浏览器里 &lt;img&gt;/&lt;video&gt; 无法携带请求头，因此文件读取接口额外接受 ?token= 查询参数。
     */
    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        if (request.getRequestURI().startsWith("/api/files")) {
            String queryToken = request.getParameter("token");
            if (queryToken != null && !queryToken.isBlank()) {
                return queryToken.trim();
            }
        }
        return null;
    }
}
