package ru.multitool.twitchmc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class ChatEditScreen extends Screen {

    private static final int HANDLE = 14;
    private static final int BORDER_COLOR = 0xFFFFAA00;

    private final Screen parent;
    private Mode mode = Mode.NONE;
    private int grabX;
    private int grabY;

    private enum Mode {
        NONE, MOVE, RESIZE
    }

    public ChatEditScreen(Screen parent) {
        super(Component.literal("Перемещение чата"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Готово"), button -> onClose())
                .bounds(this.width / 2 - 100, this.height - 28, 200, 20).build());
    }

    private List<TwitchChat.Message> previewMessages() {
        ModConfig config = ModConfig.get();
        if (TwitchChat.live()) {
            List<TwitchChat.Message> live = TwitchChat.messages(config.maxLines, config.hideAfterSeconds);
            if (!live.isEmpty()) {
                return live;
            }
        }
        return ChatHud.sampleMessages();
    }

    private ChatHud.Box box() {
        ModConfig config = ModConfig.get();
        return ChatHud.bounds(this.font, config, previewMessages(), this.width, this.height);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(gfx, mouseX, mouseY, delta);

        ModConfig config = ModConfig.get();
        ChatHud.Box box = ChatHud.draw(gfx, this.font, config, previewMessages(), this.width, this.height);

        gfx.fill(box.x(), box.y(), box.x() + box.width(), box.y() + 1, BORDER_COLOR);
        gfx.fill(box.x(), box.y() + box.height() - 1, box.x() + box.width(), box.y() + box.height(), BORDER_COLOR);
        gfx.fill(box.x(), box.y(), box.x() + 1, box.y() + box.height(), BORDER_COLOR);
        gfx.fill(box.x() + box.width() - 1, box.y(), box.x() + box.width(), box.y() + box.height(), BORDER_COLOR);

        int handleX = box.x() + box.width() - HANDLE;
        int handleY = box.y() + box.height() - HANDLE;
        gfx.fill(handleX, handleY, handleX + HANDLE, handleY + HANDLE, BORDER_COLOR);

        gfx.centeredText(this.font, this.title, this.width / 2, 18, 0xFFFFFF);
        gfx.centeredText(this.font, Component.literal("Тяните чат мышью · уголок справа снизу — ширина · колесо — размер текста"),
                this.width / 2, this.height - 46, 0xAAAAAA);
        gfx.centeredText(this.font, Component.literal(TwitchChat.statusLine()),
                this.width / 2, this.height - 60, 0x9B59B6);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (event.button() != 0) {
            return false;
        }
        ChatHud.Box box = box();
        if (!box.contains(event.x(), event.y())) {
            return false;
        }
        int handleX = box.x() + box.width() - HANDLE;
        int handleY = box.y() + box.height() - HANDLE;
        if (event.x() >= handleX && event.y() >= handleY) {
            mode = Mode.RESIZE;
        } else {
            mode = Mode.MOVE;
            grabX = (int) (event.x() - box.x());
            grabY = (int) (event.y() - box.y());
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (mode == Mode.NONE) {
            return super.mouseDragged(event, dx, dy);
        }
        ModConfig config = ModConfig.get();
        ChatHud.Box box = box();

        if (mode == Mode.MOVE) {
            double nx = (event.x() - grabX) / (double) this.width * 100.0D;
            double ny = (event.y() - grabY) / (double) this.height * 100.0D;
            config.xPercent = clamp(nx, 0.0D, 95.0D);
            config.yPercent = clamp(ny, 0.0D, 95.0D);
        } else {
            double widthPercent = (event.x() - box.x()) / (double) this.width * 100.0D;
            config.widthPercent = clamp(widthPercent, 8.0D, 80.0D);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (mode != Mode.NONE) {
            mode = Mode.NONE;
            ModConfig.get().save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        ChatHud.Box box = box();
        if (box.contains(mouseX, mouseY) && vertical != 0.0D) {
            ModConfig config = ModConfig.get();
            config.scale = clamp(config.scale + (vertical > 0 ? 0.1D : -0.1D), 0.5D, 2.5D);
            config.save();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public void onClose() {
        ModConfig.get().save();
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
