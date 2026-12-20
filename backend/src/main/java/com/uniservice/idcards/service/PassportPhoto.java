package com.uniservice.idcards.service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Turns an uploaded photo into a passport-shaped JPEG: cropped from the centre to 3:4 and scaled to 360 x 480. Doing
 * this on upload checks the file really is an image, strips anything else it carried, and keeps cards small.
 */
public final class PassportPhoto {

    public static final int MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
    static final int WIDTH = 360;
    static final int HEIGHT = 480;
    static final int MIN_SIDE = 150;

    private PassportPhoto() {}

    public static byte[] normalise(byte[] upload) {
        if (upload == null || upload.length == 0) throw new IllegalArgumentException("Choose a photo to upload.");
        if (upload.length > MAX_UPLOAD_BYTES) throw new IllegalArgumentException("The photo must be 5 MB or smaller.");
        BufferedImage source;
        try {
            source = ImageIO.read(new ByteArrayInputStream(upload));
        } catch (IOException | RuntimeException e) {
            source = null;
        }
        if (source == null) throw new IllegalArgumentException("The photo must be a JPEG or PNG image.");
        if (source.getWidth() < MIN_SIDE || source.getHeight() < MIN_SIDE) {
            throw new IllegalArgumentException("The photo is too small; use one at least " + MIN_SIDE + " pixels on each side.");
        }

        int w = source.getWidth();
        int h = source.getHeight();
        int cropW = w;
        int cropH = (int) Math.round(w * 4.0 / 3.0);
        if (cropH > h) {
            cropH = h;
            cropW = (int) Math.round(h * 3.0 / 4.0);
        }
        int x = (w - cropW) / 2;
        // Faces sit in the upper part of most portraits, so a tall photo is cropped nearer the top.
        int y = Math.max(0, (h - cropH) / 4);

        BufferedImage out = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, WIDTH, HEIGHT);
            g.drawImage(source, 0, 0, WIDTH, HEIGHT, x, y, x + cropW, y + cropH, null);
        } finally {
            g.dispose();
        }
        return jpeg(out);
    }

    private static byte[] jpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.9f);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the photo", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
