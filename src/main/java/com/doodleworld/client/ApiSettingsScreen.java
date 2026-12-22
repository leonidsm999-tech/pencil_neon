package com.doodleworld.client;

import com.doodleworld.api.GeminiSketchClient;
import com.doodleworld.config.DoodleConfig;
import com.doodleworld.network.UpdateApiConfigPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

public class ApiSettingsScreen extends Screen {
    private static final String[] POPULAR_MODELS = {
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-2.5-pro",
            "gemini-3-flash-preview"
    };

    private TextFieldWidget apiKeyField;
    private TextFieldWidget modelField;
    private ButtonWidget toggleMaskBtn;
    private ButtonWidget presetBtn;
    private boolean maskKey = true;
    private int presetIndex = 0;

    private String statusMessage = "Введите ключ Gemini API или оставьте пустым для оффлайн-режима";
    private int statusColor = 0xFFCCCCCC;

    public ApiSettingsScreen() {
        super(Text.literal("Настройки Gemini API — Мир-каракуля"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int top = this.height / 2 - 75;

        String curModel = DoodleConfig.get().model != null ? DoodleConfig.get().model : POPULAR_MODELS[0];
        for (int i = 0; i < POPULAR_MODELS.length; i++) {
            if (POPULAR_MODELS[i].equalsIgnoreCase(curModel)) {
                presetIndex = i;
                break;
            }
        }

        // API Key input
        apiKeyField = new TextFieldWidget(this.textRenderer, cx - 140, top + 20, 236, 20, Text.literal("API Key"));
        apiKeyField.setMaxLength(128);
        apiKeyField.setText(DoodleConfig.get().geminiApiKey != null ? DoodleConfig.get().geminiApiKey : "");
        apiKeyField.setPlaceholder(Text.literal("AIza..."));
        applyKeyMask();
        this.addDrawableChild(apiKeyField);

        toggleMaskBtn = ButtonWidget.builder(Text.literal("Показать"), b -> {
            maskKey = !maskKey;
            b.setMessage(Text.literal(maskKey ? "Показать" : "Скрыть"));
            applyKeyMask();
        }).dimensions(cx + 100, top + 20, 60, 20).build();
        this.addDrawableChild(toggleMaskBtn);

        // Popular model selector button
        presetBtn = ButtonWidget.builder(Text.literal("Пресет: " + POPULAR_MODELS[presetIndex]), b -> {
            presetIndex = (presetIndex + 1) % POPULAR_MODELS.length;
            String chosen = POPULAR_MODELS[presetIndex];
            b.setMessage(Text.literal("Пресет: " + chosen));
            modelField.setText(chosen);
        }).dimensions(cx - 140, top + 58, 300, 20).build();
        this.addDrawableChild(presetBtn);

        // Custom / editable model ID field
        modelField = new TextFieldWidget(this.textRenderer, cx - 140, top + 84, 300, 20, Text.literal("Model ID"));
        modelField.setMaxLength(64);
        modelField.setText(curModel);
        this.addDrawableChild(modelField);

        // Test Connection button
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Проверить соединение"), b -> runConnectionTest())
                .dimensions(cx - 140, top + 118, 146, 20).build());

        // Save button
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Сохранить и закрыть"), b -> saveAndClose())
                .dimensions(cx + 14, top + 118, 146, 20).build());
    }

    private void applyKeyMask() {
        if (maskKey) {
            apiKeyField.setRenderTextProvider((text, idx) ->
                    OrderedText.styledForwardsVisitedString("*".repeat(text.length()), Style.EMPTY));
        } else {
            apiKeyField.setRenderTextProvider((text, idx) ->
                    OrderedText.styledForwardsVisitedString(text, Style.EMPTY));
        }
    }

    private void runConnectionTest() {
        statusMessage = "Проверка соединения...";
        statusColor = 0xFFFFFF55;
        String key = apiKeyField.getText().trim();
        String model = modelField.getText().trim();

        GeminiSketchClient.testConnectionAsync(key, model).thenAccept(res -> {
            if (this.client != null) {
                this.client.execute(() -> {
                    statusMessage = (res.success() ? "✓ " : "✗ ") + res.message();
                    statusColor = res.success() ? 0xFF55FF55 : 0xFFFF5555;
                });
            }
        });
    }

    private void saveAndClose() {
        String key = apiKeyField.getText().trim();
        String model = modelField.getText().trim();
        if (model.isEmpty()) model = POPULAR_MODELS[0];

        DoodleConfig.get().geminiApiKey = key;
        DoodleConfig.get().model = model;
        DoodleConfig.save();
        GeminiSketchClient.clearCache();

        if (this.client != null && this.client.getNetworkHandler() != null) {
            ClientPlayNetworking.send(new UpdateApiConfigPayload(key, model));
        }
        this.close();
    }

    // Override renderBackground WITHOUT applyBlur() so the UI is 100% crisp and unblurred!
    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, 0x88000000);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);

        int cx = this.width / 2;
        int top = this.height / 2 - 75;

        // Crisp paper-styled panel
        context.fill(cx - 156, top - 24, cx + 176, top + 166, 0xFF0A0A0A);
        context.fill(cx - 153, top - 21, cx + 173, top + 163, 0xFF202226);

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx + 10, top - 13, 0xFFFFFFFF);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Gemini API Key:"), cx - 140, top + 8, 0xFFEBECE8);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Модель API (выбор или свой ID):"), cx - 140, top + 46, 0xFFEBECE8);
        context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(statusMessage), cx + 10, top + 146, statusColor);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
