package dev.tggamesyt.xaeroseedmap.terrain;

import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;

/** The picture that was chosen to be behind the world map. It covers the whole screen. */
public final class Background {
    /** What the texture was made for. */
    private record Picture(String path, int width, int height) {}

    private record Loaded(Picture picture, int[] colours) {}

    private static Picture picture;
    private static MapTexture texture;
    private static boolean loading;
    private static volatile Loaded loaded;

    private Background() {}

    /** The picture in the size of the screen, or null if there is none. To be called while the map is drawn. */
    public static MapTexture get(int width, int height) {
        String path = SeedConfig.get().background;
        if (texture != null && (path == null || !path.equals(picture.path))) {
            texture.close();
            texture = null;
        }
        if (path == null) {
            if (!loading) picture = null;
            return null;
        }
        Loaded result = loaded;
        if (result != null) {
            loaded = null;
            loading = false;
            if (result.colours != null && result.picture.path.equals(path)) {
                if (texture != null) texture.close();
                texture = new MapTexture(result.picture.width, result.picture.height);
                texture.upload(result.colours, 0, 0, result.picture.width, result.picture.height);
            }
        }
        Picture wanted = new Picture(path, width, height);
        if (!loading && !wanted.equals(picture)) {
            picture = wanted;
            loading = true;
            Thread thread = new Thread(() -> loaded = new Loaded(wanted, load(wanted)), "Seed Map Background");
            thread.setDaemon(true);
            thread.start();
        }
        return texture;
    }

    /** Whether it is a picture in a format that can be read. */
    public static boolean canRead(String path) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new File(path))) {
            return stream != null && ImageIO.getImageReaders(stream).hasNext();
        } catch (IOException e) {
            return false;
        }
    }

    private static int[] load(Picture picture) {
        try {
            BufferedImage image = ImageIO.read(new File(picture.path));
            if (image == null) throw new IOException("Not a picture");
            int width = picture.width, height = picture.height;
            // cut off what doesn't fit on the screen
            double scale = Math.max((double) width / image.getWidth(), (double) height / image.getHeight());
            // or it would skip pixels
            while (scale <= 0.5) {
                image = draw(image, image.getWidth() / 2, image.getHeight() / 2, image.getWidth() / 2, image.getHeight() / 2);
                scale = Math.max((double) width / image.getWidth(), (double) height / image.getHeight());
            }
            image = draw(image, width, height, (int) Math.ceil(image.getWidth() * scale), (int) Math.ceil(image.getHeight() * scale));
            return image.getRGB(0, 0, width, height, null, 0, width);
        } catch (Exception | OutOfMemoryError e) {
            XaeroSeedMap.LOGGER.error("Could not read the background {}", picture.path, e);
            return null;
        }
    }

    /** @return a picture of width x height pixels with the other one in its middle, at the size drawnWidth x drawnHeight */
    private static BufferedImage draw(BufferedImage image, int width, int height, int drawnWidth, int drawnHeight) {
        // without transparency, as the map takes that for darkness
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(image, (width - drawnWidth) / 2, (height - drawnHeight) / 2, drawnWidth, drawnHeight, null);
        graphics.dispose();
        return result;
    }
}
