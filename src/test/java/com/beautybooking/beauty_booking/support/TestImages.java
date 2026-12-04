
package com.beautybooking.beauty_booking.support;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public final class TestImages {

    private TestImages() {
    }

    public static byte[] png() {
        return render("png");
    }

    public static byte[] jpeg() {
        return render("jpg");
    }

    public static byte[] webp() {

        // Minimal RIFF/WEBP container. Java has no built-in WebP decoder,
        // so the application validates the container signature only.
        byte[] bytes = new byte[64];

        bytes[0] = 'R';
        bytes[1] = 'I';
        bytes[2] = 'F';
        bytes[3] = 'F';
        bytes[8] = 'W';
        bytes[9] = 'E';
        bytes[10] = 'B';
        bytes[11] = 'P';

        for (int i = 12; i < bytes.length; i++) {
            bytes[i] = (byte) i;
        }

        return bytes;
    }

    public static byte[] corruptedPng() {

        byte[] bytes = new byte[32];

        bytes[0] = (byte) 0x89;
        bytes[1] = 'P';
        bytes[2] = 'N';
        bytes[3] = 'G';
        bytes[4] = 0x0D;
        bytes[5] = 0x0A;
        bytes[6] = 0x1A;
        bytes[7] = 0x0A;

        for (int i = 8; i < bytes.length; i++) {
            bytes[i] = (byte) (i * 7);
        }

        return bytes;
    }

    public static byte[] oversizedPng() {

        byte[] bytes = new byte[5 * 1024 * 1024 + 1];
        byte[] header = png();
        System.arraycopy(header, 0, bytes, 0, header.length);
        return bytes;
    }

    private static byte[] render(String format) {

        try {
            BufferedImage image = new BufferedImage(
                    4,
                    4,
                    BufferedImage.TYPE_INT_RGB
            );

            Graphics2D graphics = image.createGraphics();
            graphics.setColor(Color.MAGENTA);
            graphics.fillRect(0, 0, 4, 4);
            graphics.dispose();

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(image, format, output);

            return output.toByteArray();

        } catch (IOException e) {
            throw new IllegalStateException("Could not build test image", e);
        }
    }
}
