package com.back.coffeeprod.global.media;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ImageTransformerTest {
    @Test void profileUsesCenterAndDropsJpegCommentMetadata() throws Exception {
        var original = new BufferedImage(120, 40, BufferedImage.TYPE_INT_RGB);
        var graphics = original.createGraphics();
        try {
            graphics.setColor(Color.RED);
            graphics.fillRect(0, 0, 40, 40);
            graphics.setColor(Color.GREEN);
            graphics.fillRect(40, 0, 40, 40);
            graphics.setColor(Color.BLUE);
            graphics.fillRect(80, 0, 40, 40);
        } finally {
            graphics.dispose();
        }
        var jpeg = new ByteArrayOutputStream();
        ImageIO.write(original, "jpeg", jpeg);
        var encoded = jpeg.toByteArray();
        var metadata = "temporary image comment".getBytes(StandardCharsets.US_ASCII);
        var withComment = new ByteArrayOutputStream();
        withComment.write(encoded, 0, 2);
        withComment.write(new byte[]{(byte) 0xff, (byte) 0xfe, 0, (byte) (metadata.length + 2)});
        withComment.write(metadata);
        withComment.write(encoded, 2, encoded.length - 2);

        var result = new ImageTransformer().toJpeg(
                new MockMultipartFile("file", "sample", "application/octet-stream", withComment.toByteArray()), ImageKind.PROFILE);
        assertFalse(new String(result, StandardCharsets.ISO_8859_1).contains("temporary image comment"));
        var decoded = ImageIO.read(new ByteArrayInputStream(result));
        assertEquals(512, decoded.getWidth());
        assertEquals(512, decoded.getHeight());
        for (int x : new int[]{48, 256, 464}) {
            var pixel = new Color(decoded.getRGB(x, 256));
            assertTrue(pixel.getGreen() >= 240 && pixel.getRed() <= 20 && pixel.getBlue() <= 20);
        }
    }
}
