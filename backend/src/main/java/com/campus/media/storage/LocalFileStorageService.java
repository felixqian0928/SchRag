package com.campus.media.storage;

import com.campus.media.common.BusinessException;
import com.campus.media.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class LocalFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);

    private static final Set<String> IMAGE_EXT = Set.of("jpg", "jpeg", "png", "gif", "bmp", "webp");
    private static final Set<String> VIDEO_EXT = Set.of("mp4", "mov", "avi", "mkv", "webm");
    private static final Set<String> DOC_EXT = Set.of("pdf", "doc", "docx", "txt", "md", "ppt", "pptx", "xls", "xlsx", "csv");

    private static final Map<String, String> MIME_HINTS = Map.ofEntries(
            Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"), Map.entry("png", "image/png"),
            Map.entry("gif", "image/gif"), Map.entry("bmp", "image/bmp"), Map.entry("webp", "image/webp"),
            Map.entry("mp4", "video/mp4"), Map.entry("mov", "video/quicktime"), Map.entry("avi", "video/x-msvideo"),
            Map.entry("mkv", "video/x-matroska"), Map.entry("webm", "video/webm"),
            Map.entry("pdf", "application/pdf"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("txt", "text/plain"), Map.entry("md", "text/markdown"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("csv", "text/csv"));

    private final Path root;

    public LocalFileStorageService(AppProperties properties) {
        this.root = Paths.get(properties.getStorage().getRoot()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建素材存储目录：" + root, ex);
        }
        log.info("素材存储目录：{}", root);
    }

    @Override
    public StoredFile store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择要上传的文件");
        }
        String originalName = StringUtils.cleanPath(
                StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "unnamed");
        if (originalName.contains("..")) {
            throw new BusinessException("文件名不合法");
        }
        String ext = extensionOf(originalName);
        String fileType = resolveFileType(ext);
        String dateDir = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy/MM"));
        String relativePath = dateDir + "/" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw new BusinessException("非法的存储路径");
        }
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new BusinessException(500, "文件保存失败：" + ex.getMessage());
        }
        String contentType = StringUtils.hasText(file.getContentType())
                ? file.getContentType()
                : MIME_HINTS.getOrDefault(ext, "application/octet-stream");
        return new StoredFile(relativePath, originalName, file.getSize(), contentType, fileType);
    }

    @Override
    public InputStream open(String relativePath) {
        try {
            return Files.newInputStream(resolve(relativePath));
        } catch (IOException ex) {
            throw BusinessException.notFound("文件不存在或已被清理");
        }
    }

    @Override
    public void delete(String relativePath) {
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (IOException ex) {
            log.warn("删除文件失败：{}", relativePath, ex);
        }
    }

    @Override
    public String resolveAbsolutePath(String relativePath) {
        return resolve(relativePath).toString();
    }

    private Path resolve(String relativePath) {
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw new BusinessException("非法的文件路径");
        }
        return target;
    }

    private String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            throw new BusinessException("文件缺少扩展名，无法识别类型");
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!IMAGE_EXT.contains(ext) && !VIDEO_EXT.contains(ext) && !DOC_EXT.contains(ext)) {
            throw new BusinessException("不支持的素材格式：" + ext);
        }
        return ext;
    }

    private String resolveFileType(String ext) {
        if (IMAGE_EXT.contains(ext)) {
            return "IMAGE";
        }
        if (VIDEO_EXT.contains(ext)) {
            return "VIDEO";
        }
        if (DOC_EXT.contains(ext)) {
            return "DOC";
        }
        throw new BusinessException("不支持的素材格式：" + ext);
    }
}
