package ru.multitool.twitchmc;

public final class Colors {

    public static int hsvToRgb(float hue, float saturation, float value) {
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

    public static int scale(int rgb, float factor) {
        int r = (int) Math.min(255, Math.max(0, ((rgb >> 16) & 0xFF) * factor));
        int g = (int) Math.min(255, Math.max(0, ((rgb >> 8) & 0xFF) * factor));
        int b = (int) Math.min(255, Math.max(0, (rgb & 0xFF) * factor));
        return (rgb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private Colors() {
    }
}
