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
import com.campus.media.service.MaterialThumbnailService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final MaterialMapper materialMapper;
    private final MaterialVersionMapper versionMapper;
    private final FileStorageService fileStorageService;
    private final SysUserMapper userMapper;
    private final MaterialThumbnailService thumbnailService;

    public FileController(MaterialMapper materialMapper, MaterialVersionMapper versionMapper,
                          FileStorageService fileStorageService, SysUserMapper userMapper,
                          MaterialThumbnailService thumbnailService) {
        this.materialMapper = materialMapper;
        this.versionMapper = versionMapper;
        this.fileStorageService = fileStorageService;
        this.userMapper = userMapper;
        this.thumbnailService = thumbnailService;
    }

    /**
     * 头像：工作队伍、候选人列表、通知里都要直接展示，登录后即可读。
     */
    @GetMapping("/avatar/{userId}")
    public ResponseEntity<?> avatar(@PathVariable Long userId,
                                    @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) {
        SysUser user = userMapper.selectById(userId);
        if (user == null || !StringUtils.hasText(user.getAvatarPath())) {
            throw BusinessException.notFound("该用户还没有上传头像");
        }
        return stream(user.getAvatarPath(), "avatar", imageMime(user.getAvatarPath()), false, rangeHeader,
                "private, no-cache");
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
    public ResponseEntity<?> preview(@PathVariable Long materialId,
                                     @RequestParam(defaultValue = "false") boolean download,
                                     @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) {
        Material material = materialMapper.selectById(materialId);
        if (material == null) {
            throw BusinessException.notFound("素材不存在");
        }
        assertReadable(material, SecurityUtils.currentUser());
        return stream(material.getFilePath(), material.getFileName(), material.getMimeType(), download, rangeHeader,
                "private, max-age=60");
    }

    @GetMapping("/material/{materialId}/version/{versionNo}")
    public ResponseEntity<?> version(@PathVariable Long materialId, @PathVariable Integer versionNo,
                                     @RequestParam(defaultValue = "true") boolean download,
                                     @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) {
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
        return stream(version.getFilePath(), version.getFileName(), version.getMimeType(), download, rangeHeader,
                "private, max-age=60");
    }

    /**
     * 视频封面：取首帧转 JPEG，抽不出来回 404，前端回退到图标。
     */
    @GetMapping("/material/{materialId}/thumbnail")
    public ResponseEntity<byte[]> thumbnail(@PathVariable Long materialId) {
        Material material = materialMapper.selectById(materialId);
        if (material == null) {
            throw BusinessException.notFound("素材不存在");
        }
        assertReadable(material, SecurityUtils.currentUser());
        byte[] jpeg = thumbnailService.cover(material);
        if (jpeg == null) {
            throw BusinessException.notFound("该素材暂时无法生成封面");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=86400")
                .body(jpeg);
    }

    private void assertReadable(Material material, AuthUser viewer) {
        if (material.getUploaderId().equals(viewer.id()) || viewer.canManage()
                || Material.STATUS_APPROVED.equals(material.getStatus())) {
            return;
        }
        throw BusinessException.forbidden("无权查看该素材文件");
    }

    /**
     * 支持 HTTP Range（分段请求）：浏览器拖动视频进度条时才会发 Range，服务端必须回 206 + Content-Range，
     * 否则 Chrome/Edge 会禁用进度条，只能从头顺序播放。
     */
    private ResponseEntity<?> stream(String relativePath, String fileName, String mimeType,
                                     boolean download, String rangeHeader, String cacheControl) {
        Path path = Path.of(fileStorageService.resolveAbsolutePath(relativePath));
        long length;
        try {
            length = Files.size(path);
        } catch (IOException ex) {
            throw BusinessException.notFound("文件不存在或无法读取：" + fileName);
        }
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
        HttpRange range = firstRange(rangeHeader, length);
        if (range != null) {
            long start = range.getRangeStart(length);
            long end = range.getRangeEnd(length);
            if (start >= length || end < start) {
                // 拖到片尾时浏览器会发 bytes=<文件长度>-，超出可读范围要回 416，否则 Content-Range 不合法
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                        .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                        .header(HttpHeaders.CONTENT_RANGE, "bytes */" + length)
                        .build();
            }
            long count = end - start + 1;
            return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                    .contentType(mediaType)
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .header(HttpHeaders.CACHE_CONTROL, cacheControl)
                    .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                    .header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + length)
                    .contentLength(count)
                    .body(new InputStreamResource(boundedStream(relativePath, start, count)));
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, cacheControl)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .contentLength(length)
                .body(new InputStreamResource(fileStorageService.open(relativePath)));
    }

    private InputStream boundedStream(String relativePath, long start, long count) {
        try {
            InputStream in = fileStorageService.open(relativePath);
            in.skipNBytes(start);
            return new BoundedInputStream(in, count);
        } catch (IOException ex) {
            throw new BusinessException("读取文件失败：" + ex.getMessage());
        }
    }

    /** 只允许读出指定字节数，配合 Content-Length 回分段响应 */
    private static final class BoundedInputStream extends InputStream {

        private final InputStream delegate;
        private long remaining;

        private BoundedInputStream(InputStream delegate, long remaining) {
            this.delegate = delegate;
            this.remaining = remaining;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int value = delegate.read();
            if (value >= 0) {
                remaining--;
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int wanted = (int) Math.min(length, remaining);
            int read = delegate.read(buffer, offset, wanted);
            if (read > 0) {
                remaining -= read;
            }
            return read;
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }

    private HttpRange firstRange(String rangeHeader, long length) {
        if (!StringUtils.hasText(rangeHeader) || length <= 0) {
            return null;
        }
        try {
            List<HttpRange> ranges = HttpRange.parseRanges(rangeHeader);
            return ranges.isEmpty() ? null : ranges.get(0);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
