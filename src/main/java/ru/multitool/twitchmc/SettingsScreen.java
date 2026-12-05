package ru.multitool.twitchmc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.DoubleConsumer;

public final class SettingsScreen extends Screen {

    private static final int COLUMN_WIDTH = 150;
    private static final int STEP = 22;

    private final Screen parent;
    private EditBox channelField;
    private EditBox imageField;
    private String dropMessage = "";

    public SettingsScreen(Screen parent) {
        super(Component.literal("Twitch Minecraft"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        ModConfig config = ModConfig.get();
        int fullWidth = Math.min(320, this.width - 40);
        int fullX = this.width / 2 - fullWidth / 2;
        int leftX = this.width / 2 - COLUMN_WIDTH - 6;
        int rightX = this.width / 2 + 6;
        int top = 40;

        channelField = new EditBox(this.font, fullX, top, fullWidth, 20, Component.literal("канал"));
        channelField.setMaxLength(120);
        channelField.setValue(config.channel);
        channelField.setHint(Component.literal("ник или ссылка twitch.tv/..."));
        channelField.setResponder(value -> {
            ModConfig.get().channel = value;
            TwitchChat.reset("канал изменён");
        });
        addRenderableWidget(channelField);

        int left = top + 26;
        addRenderableWidget(Button.builder(enableLabel(), button -> {
            ModConfig.get().enabled = !ModConfig.get().enabled;
            button.setMessage(enableLabel());
            if (!ModConfig.get().enabled) {
                TwitchChat.reset("выключено в настройках");
            }
        }).bounds(leftX, left, COLUMN_WIDTH, 20).build());
        left += STEP;

        addRenderableWidget(Button.builder(Component.literal("Переместить и изменить размер"), button -> {
            ModConfig.get().save();
            if (this.minecraft != null) {
                this.minecraft.setScreenAndShow(new ChatEditScreen(this));
            }
        }).bounds(leftX, left, COLUMN_WIDTH, 20).build());
        left += STEP;

        addRenderableWidget(new ValueSlider(leftX, left, COLUMN_WIDTH, 20, "Размер текста", 0.5D, 2.5D,
                config.scale, value -> ModConfig.get().scale = value));
        left += STEP;

        addRenderableWidget(new ValueSlider(leftX, left, COLUMN_WIDTH, 20, "Строк в чате", 1.0D, 40.0D,
                config.maxLines, value -> ModConfig.get().maxLines = (int) Math.round(value)));
        left += STEP;

        addRenderableWidget(new ValueSlider(leftX, left, COLUMN_WIDTH, 20, "Сообщение живёт, сек", 0.0D, 600.0D,
                config.hideAfterSeconds, value -> ModConfig.get().hideAfterSeconds = (int) Math.round(value)));

        int right = top + 26;
        addRenderableWidget(Button.builder(styleLabel(), button -> {
            ModConfig.get().backgroundStyle = ModConfig.next(ModConfig.STYLES, ModConfig.get().backgroundStyle);
            button.setMessage(styleLabel());
            ChatBackground.invalidate();
            ModConfig.get().save();
        }).bounds(rightX, right, COLUMN_WIDTH, 20).build());
        right += STEP;

        addRenderableWidget(Button.builder(backgroundAnimationLabel(), button -> {
            ModConfig.get().backgroundAnimation =
                    ModConfig.next(ModConfig.BACKGROUND_ANIMATIONS, ModConfig.get().backgroundAnimation);
            button.setMessage(backgroundAnimationLabel());
            ModConfig.get().save();
        }).bounds(rightX, right, COLUMN_WIDTH, 20).build());
        right += STEP;

        addRenderableWidget(Button.builder(textAnimationLabel(), button -> {
            ModConfig.get().textAnimation = ModConfig.next(ModConfig.TEXT_ANIMATIONS, ModConfig.get().textAnimation);
            button.setMessage(textAnimationLabel());
            ModConfig.get().save();
        }).bounds(rightX, right, COLUMN_WIDTH, 20).build());
        right += STEP;

        imageField = new EditBox(this.font, rightX, right, COLUMN_WIDTH, 20, Component.literal("фон"));
        imageField.setMaxLength(80);
        imageField.setValue(config.backgroundImage);
        imageField.setHint(Component.literal("файл фона или перетащите картинку в окно"));
        imageField.setResponder(value -> {
            ModConfig.get().backgroundImage = value;
            ChatBackground.invalidate();
        });
        addRenderableWidget(imageField);
        right += STEP;

        addRenderableWidget(Button.builder(Component.literal("Выбрать фон…"), button -> {
            ModConfig.get().save();
            if (this.minecraft != null) {
                this.minecraft.setScreenAndShow(new BackgroundPickerScreen(this));
            }
        }).bounds(rightX, right, COLUMN_WIDTH, 20).build());
        right += STEP;

        addRenderableWidget(new ValueSlider(rightX, right, COLUMN_WIDTH, 20, "Прозрачность фона, %", 0.0D, 100.0D,
                config.backgroundOpacity * 100.0D,
                value -> ModConfig.get().backgroundOpacity = value / 100.0D));
        right += STEP;

        addRenderableWidget(Button.builder(Component.literal("Готово"), button -> onClose())
                .bounds(this.width / 2 - 100, Math.max(left, right) + 8, 200, 20).build());
    }

    private Component enableLabel() {
        return Component.literal(ModConfig.get().enabled ? "Чат: включён" : "Чат: выключен");
    }

    private Component styleLabel() {
        return Component.literal("Фон: " + ModConfig.styleLabel());
    }

    private Component backgroundAnimationLabel() {
        return Component.literal("Анимация фона: " + ModConfig.backgroundAnimationLabel());
    }

    private Component textAnimationLabel() {
        return Component.literal("Анимация текста: " + ModConfig.textAnimationLabel());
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
                if (imageField != null) {
                    imageField.setValue(name);
                }
                dropMessage = "Фон добавлен: " + name;
            } catch (IOException error) {
                dropMessage = "Не удалось добавить файл: " + error.getMessage();
                TwitchMcClient.LOGGER.warn("Не удалось импортировать фон {}", path, error);
            }
            return;
        }
        dropMessage = "Нужен файл .png, .jpg или .jpeg";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(gfx, mouseX, mouseY, delta);
        gfx.centeredText(this.font, this.title, this.width / 2, 16, 0xFFFFFF);
        gfx.centeredText(this.font, Component.literal(TwitchChat.statusLine()), this.width / 2,
                this.height - 34, 0x9B59B6);
        if (!dropMessage.isEmpty()) {
            gfx.centeredText(this.font, Component.literal(dropMessage), this.width / 2,
                    this.height - 46, 0x55FF88);
        }
    }

    @Override
    public void onClose() {
        ModConfig.get().save();
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private static final class ValueSlider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final DoubleConsumer setter;

        private ValueSlider(int x, int y, int width, int height, String label, double min, double max,
                            double value, DoubleConsumer setter) {
            super(x, y, width, height, Component.literal(label), (clamp(value, min, max) - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.setter = setter;
            updateMessage();
        }

        private double current() {
            return this.min + (this.max - this.min) * this.value;
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(this.label + ": " + format(current())));
        }

        @Override
        protected void applyValue() {
            this.setter.accept(current());
        }

        private static String format(double value) {
            if (Math.abs(value - Math.rint(value)) < 0.001D) {
                return String.valueOf((int) Math.rint(value));
            }
            return String.format(java.util.Locale.ROOT, "%.1f", value);
        }

        private static double clamp(double value, double min, double max) {
            return Math.max(min, Math.min(max, value));
        }
    }
}
