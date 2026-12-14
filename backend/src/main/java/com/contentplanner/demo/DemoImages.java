package com.contentplanner.demo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/** Draws simple illustrated cards (gradient, leaves, a caption) so the demo needs no stock photos. */
final class DemoImages {

    private DemoImages() {
    }

    static byte[] card(String headline, Color from, Color to, int seed) {
        int size = 1080;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, from, size, size, to));
        g.fillRect(0, 0, size, size);

        // A pot and a few leaves.
        java.util.Random r = new java.util.Random(seed);
        g.setColor(new Color(255, 255, 255, 40));
        g.fill(new Ellipse2D.Double(-200 + r.nextInt(200), -220 + r.nextInt(120), 700, 700));
        int cx = 540;
        int base = 760;
        for (int i = 0; i < 7; i++) {
            double angle = Math.toRadians(-75 + i * 25 + r.nextInt(10));
            Path2D leaf = new Path2D.Double();
            leaf.moveTo(0, 0);
            leaf.curveTo(-70, -120, -40, -260, 0, -320 - r.nextInt(60));
            leaf.curveTo(40, -260, 70, -120, 0, 0);
            AffineTransform t = new AffineTransform();
            t.translate(cx, base);
            t.rotate(angle);
            g.setColor(new Color(20 + i * 8, 110 + i * 10, 60 + i * 6));
            g.fill(t.createTransformedShape(leaf));
            g.setColor(new Color(255, 255, 255, 70));
            g.setStroke(new BasicStroke(4));
            g.draw(t.createTransformedShape(new java.awt.geom.Line2D.Double(0, -10, 0, -280)));
        }
        g.setColor(new Color(196, 107, 63));
        Path2D pot = new Path2D.Double();
        pot.moveTo(cx - 150, base - 10);
        pot.lineTo(cx + 150, base - 10);
        pot.lineTo(cx + 115, base + 210);
        pot.lineTo(cx - 115, base + 210);
        pot.closePath();
        g.fill(pot);
        g.setColor(new Color(170, 88, 50));
        g.fillRect(cx - 165, base - 30, 330, 50);

        // Headline on a soft band.
        g.setColor(new Color(255, 255, 255, 225));
        g.fillRoundRect(60, 60, size - 120, 170, 36, 36);
        g.setColor(new Color(23, 32, 42));
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, 64);
        g.setFont(font);
        while (g.getFontMetrics().stringWidth(headline) > size - 200 && font.getSize() > 32) {
            font = font.deriveFont((float) font.getSize() - 4);
            g.setFont(font);
        }
        int w = g.getFontMetrics().stringWidth(headline);
        g.drawString(headline, (size - w) / 2, 60 + 85 + font.getSize() / 3);
        g.dispose();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
