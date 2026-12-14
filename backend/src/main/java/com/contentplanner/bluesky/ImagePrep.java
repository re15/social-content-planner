package com.contentplanner.bluesky;

import com.contentplanner.common.BadRequestException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Bluesky rejects image blobs over ~976 KB. Large images are scaled to at most 2000 px on the long
 * side and re-encoded as JPEG, lowering quality step by step until they fit.
 */
public final class ImagePrep {

    public static final int MAX_BYTES = 976_000;
    static final int MAX_SIDE = 2000;

    public record Prepared(byte[] bytes, String contentType, int width, int height) {
    }

    private ImagePrep() {
    }

    public static Prepared forBluesky(byte[] original, String contentType) {
        BufferedImage image = read(original);
        if (original.length <= MAX_BYTES && image != null && !"image/gif".equals(contentType)) {
            return new Prepared(original, contentType, image.getWidth(), image.getHeight());
        }
        if (image == null) {
            if (original.length <= MAX_BYTES) {
                return new Prepared(original, contentType, 0, 0); // e.g. WebP: Bluesky accepts it as-is
            }
            throw new BadRequestException("This image is too large for Bluesky (max ~1 MB) and can't be "
                    + "resized automatically. Upload it as JPEG or PNG.");
        }
        BufferedImage scaled = flattenAndScale(image);
        for (float quality = 0.88f; quality >= 0.45f; quality -= 0.08f) {
            byte[] jpeg = jpeg(scaled, quality);
            if (jpeg.length <= MAX_BYTES) {
                return new Prepared(jpeg, "image/jpeg", scaled.getWidth(), scaled.getHeight());
            }
        }
        BufferedImage smaller = scale(scaled, 0.6);
        byte[] jpeg = jpeg(smaller, 0.7f);
        if (jpeg.length > MAX_BYTES) {
            throw new BadRequestException("This image couldn't be made small enough for Bluesky");
        }
        return new Prepared(jpeg, "image/jpeg", smaller.getWidth(), smaller.getHeight());
    }

    private static BufferedImage read(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** JPEG has no transparency: draw onto white, and cap the long side. */
    private static BufferedImage flattenAndScale(BufferedImage src) {
        double factor = Math.min(1.0, (double) MAX_SIDE / Math.max(src.getWidth(), src.getHeight()));
        return scale(src, factor);
    }

    private static BufferedImage scale(BufferedImage src, double factor) {
        int w = Math.max(1, (int) Math.round(src.getWidth() * factor));
        int h = Math.max(1, (int) Math.round(src.getHeight() * factor));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private static byte[] jpeg(BufferedImage image, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
