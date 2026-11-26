package com.campus.media.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campus.media.common.BusinessException;
import com.campus.media.domain.Material;
import com.campus.media.domain.MaterialVersion;
import com.campus.media.domain.SysUser;
import com.campus.media.mapper.MaterialMapper;
import com.campus.media.mapper.MaterialVersionMapper;
import com.campus.media.mapper.SysUserMapper;
import com.campus.media.security.AuthUser;
import com.campus.media.security.SecurityUtils;
import com.campus.media.storage.FileStorageService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final MaterialMapper materialMapper;
    private final MaterialVersionMapper versionMapper;
    private final FileStorageService fileStorageService;
    private final SysUserMapper userMapper;

    public FileController(MaterialMapper materialMapper, MaterialVersionMapper versionMapper,
                          FileStorageService fileStorageService, SysUserMapper userMapper) {
        this.materialMapper = materialMapper;
        this.versionMapper = versionMapper;
        this.fileStorageService = fileStorageService;
        this.userMapper = userMapper;
    }

    /**
     * 头像：工作队伍、候选人列表、通知里都要直接展示，登录后即可读。
     */
    @GetMapping("/avatar/{userId}")
    public ResponseEntity<Resource> avatar(@PathVariable Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null || !StringUtils.hasText(user.getAvatarPath())) {
            throw BusinessException.notFound("该用户还没有上传头像");
        }
        return stream(user.getAvatarPath(), "avatar", imageMime(user.getAvatarPath()), false);
    }

    private String imageMime(String path) {
        String lower = path.toLowerCase();
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".bmp")) {
            return "image/bmp";
        }
        return "image/jpeg";
    }

    @GetMapping("/material/{materialId}")
    public ResponseEntity<Resource> preview(@PathVariable Long materialId,
                                            @RequestParam(defaultValue = "false") boolean download) {
        Material material = materialMapper.selectById(materialId);
        if (material == null) {
            throw BusinessException.notFound("素材不存在");
        }
        assertReadable(material, SecurityUtils.currentUser());
        return stream(material.getFilePath(), material.getFileName(), material.getMimeType(), download);
    }

    @GetMapping("/material/{materialId}/version/{versionNo}")
    public ResponseEntity<Resource> version(@PathVariable Long materialId, @PathVariable Integer versionNo,
                                            @RequestParam(defaultValue = "true") boolean download) {
        Material material = materialMapper.selectById(materialId);
        if (material == null) {
            throw BusinessException.notFound("素材不存在");
        }
        assertReadable(material, SecurityUtils.currentUser());
        MaterialVersion version = versionMapper.selectOne(new LambdaQueryWrapper<MaterialVersion>()
                .eq(MaterialVersion::getMaterialId, materialId)
                .eq(MaterialVersion::getVersionNo, versionNo));
        if (version == null) {
            throw BusinessException.notFound("该版本不存在");
        }
        return stream(version.getFilePath(), version.getFileName(), version.getMimeType(), download);
    }

    private void assertReadable(Material material, AuthUser viewer) {
        if (material.getUploaderId().equals(viewer.id()) || viewer.canManage()
                || Material.STATUS_APPROVED.equals(material.getStatus())) {
            return;
        }
        throw BusinessException.forbidden("无权查看该素材文件");
    }

    private ResponseEntity<Resource> stream(String relativePath, String fileName, String mimeType,
                                            boolean download) {
        Resource resource = new InputStreamResource(fileStorageService.open(relativePath));
        MediaType mediaType;
        try {
            mediaType = mimeType == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(mimeType);
        } catch (Exception ex) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        ContentDisposition disposition = ContentDisposition
                .builder(download ? "attachment" : "inline")
                .filename(fileName == null ? "file" : fileName, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=60")
                .body(resource);
    }
}
