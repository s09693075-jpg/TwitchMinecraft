package ru.multitool.twitchmc;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ChatBackground {

    private static final Identifier IMAGE_ID = Identifier.fromNamespaceAndPath(TwitchMcClient.MOD_ID, "custom_background");

    private static AbstractTexture imageTexture;
    private static String loadedKey = "";

    public static void render(GuiGraphicsExtractor gfx, ModConfig config, int x, int y, int width, int height, long now) {
        if (!config.showBackground || config.backgroundOpacity <= 0.0D || width <= 0 || height <= 0) {
            return;
        }

        String style = config.backgroundStyle;
        if ("none".equals(style)) {
            return;
        }

        int alpha = (int) Math.round(config.backgroundOpacity * 255.0D);
        if ("pulse".equals(config.backgroundAnimation)) {
            alpha = (int) Math.round(alpha * (0.62D + 0.38D * Math.sin(now / 420.0D)));
            alpha = Math.max(0, Math.min(255, alpha));
        }

        switch (style) {
            case "color" -> gfx.fill(x, y, x + width, y + height, withAlpha(config.backgroundRgb(), alpha));
            case "twitch" -> gradient(gfx, config, x, y, width, height, alpha, 0x9146FF, 0x1B0730, now);
            case "dark" -> gfx.fill(x, y, x + width, y + height, withAlpha(0x0B0B10, alpha));
            case "grid" -> grid(gfx, config, x, y, width, height, alpha, now);
            case "scanlines" -> scanlines(gfx, config, x, y, width, height, alpha, now);
            case "image" -> image(gfx, config, x, y, width, height, alpha);
            default -> gfx.fill(x, y, x + width, y + height, withAlpha(0x0B0B10, alpha));
        }
    }

    public static void invalidate() {
        loadedKey = "";
    }

    private static void gradient(GuiGraphicsExtractor gfx, ModConfig config, int x, int y, int width, int height,
                                 int alpha, int top, int bottom, long now) {
        int colorTop = top;
        int colorBottom = bottom;
        if ("flow".equals(config.backgroundAnimation)) {
            float phase = (now % 8000L) / 8000.0F;
            colorTop = shiftHue(top, phase);
            colorBottom = shiftHue(bottom, phase * 0.6F + 0.25F);
        }
        gfx.fillGradient(x, y, x + width, y + height, withAlpha(colorTop, alpha), withAlpha(colorBottom, alpha));
    }

    private static void grid(GuiGraphicsExtractor gfx, ModConfig config, int x, int y, int width, int height,
                             int alpha, long now) {
        gfx.fill(x, y, x + width, y + height, withAlpha(0x0A0E14, alpha));

        int lineAlpha = Math.max(10, alpha / 3);
        int lineColor = withAlpha(0x58E8FF, lineAlpha);
        int step = 16;
        int offset = "scroll".equals(config.backgroundAnimation) ? (int) ((now / 40L) % step) : 0;

        for (int gx = x + offset; gx < x + width; gx += step) {
            gfx.fill(gx, y, Math.min(gx + 1, x + width), y + height, lineColor);
        }
        for (int gy = y + offset; gy < y + height; gy += step) {
            gfx.fill(x, gy, x + width, Math.min(gy + 1, y + height), lineColor);
        }
    }

    private static void scanlines(GuiGraphicsExtractor gfx, ModConfig config, int x, int y, int width, int height,
                                  int alpha, long now) {
        gfx.fill(x, y, x + width, y + height, withAlpha(0x06070C, alpha));

        int lineAlpha = Math.max(8, alpha / 2);
        int lineColor = withAlpha(0x9B59B6, lineAlpha);
        int step = 3;
        int offset = "scroll".equals(config.backgroundAnimation) ? (int) ((now / 50L) % step) : 0;

        for (int gy = y + offset; gy < y + height; gy += step) {
            gfx.fill(x, gy, x + width, Math.min(gy + 1, y + height), lineColor);
        }
    }

    private static void image(GuiGraphicsExtractor gfx, ModConfig config, int x, int y, int width, int height, int alpha) {
        AbstractTexture texture = textureFor(config.backgroundImage);
        if (texture == null) {
            gfx.fill(x, y, x + width, y + height, withAlpha(0x14141C, Math.max(alpha, 60)));
            return;
        }
        GpuTextureView view = texture.getTextureView();
        GpuSampler sampler = texture.getSampler();
        if (view == null || sampler == null) {
            return;
        }
        gfx.blit(view, sampler, x, y, width, height, 0.0F, 0.0F, 1.0F, 1.0F);

        int dim = (int) Math.round((1.0D - config.backgroundOpacity) * 210.0D);
        if (dim > 1) {
            gfx.fill(x, y, x + width, y + height, dim << 24);
        }
    }

    private static AbstractTexture textureFor(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return null;
        }
        Path path = ModConfig.backgroundsDir().resolve(fileName.trim());
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try {
            String key = path.toAbsolutePath() + "|" + Files.size(path) + "|" + Files.getLastModifiedTime(path).toMillis();
            if (key.equals(loadedKey) && imageTexture != null) {
                return imageTexture;
            }
            NativeImage pixels;
            try (InputStream stream = Files.newInputStream(path)) {
                pixels = NativeImage.read(stream);
            }
            DynamicTexture texture = new DynamicTexture(() -> "twitchmc bg " + fileName, pixels);
            Minecraft.getInstance().getTextureManager().register(IMAGE_ID, texture);
            imageTexture = texture;
            loadedKey = key;
            return texture;
        } catch (Exception e) {
            TwitchMcClient.LOGGER.warn("Не удалось загрузить фон {}", path, e);
            loadedKey = "";
            imageTexture = null;
            return null;
        }
    }

    private static int withAlpha(int rgb, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF);
    }

    private static int shiftHue(int rgb, float delta) {
        float[] hsv = rgbToHsv(rgb);
        hsv[0] = (hsv[0] + delta) % 1.0F;
        return hsvToRgb(hsv[0], hsv[1], hsv[2]);
    }

    private static float[] rgbToHsv(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;

        float hue = 0.0F;
        if (delta > 0.00001F) {
            if (max == r) {
                hue = ((g - b) / delta) % 6.0F;
            } else if (max == g) {
                hue = (b - r) / delta + 2.0F;
            } else {
                hue = (r - g) / delta + 4.0F;
            }
            hue /= 6.0F;
            if (hue < 0) {
                hue += 1.0F;
            }
        }
        float saturation = max <= 0.00001F ? 0.0F : delta / max;
        return new float[]{hue, saturation, max};
    }

    private static int hsvToRgb(float hue, float saturation, float value) {
        float h = ((hue % 1.0F) + 1.0F) % 1.0F * 6.0F;
        int sector = (int) Math.floor(h);
        float fraction = h - sector;
        float p = value * (1.0F - saturation);
        float q = value * (1.0F - saturation * fraction);
        float t = value * (1.0F - saturation * (1.0F - fraction));

        float r;
        float g;
        float b;
        switch (sector % 6) {
            case 0 -> {
                r = value;
                g = t;
                b = p;
            }
            case 1 -> {
                r = q;
                g = value;
                b = p;
            }
            case 2 -> {
                r = p;
                g = value;
                b = t;
            }
            case 3 -> {
                r = p;
                g = q;
                b = value;
            }
            case 4 -> {
                r = t;
                g = p;
                b = value;
            }
            default -> {
                r = value;
                g = p;
                b = q;
            }
        }
        return ((int) (r * 255.0F) << 16) | ((int) (g * 255.0F) << 8) | (int) (b * 255.0F);
    }

    private ChatBackground() {
    }
}
