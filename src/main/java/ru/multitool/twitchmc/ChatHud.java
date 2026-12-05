package ru.multitool.twitchmc;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class ChatHud implements HudElement {

    private static final int LINE_GAP = 2;
    private static final int PADDING = 4;

    public record Box(int x, int y, int width, int height) {
        public boolean contains(double px, double py) {
            return px >= x && px <= x + width && py >= y && py <= y + height;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, DeltaTracker delta) {
        ModConfig config = ModConfig.get();
        if (!config.enabled || config.normalizedChannel().isEmpty() || !TwitchChat.live()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }

        draw(gfx, minecraft.font, config, TwitchChat.messages(config.maxLines, config.hideAfterSeconds),
                minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
    }

    public static Box bounds(Font font, ModConfig config, List<TwitchChat.Message> messages,
                             int screenWidth, int screenHeight) {
        return layout(font, config, messages, screenWidth, screenHeight).box();
    }

    public static Box draw(GuiGraphicsExtractor gfx, Font font, ModConfig config,
                           List<TwitchChat.Message> messages, int screenWidth, int screenHeight) {
        long now = System.currentTimeMillis();
        Layout layout = layout(font, config, messages, screenWidth, screenHeight);
        Box box = layout.box();

        ChatBackground.render(gfx, config, box.x(), box.y(), box.width(), box.height(), now);

        gfx.pose().pushMatrix();
        gfx.pose().scale((float) layout.scale(), (float) layout.scale());

        int textColor = config.rgb();
        int y = layout.originY();
        int lineIndex = 0;

        for (Row row : layout.rows()) {
            int authorWidth = font.width(row.author());
            boolean first = true;
            for (String line : row.lines()) {
                if (first) {
                    drawAnimated(gfx, font, row.author(), layout.originX() + PADDING, y, row.color(),
                            config, now, lineIndex);
                    first = false;
                }
                drawAnimated(gfx, font, line, layout.originX() + PADDING + authorWidth, y, textColor,
                        config, now, lineIndex);
                y += layout.rowHeight();
                lineIndex++;
            }
        }

        gfx.pose().popMatrix();
        return box;
    }

    public static List<TwitchChat.Message> sampleMessages() {
        Instant now = Instant.now();
        List<TwitchChat.Message> sample = new ArrayList<>();
        sample.add(new TwitchChat.Message("viewer_01", "Привет, чат!", 0xFFFF5555, now));
        sample.add(new TwitchChat.Message("latex_fan", "го на арену, я взял трансфур", 0xFF55FF55, now));
        sample.add(new TwitchChat.Message("noob42", "это пример сообщения, чтобы подогнать место и размер", 0xFF55AAFF, now));
        return sample;
    }

    private static void drawAnimated(GuiGraphicsExtractor gfx, Font font, String text, int x, int y, int color,
                                     ModConfig config, long now, int lineIndex) {
        if (text.isEmpty()) {
            return;
        }
        String animation = config.textAnimation;
        if ("none".equals(animation)) {
            gfx.text(font, text, x, y, color, config.shadow);
            return;
        }

        int cursor = x;
        for (int i = 0; i < text.length(); i++) {
            String symbol = String.valueOf(text.charAt(i));
            int charColor;
            if ("rainbow".equals(animation)) {
                float hue = (((now / 14L) + (long) (i + lineIndex * 6) * 16L) % 360L) / 360.0F;
                charColor = Colors.hsvToRgb(hue, 0.82F, 1.0F);
            } else {
                double phase = (now / 190.0D) - (i + lineIndex * 3) * 0.32D;
                float factor = (float) (0.62D + 0.38D * Math.sin(phase));
                charColor = Colors.scale(color, factor);
            }
            gfx.text(font, symbol, cursor, y, charColor, config.shadow);
            cursor += font.width(symbol);
        }
    }

    private static Layout layout(Font font, ModConfig config, List<TwitchChat.Message> messages,
                                 int screenWidth, int screenHeight) {
        double scale = config.scale;
        int logicalWidth = Math.max(40, (int) Math.round(screenWidth * config.widthPercent / 100.0D / scale));
        int originX = (int) Math.round(screenWidth * config.xPercent / 100.0D / scale);
        int originY = (int) Math.round(screenHeight * config.yPercent / 100.0D / scale);

        int textWidth = Math.max(20, logicalWidth - PADDING * 2);
        List<Row> rows = new ArrayList<>();
        for (TwitchChat.Message message : messages) {
            rows.add(new Row(message.author() + ": ", message.color(), wrap(message.text(), textWidth, font)));
        }

        int rowHeight = font.lineHeight + LINE_GAP;
        int totalRows = 0;
        for (Row row : rows) {
            totalRows += row.lines().size();
        }
        int logicalHeight = Math.max(rowHeight, totalRows * rowHeight) + PADDING * 2 - LINE_GAP;

        int boxX = (int) Math.round((originX - PADDING) * scale);
        int boxY = (int) Math.round((originY - PADDING) * scale);
        int boxWidth = (int) Math.round((logicalWidth + PADDING * 2) * scale);
        int boxHeight = (int) Math.round(logicalHeight * scale);

        return new Layout(originX, originY, logicalWidth, logicalHeight, rowHeight, scale, rows,
                new Box(boxX, boxY, boxWidth, boxHeight));
    }

    private static List<String> wrap(String text, int maxWidth, Font font) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            lines.add("");
            return lines;
        }
        String remaining = text.replace('\n', ' ');
        while (!remaining.isEmpty()) {
            int fit = font.plainSubstrByWidth(remaining, maxWidth).length();
            if (fit <= 0) {
                fit = 1;
            }
            int cut = remaining.lastIndexOf(' ', fit);
            if (cut <= 0 || cut < fit - 12) {
                cut = fit;
            }
            lines.add(remaining.substring(0, cut).trim());
            remaining = remaining.substring(cut).trim();
            if (lines.size() > 40) {
                break;
            }
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return lines;
    }

    private record Row(String author, int color, List<String> lines) {
    }

    private record Layout(int originX, int originY, int logicalWidth, int logicalHeight, int rowHeight,
                          double scale, List<Row> rows, Box box) {
    }
}
