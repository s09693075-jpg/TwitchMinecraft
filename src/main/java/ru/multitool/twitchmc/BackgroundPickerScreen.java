package ru.multitool.twitchmc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class BackgroundPickerScreen extends Screen {

    private static final int PAGE_SIZE = 7;
    private static final int ROW = 22;
    private static final int LIST_WIDTH = 260;

    private final Screen parent;
    private List<Path> files;
    private int page;
    private String message = "";

    public BackgroundPickerScreen(Screen parent) {
        super(Component.literal("Свой фон"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        files = ModConfig.backgroundFiles();

        int pages = Math.max(1, (files.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page > pages - 1) {
            page = pages - 1;
        }
        if (page < 0) {
            page = 0;
        }

        int x = this.width / 2 - LIST_WIDTH / 2;
        int firstRow = 62;
        int start = page * PAGE_SIZE;
        int end = Math.min(files.size(), start + PAGE_SIZE);

        for (int index = start; index < end; index++) {
            Path file = files.get(index);
            String name = file.getFileName().toString();
            boolean selected = name.equals(ModConfig.get().backgroundImage);
            String caption = (selected ? "✔ " : "") + trim(name, 34);
            addRenderableWidget(Button.builder(Component.literal(caption), button -> choose(name))
                    .bounds(x, firstRow + (index - start) * ROW, LIST_WIDTH, 20)
                    .build());
        }

        if (files.isEmpty()) {
            addRenderableWidget(Button.builder(Component.literal("Открыть папку фонов"), button -> openFolder())
                    .bounds(this.width / 2 - 100, firstRow + 44, 200, 20)
                    .build());
        }

        int footer = firstRow + PAGE_SIZE * ROW + 4;
        final int pageCount = pages;
        addRenderableWidget(Button.builder(Component.literal("◀"), button -> {
            if (page > 0) {
                page--;
                rebuild();
            }
        }).bounds(x, footer, 26, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Стр. " + (page + 1) + " из " + pageCount), button -> {
        }).bounds(x + 28, footer, LIST_WIDTH - 56, 20).build());
        addRenderableWidget(Button.builder(Component.literal("▶"), button -> {
            if (page < pageCount - 1) {
                page++;
                rebuild();
            }
        }).bounds(x + LIST_WIDTH - 26, footer, 26, 20).build());

        int tools = footer + 24;
        addRenderableWidget(Button.builder(Component.literal("Открыть папку"), button -> openFolder())
                .bounds(x, tools, 126, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Обновить список"), button -> {
            message = "Список обновлён";
            rebuild();
        }).bounds(x + 134, tools, 126, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Готово"), button -> onClose())
                .bounds(x, tools + 24, LIST_WIDTH, 20).build());
    }

    private void choose(String name) {
        ModConfig config = ModConfig.get();
        config.backgroundImage = name;
        config.backgroundStyle = "image";
        config.save();
        ChatBackground.invalidate();
        message = "Выбран фон: " + name;
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private void openFolder() {
        Path dir = ModConfig.backgroundsDir();
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
        }
        message = "Папка: " + dir;
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(dir.toFile());
                return;
            }
        } catch (Exception error) {
            TwitchMcClient.LOGGER.warn("Не удалось открыть папку фонов", error);
        }
        try {
            String command = System.getProperty("os.name", "").toLowerCase().contains("win") ? "explorer" : "xdg-open";
            Runtime.getRuntime().exec(new String[]{command, dir.toAbsolutePath().toString()});
        } catch (IOException error) {
            message = "Не удалось открыть папку: " + error.getMessage();
        }
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        for (Path path : paths) {
            if (!Files.isRegularFile(path) || !ModConfig.isImage(path)) {
                continue;
            }
            try {
                String name = ModConfig.importBackground(path);
                ModConfig config = ModConfig.get();
                config.backgroundImage = name;
                config.backgroundStyle = "image";
                config.save();
                ChatBackground.invalidate();
                message = "Добавлено: " + name;
                page = 0;
                rebuild();
            } catch (IOException error) {
                message = "Не удалось добавить файл: " + error.getMessage();
                TwitchMcClient.LOGGER.warn("Не удалось импортировать фон {}", path, error);
            }
            return;
        }
        message = "Подойдёт файл .png, .jpg или .jpeg";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(gfx, mouseX, mouseY, delta);
        gfx.centeredText(this.font, this.title, this.width / 2, 16, 0xFFFFFF);
        gfx.centeredText(this.font,
                Component.literal("Перетащите картинку прямо в окно игры — она сразу станет фоном"),
                this.width / 2, 34, 0x9B59B6);
        gfx.centeredText(this.font,
                Component.literal("Или положите файл в папку фонов и нажмите «Обновить список»"),
                this.width / 2, 46, 0x8A7FA8);
        if (files != null && files.isEmpty()) {
            gfx.centeredText(this.font,
                    Component.literal("В папке пока нет картинок"),
                    this.width / 2, 62 + PAGE_SIZE * ROW - 40, 0xAAAAAA);
        }
        if (!message.isEmpty()) {
            gfx.centeredText(this.font, Component.literal(trim(message, 70)),
                    this.width / 2, this.height - 12, 0x55FF88);
        }
    }

    @Override
    public void onClose() {
        ModConfig.get().save();
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private static String trim(String value, int limit) {
        if (value.length() <= limit) {
            return value;
        }
        return value.substring(0, Math.max(0, limit - 1)) + "…";
    }
}
