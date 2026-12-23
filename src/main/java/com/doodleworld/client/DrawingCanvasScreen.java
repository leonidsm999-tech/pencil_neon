package com.doodleworld.client;

import com.doodleworld.network.SubmitSketchPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

public class DrawingCanvasScreen extends Screen {
    private static final int CANVAS_SIZE = 128;
    private static final int DISPLAY_SCALE = 2;
    private static final int DISPLAY_SIZE = CANVAS_SIZE * DISPLAY_SCALE;

    private final int pencilTier;
    private final boolean worldMode;
    private final boolean[] pixels = new boolean[CANVAS_SIZE * CANVAS_SIZE];

    private int canvasX, canvasY;
    private boolean erasing = false;
    private int brushRadius = 2;

    public DrawingCanvasScreen(int pencilTier, boolean worldMode) {
        super(Text.literal("Холст Волшебного Карандаша"));
        this.pencilTier = pencilTier;
        this.worldMode = worldMode;
    }

    @Override
    protected void init() {
        canvasX = (this.width - DISPLAY_SIZE) / 2;
        canvasY = (this.height - DISPLAY_SIZE) / 2 - 12;

        int btnY = canvasY + DISPLAY_SIZE + 8;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Маркер"), b -> erasing = false)
                .dimensions(canvasX, btnY, 58, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Ластик"), b -> erasing = true)
                .dimensions(canvasX + 62, btnY, 54, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Очистить"), b -> Arrays.fill(pixels, false))
                .dimensions(canvasX + 120, btnY, 60, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Материализовать!"), b -> submitAndClose())
                .dimensions(canvasX + 184, btnY, 100, 20).build());
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, 0x66000000); // Crisp, no Gaussian blur
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);

        context.fill(canvasX - 4, canvasY - 4, canvasX + DISPLAY_SIZE + 4, canvasY + DISPLAY_SIZE + 4, 0xFF0A0A0A);
        context.fill(canvasX, canvasY, canvasX + DISPLAY_SIZE, canvasY + DISPLAY_SIZE, 0xFFEBECE8);

        for (int y = 0; y < CANVAS_SIZE; y++) {
            for (int x = 0; x < CANVAS_SIZE; x++) {
                if (pixels[y * CANVAS_SIZE + x]) {
                    int px = canvasX + x * DISPLAY_SCALE;
                    int py = canvasY + y * DISPLAY_SCALE;
                    context.fill(px, py, px + DISPLAY_SCALE, py + DISPLAY_SCALE, 0xFF0A0A0A);
                }
            }
        }

        String modeLabel = worldMode ? "Режим: МИР / ПОСТРОЙКИ" : "Режим: ПРЕДМЕТЫ";
        context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(modeLabel + " (Ур. " + pencilTier + ")"),
                this.width / 2, canvasY - 16, 0xFFFFFF);

        super.render(context, mouseX, mouseY, delta);
    }

    private void paintAt(double mouseX, double mouseY) {
        int cx = (int) ((mouseX - canvasX) / DISPLAY_SCALE);
        int cy = (int) ((mouseY - canvasY) / DISPLAY_SCALE);
        if (cx < 0 || cy < 0 || cx >= CANVAS_SIZE || cy >= CANVAS_SIZE) return;

        int r = erasing ? brushRadius + 2 : brushRadius;
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dy * dy <= r * r) {
                    int nx = cx + dx;
                    int ny = cy + dy;
                    if (nx >= 0 && ny >= 0 && nx < CANVAS_SIZE && ny < CANVAS_SIZE) {
                        pixels[ny * CANVAS_SIZE + nx] = !erasing;
                    }
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 || button == 1) {
            boolean prevErase = erasing;
            if (button == 1) erasing = true;
            paintAt(mouseX, mouseY);
            if (button == 1) erasing = prevErase;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (button == 0 || button == 1) {
            boolean prevErase = erasing;
            if (button == 1) erasing = true;
            paintAt(mouseX, mouseY);
            if (button == 1) erasing = prevErase;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    private void submitAndClose() {
        try {
            BufferedImage img = new BufferedImage(CANVAS_SIZE, CANVAS_SIZE, BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < CANVAS_SIZE; y++) {
                for (int x = 0; x < CANVAS_SIZE; x++) {
                    img.setRGB(x, y, pixels[y * CANVAS_SIZE + x] ? 0xFF0A0A0A : 0xFFEBECE8);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            double sx = client != null && client.player != null ? client.player.getX() : 0;
            double sy = client != null && client.player != null ? client.player.getY() : 64;
            double sz = client != null && client.player != null ? client.player.getZ() : 0;
            ClientPlayNetworking.send(new SubmitSketchPayload(out.toByteArray(), worldMode, pencilTier, sx, sy, sz, -1, false, 3.0f));
        } catch (Exception ignored) {
        }
        this.close();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
