package com.campus.media.service;

import com.campus.media.ai.VideoFrameExtractor;
import com.campus.media.domain.Material;
import com.campus.media.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 视频封面：抽首帧转 JPEG，落盘缓存在上传目录的 .thumbnails 下，
 * 缓存名带版本号，素材重新提交换了文件后自动失效。
 * 抽不出来就返回 null，前端回退到图标，不影响素材浏览。
 */
@Service
public class MaterialThumbnailService {

    private static final Logger log = LoggerFactory.getLogger(MaterialThumbnailService.class);
    private static final String CACHE_DIR = ".thumbnails";

    private final VideoFrameExtractor videoFrameExtractor;
    private final FileStorageService fileStorageService;

    public MaterialThumbnailService(VideoFrameExtractor videoFrameExtractor,
                                    FileStorageService fileStorageService) {
        this.videoFrameExtractor = videoFrameExtractor;
        this.fileStorageService = fileStorageService;
    }

    public byte[] cover(Material material) {
        if (material == null || !Material.TYPE_VIDEO.equals(material.getFileType())) {
            return null;
        }
        Path cache = Path.of(fileStorageService.resolveAbsolutePath(
                CACHE_DIR + "/" + material.getId() + "-v" + material.getCurrentVersion() + ".jpg"));
        try {
            if (Files.isReadable(cache)) {
                return Files.readAllBytes(cache);
            }
        } catch (IOException ex) {
            log.debug("读取封面缓存失败：{}", ex.getMessage());
        }
        Path source = Path.of(fileStorageService.resolveAbsolutePath(material.getFilePath()));
        if (!Files.isReadable(source)) {
            return null;
        }
        byte[] jpeg = videoFrameExtractor.firstFrame(source);
        if (jpeg == null) {
            return null;
        }
        try {
            Files.createDirectories(cache.getParent());
            Files.write(cache, jpeg);
        } catch (IOException ex) {
            log.warn("封面缓存写入失败（下次会重新抽取）：{}", ex.getMessage());
        }
        return jpeg;
    }
}
