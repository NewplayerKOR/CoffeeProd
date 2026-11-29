package com.back.coffeeprod.global.media;

import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

@Component
public class ImageTransformer {
    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    private static final int MAX_INPUT_EDGE = 4096;
    private static final int PROFILE_EDGE = 512;
    private static final int REVIEW_EDGE = 1280;

    public byte[] toJpeg(MultipartFile file, ImageKind kind) {
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new CustomException(ErrorCode.IMAGE_TOO_LARGE);
        }
        try (var input = file.getInputStream(); var stream = new MemoryCacheImageInputStream(input)) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw invalid();
            }
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!format.equalsIgnoreCase("JPEG") && !format.equalsIgnoreCase("PNG")) {
                    throw invalid();
                }
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > MAX_INPUT_EDGE || height > MAX_INPUT_EDGE) {
                    throw invalid();
                }
                BufferedImage decoded = reader.read(0);
                var source = kind == ImageKind.PROFILE ? square(decoded) : decoded;
                return encode(source, kind);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException e) {
            throw invalid();
        }
    }

    private BufferedImage square(BufferedImage image) {
        int edge = Math.min(image.getWidth(), image.getHeight());
        return image.getSubimage((image.getWidth() - edge) / 2, (image.getHeight() - edge) / 2, edge, edge);
    }

    private byte[] encode(BufferedImage source, ImageKind kind) throws IOException {
        double scale = kind == ImageKind.PROFILE
                ? (double) PROFILE_EDGE / source.getWidth()
                : Math.min(1.0, (double) REVIEW_EDGE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        var target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = target.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        var output = new ByteArrayOutputStream();
        if (!ImageIO.write(target, "JPEG", output)) {
            throw new IllegalStateException("JPEG 인코더를 사용할 수 없습니다.");
        }
        return output.toByteArray();
    }

    private CustomException invalid() {
        return new CustomException(ErrorCode.IMAGE_INVALID);
    }
}
