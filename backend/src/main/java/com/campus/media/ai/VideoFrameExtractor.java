package com.campus.media.ai;

import org.jcodec.api.FrameGrab;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.Picture;
import org.jcodec.scale.AWTUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 视频抽帧：用 JCodec 纯 Java 解码，按时间比例取几帧缩图交给视觉模型。
 * 容器里不需要 ffmpeg，镜像不会因此变大；解不了的编码（HEVC/AV1/ProRes 等）返回空列表，由调用方回退。
 */
@Component
public class VideoFrameExtractor {

    private static final Logger log = LoggerFactory.getLogger(VideoFrameExtractor.class);
    private static final int MAX_WIDTH = 1024;
    private static final float JPEG_QUALITY = 0.85f;
    /** 取帧位置（占视频总时长的比例），避开首尾的黑场与片尾字幕 */
    private static final double[] POSITIONS = {0.15, 0.45, 0.75};

    public List<byte[]> extract(Path file, int maxFrames) {
        List<byte[]> frames = new ArrayList<>();
        SeekableByteChannel channel = null;
        try {
            channel = NIOUtils.readableChannel(file.toFile());
            FrameGrab grab = FrameGrab.createFrameGrab(channel);
            double duration = durationSeconds(grab);
            int wanted = Math.min(Math.max(maxFrames, 1), POSITIONS.length);
            for (int i = 0; i < wanted; i++) {
                Picture picture;
                try {
                    grab.seekToSecondPrecise(duration * POSITIONS[i]);
                    picture = grab.getNativeFrame();
                } catch (Exception ex) {
                    log.warn("视频抽帧在第 {} 帧失败：{}", i + 1, ex.getMessage());
                    continue;
                }
                if (picture == null) {
                    continue;
                }
                byte[] jpeg = toJpeg(picture);
                if (jpeg != null) {
                    frames.add(jpeg);
                }
            }
        } catch (Exception ex) {
            log.warn("视频抽帧失败（{}）：{}", file.getFileName(), ex.getMessage());
        } finally {
            NIOUtils.closeQuietly(channel);
        }
        return frames;
    }

    private double durationSeconds(FrameGrab grab) {
        try {
            double duration = grab.getVideoTrack().getMeta().getTotalDuration();
            if (duration > 0.1) {
                return duration;
            }
        } catch (Exception ex) {
            log.debug("读取视频时长失败：{}", ex.getMessage());
        }
        return 6.0;
    }

    private byte[] toJpeg(Picture picture) {
        try {
            BufferedImage image = AWTUtil.toBufferedImage(picture);
            BufferedImage scaled = image;
            if (image.getWidth() > MAX_WIDTH) {
                int height = Math.max(1, image.getHeight() * MAX_WIDTH / image.getWidth());
                scaled = new BufferedImage(MAX_WIDTH, height, BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = scaled.createGraphics();
                graphics.drawImage(image, 0, 0, MAX_WIDTH, height, null);
                graphics.dispose();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(scaled, "jpg", out);
            return out.toByteArray();
        } catch (Exception ex) {
            log.warn("视频帧转 JPEG 失败：{}", ex.getMessage());
            return null;
        }
    }
}
