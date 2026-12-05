package ru.multitool.twitchmc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class ModConfig {

    public static final String[] STYLES = {"none", "color", "twitch", "dark", "grid", "scanlines", "image"};
    public static final String[] STYLE_LABELS = {"выключен", "сплошной цвет", "Twitch-градиент",
            "тёмный", "сетка", "сканлайны", "своя картинка"};
    public static final String[] BACKGROUND_ANIMATIONS = {"none", "pulse", "flow", "scroll"};
    public static final String[] BACKGROUND_ANIMATION_LABELS = {"нет", "пульсация", "переливы", "прокрутка"};
    public static final String[] TEXT_ANIMATIONS = {"none", "rainbow", "wave"};
    public static final String[] TEXT_ANIMATION_LABELS = {"нет", "радуга", "волна"};

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ModConfig instance;

    public String channel = "";
    public boolean enabled = true;

    public double xPercent = 1.0D;
    public double yPercent = 15.0D;
    public double widthPercent = 22.0D;
    public int maxLines = 12;
    public double scale = 1.0D;

    public String backgroundStyle = "twitch";
    public String backgroundImage = "";
    public String backgroundAnimation = "none";
    public String textAnimation = "none";
    public String backgroundColor = "#12081F";
    public boolean showBackground = true;
    public double backgroundOpacity = 0.45D;
    public String textColor = "#FFFFFF";
    public boolean shadow = true;

    public int hideAfterSeconds = 60;
    public int liveCheckSeconds = 30;

    public static ModConfig get() {
        if (instance == null) {
            instance = load();
        }
        return instance;
    }

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("twitchmc.json");
    }

    public static Path backgroundsDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("twitchmc").resolve("backgrounds");
    }

    private static final String[] IMAGE_EXTENSIONS = {".png", ".jpg", ".jpeg"};

    public static boolean isImage(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String extension : IMAGE_EXTENSIONS) {
            if (name.endsWith(extension)) {
                return true;
            }
        }
        return false;
    }

    public static List<Path> backgroundFiles() {
        List<Path> files = new ArrayList<>();
        Path dir = backgroundsDir();
        try {
            Files.createDirectories(dir);
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                for (Path entry : stream) {
                    if (Files.isRegularFile(entry) && isImage(entry)) {
                        files.add(entry);
                    }
                }
            }
        } catch (IOException e) {
            TwitchMcClient.LOGGER.warn("Не удалось прочитать папку фонов {}", dir, e);
        }
        files.sort(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)));
        return files;
    }

    public static String importBackground(Path source) throws IOException {
        Path dir = backgroundsDir();
        Files.createDirectories(dir);
        String name = sanitizeFileName(source.getFileName().toString());
        Path target = dir.resolve(name);
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        return name;
    }

    private static String sanitizeFileName(String name) {
        String clean = name.replaceAll("[^\\p{L}\\p{N}._-]", "_");
        if (clean.isEmpty()) {
            clean = "background.png";
        }
        return clean;
    }

    private static ModConfig load() {
        Path file = path();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                ModConfig loaded = GSON.fromJson(reader, ModConfig.class);
                if (loaded != null) {
                    loaded.normalize();
                    return loaded;
                }
            } catch (IOException | RuntimeException e) {
                TwitchMcClient.LOGGER.warn("Не удалось прочитать конфиг", e);
            }
        }
        ModConfig created = new ModConfig();
        created.save();
        return created;
    }

    public void save() {
        normalize();
        Path file = path();
        try {
            Files.createDirectories(file.getParent());
            Files.createDirectories(backgroundsDir());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            TwitchMcClient.LOGGER.warn("Не удалось сохранить конфиг", e);
        }
    }

    public void normalize() {
        if (channel == null) {
            channel = "";
        }
        if (backgroundImage == null) {
            backgroundImage = "";
        }
        xPercent = clamp(xPercent, 0.0D, 95.0D);
        yPercent = clamp(yPercent, 0.0D, 95.0D);
        widthPercent = clamp(widthPercent, 8.0D, 80.0D);
        maxLines = Math.max(1, Math.min(40, maxLines));
        scale = clamp(scale, 0.5D, 2.5D);
        backgroundOpacity = clamp(backgroundOpacity, 0.0D, 1.0D);
        hideAfterSeconds = Math.max(0, Math.min(600, hideAfterSeconds));
        liveCheckSeconds = Math.max(5, Math.min(600, liveCheckSeconds));
        if (textColor == null || !textColor.matches("#[0-9a-fA-F]{6}")) {
            textColor = "#FFFFFF";
        }
        if (backgroundColor == null || !backgroundColor.matches("#[0-9a-fA-F]{6}")) {
            backgroundColor = "#12081F";
        }
        backgroundStyle = ensure(backgroundStyle, STYLES, "twitch");
        backgroundAnimation = ensure(backgroundAnimation, BACKGROUND_ANIMATIONS, "none");
        textAnimation = ensure(textAnimation, TEXT_ANIMATIONS, "none");
    }

    public String normalizedChannel() {
        String value = channel == null ? "" : channel.trim();
        if (value.isEmpty()) {
            return "";
        }
        int cut = value.indexOf('?');
        if (cut >= 0) {
            value = value.substring(0, cut);
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        int slash = value.lastIndexOf('/');
        if (slash >= 0) {
            value = value.substring(slash + 1);
        }
        value = value.toLowerCase(Locale.ROOT);
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') {
                clean.append(c);
            }
        }
        return clean.toString();
    }

    public int rgb() {
        return 0xFF000000 | Integer.parseInt(textColor.substring(1), 16);
    }

    public int backgroundRgb() {
        return 0xFF000000 | Integer.parseInt(backgroundColor.substring(1), 16);
    }

    public int backgroundArgb() {
        int alpha = (int) Math.round(backgroundOpacity * 255.0D);
        return (alpha << 24) | (backgroundRgb() & 0xFFFFFF);
    }

    public static String styleLabel() {
        return label(STYLES, STYLE_LABELS, get().backgroundStyle);
    }

    public static String backgroundAnimationLabel() {
        return label(BACKGROUND_ANIMATIONS, BACKGROUND_ANIMATION_LABELS, get().backgroundAnimation);
    }

    public static String textAnimationLabel() {
        return label(TEXT_ANIMATIONS, TEXT_ANIMATION_LABELS, get().textAnimation);
    }

    public static String next(String[] values, String current) {
        int index = indexOf(values, current);
        return values[(index + 1) % values.length];
    }

    public static String label(String[] values, String[] labels, String current) {
        int index = indexOf(values, current);
        return labels[index];
    }

    private static int indexOf(String[] values, String current) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                return i;
            }
        }
        return 0;
    }

    private static String ensure(String value, String[] allowed, String fallback) {
        if (value != null) {
            for (String option : allowed) {
                if (option.equals(value)) {
                    return value;
                }
            }
        }
        return fallback;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private ModConfig() {
    }
}
