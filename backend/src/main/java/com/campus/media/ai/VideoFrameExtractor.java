package com.campus.media.ai;

import com.campus.media.config.AppProperties;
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
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 视频抽帧：先走 JCodec 纯 Java 解码（快、无外部依赖），
 * 遇到 JCodec 不支持的编码（H.265/HEVC、AV1、ProRes、部分 WebM）再回退到 ffmpeg 命令行。
 * 两条路都不通时返回空列表，调用方按文件名与说明用本地规则推断标签，主流程不受影响。
 */
@Component
public class VideoFrameExtractor {

    private static final Logger log = LoggerFactory.getLogger(VideoFrameExtractor.class);
    private static final int MAX_WIDTH = 1024;
    private static final float JPEG_QUALITY = 0.85f;
    /** 取帧位置（占视频总时长的比例），避开首尾的黑场与片尾字幕 */
    private static final double[] POSITIONS = {0.15, 0.45, 0.75};
    private static final double DEFAULT_DURATION = 6.0;
    private static final int FRAME_TIMEOUT_SECONDS = 25;

    private final String ffmpeg;
    private final String ffprobe;
    /** ffmpeg 是否可用，探一次就记住，避免每个视频都白跑一次进程 */
    private volatile Boolean ffmpegAvailable;

    public VideoFrameExtractor(AppProperties properties) {
        AppProperties.Ai.Video video = properties.getAi().getVideo();
        this.ffmpeg = video == null ? "ffmpeg" : video.getFfmpeg();
        this.ffprobe = video == null ? "ffprobe" : video.getFfprobe();
    }

    public List<byte[]> extract(Path file, int maxFrames) {
        List<byte[]> frames = extractWithJCodec(file, maxFrames);
        if (!frames.isEmpty()) {
            return frames;
        }
        frames = extractWithFfmpeg(file, maxFrames);
        if (!frames.isEmpty()) {
            log.info("视频抽帧由 ffmpeg 完成（{} 帧）：{}", frames.size(), file.getFileName());
        }
        return frames;
    }

    /**
     * 取首帧当封面：JCodec 先试，解不了再走 ffmpeg；都不行返回 null，前端回退到图标。
     */
    public byte[] firstFrame(Path file) {
        SeekableByteChannel channel = null;
        try {
            channel = NIOUtils.readableChannel(file.toFile());
            Picture picture = FrameGrab.createFrameGrab(channel).getNativeFrame();
            if (picture != null) {
                byte[] jpeg = toJpeg(picture);
                if (jpeg != null) {
                    return jpeg;
                }
            }
        } catch (Exception ex) {
            log.debug("JCodec 取首帧失败（{}）：{}", file.getFileName(), ex.getMessage());
        } finally {
            NIOUtils.closeQuietly(channel);
        }
        if (!ffmpegAvailable()) {
            return null;
        }
        return grabFrameWithFfmpeg(file, 0);
    }

    private List<byte[]> extractWithJCodec(Path file, int maxFrames) {
        List<byte[]> frames = new ArrayList<>();
        SeekableByteChannel channel = null;
        try {
            channel = NIOUtils.readableChannel(file.toFile());
            FrameGrab grab = FrameGrab.createFrameGrab(channel);
            double duration = durationSeconds(grab);
            int wanted = wantedFrames(maxFrames);
            for (int i = 0; i < wanted; i++) {
                Picture picture;
                try {
                    grab.seekToSecondPrecise(duration * POSITIONS[i]);
                    picture = grab.getNativeFrame();
                } catch (Exception ex) {
                    log.debug("JCodec 抽帧在第 {} 帧失败：{}", i + 1, ex.getMessage());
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
            // H.265/AV1 等编码会走到这里（典型报错 "Not a video track"），交给 ffmpeg 兜底
            log.info("JCodec 无法解码（{}）：{}，改用 ffmpeg 尝试", file.getFileName(), ex.getMessage());
        } finally {
            NIOUtils.closeQuietly(channel);
        }
        return frames;
    }

    private List<byte[]> extractWithFfmpeg(Path file, int maxFrames) {
        if (!ffmpegAvailable()) {
            log.warn("JCodec 抽帧失败且容器/宿主机没有可用的 ffmpeg，只能按文件名与说明推断标签：{}",
                    file.getFileName());
            return List.of();
        }
        double duration = probeDuration(file);
        int wanted = wantedFrames(maxFrames);
        List<byte[]> frames = new ArrayList<>();
        for (int i = 0; i < wanted; i++) {
            byte[] jpeg = grabFrameWithFfmpeg(file, duration * POSITIONS[i]);
            if (jpeg != null) {
                frames.add(jpeg);
            }
        }
        return frames;
    }

    private byte[] grabFrameWithFfmpeg(Path file, double second) {
        List<String> command = List.of(ffmpeg, "-nostdin", "-v", "error",
                "-ss", String.format(Locale.ROOT, "%.3f", second),
                "-i", file.toString(),
                "-frames:v", "1", "-q:v", "3",
                "-f", "image2pipe", "-vcodec", "mjpeg", "pipe:1");
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            byte[] jpeg = process.getInputStream().readAllBytes();
            if (!process.waitFor(FRAME_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                log.warn("ffmpeg 抽帧超时（第 {} 秒）", Math.round(second));
                return null;
            }
            if (process.exitValue() != 0 || jpeg.length == 0) {
                return null;
            }
            return downscale(jpeg);
        } catch (Exception ex) {
            log.warn("ffmpeg 抽帧失败（第 {} 秒）：{}", Math.round(second), ex.getMessage());
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /** 用 ffmpeg 自带的 ffprobe 取时长；拿不到就按默认值取帧，不影响可用性 */
    private double probeDuration(Path file) {
        Process process = null;
        try {
            process = new ProcessBuilder(ffprobe, "-v", "error", "-show_entries", "format=duration",
                    "-of", "default=nw=1:nk=1", file.toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            String output = new String(process.getInputStream().readAllBytes()).trim();
            if (process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0 && !output.isBlank()) {
                double duration = Double.parseDouble(output);
                if (duration > 0.1) {
                    return duration;
                }
            }
        } catch (Exception ex) {
            log.debug("ffprobe 读取时长失败：{}", ex.getMessage());
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
        return DEFAULT_DURATION;
    }

    private boolean ffmpegAvailable() {
        if (ffmpegAvailable != null) {
            return ffmpegAvailable;
        }
        try {
            Process process = new ProcessBuilder(ffmpeg, "-version")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            ffmpegAvailable = process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (Exception ex) {
            log.info("未找到 ffmpeg（{}），视频抽帧只支持 JCodec 能解的编码", ffmpeg);
            ffmpegAvailable = false;
        }
        return ffmpegAvailable;
    }

    private int wantedFrames(int maxFrames) {
        return Math.min(Math.max(maxFrames, 1), POSITIONS.length);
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
        return DEFAULT_DURATION;
    }

    private byte[] toJpeg(Picture picture) {
        try {
            return toJpeg(AWTUtil.toBufferedImage(picture));
        } catch (Exception ex) {
            log.warn("视频帧转 JPEG 失败：{}", ex.getMessage());
            return null;
        }
    }

    /** ffmpeg 直出的帧按原始分辨率取，这里统一缩到视觉模型友好的宽度 */
    private byte[] downscale(byte[] jpeg) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(jpeg));
            return image == null ? jpeg : toJpeg(image);
        } catch (IOException ex) {
            log.debug("ffmpeg 帧重新编码失败，直接用原始帧：{}", ex.getMessage());
            return jpeg;
        }
    }

    private byte[] toJpeg(BufferedImage image) throws IOException {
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
    }
}
