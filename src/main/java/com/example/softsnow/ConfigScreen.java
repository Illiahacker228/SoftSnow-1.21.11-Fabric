package com.example.softsnow;

import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class ConfigScreen extends Screen {
    private final Screen parent;

    public ConfigScreen(Screen parent) {
        super(Component.literal("Мягкий снег"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Config c = Config.get();
        int x = width / 2 - 110, y = 26;
        toggle(x, y, () -> "Снег: " + (c.enabled ? "включён" : "убран"), () -> c.enabled = !c.enabled);
        slider(x, y += 21, "Высота снега", 1, 8, c.height, v -> c.height = v);
        slider(x, y += 21, "Радиус", 16, 64, c.radius, v -> c.radius = v);
        slider(x, y += 21, "След держится, сек", 10, 600, c.printSeconds, v -> c.printSeconds = v);
        toggle(x, y += 21, () -> "Следы: " + switch (c.tracks) {
            case OFF -> "выкл"; case ME -> "только мои"; case PLAYERS -> "всех игроков"; case ALL -> "всех существ";
        }, () -> c.tracks = Config.Prints.values()[(c.tracks.ordinal() + 1) % 4]);
        toggle(x, y += 21, () -> "Форма: " + (c.drifts ? "сугробы" : "ровный"), () -> c.drifts = !c.drifts);
        toggle(x, y += 21, () -> "Погода: " + switch (c.wind) {
            case OFF -> "нет"; case SNOWFALL -> "снегопад"; case BLIZZARD -> "метель";
        }, () -> c.wind = Config.Weather.values()[(c.wind.ordinal() + 1) % 3]);
        toggle(x, y += 21, () -> "Где снег: " + (c.coldOnly ? "холодные биомы" : "везде"), () -> c.coldOnly = !c.coldOnly);
        toggle(x, y += 21, () -> "Снег под травой: " + (c.underGrass ? "да" : "нет"), () -> c.underGrass = !c.underGrass);
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x, y + 23, 220, 20).build());
    }

    private void toggle(int x, int y, Supplier<String> label, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label.get()), b -> {
            action.run();
            b.setMessage(Component.literal(label.get()));
        }).bounds(x, y, 220, 20).build());
    }

    private void slider(int x, int y, String name, int min, int max, int value, IntConsumer setter) {
        addRenderableWidget(new AbstractSliderButton(x, y, 220, 20,
                Component.literal(name + ": " + value), (value - min) / (double) (max - min)) {
            private int current() { return min + (int) Math.round(this.value * (max - min)); }
            @Override protected void updateMessage() { setMessage(Component.literal(name + ": " + current())); }
            @Override protected void applyValue() { setter.accept(current()); }
        });
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        Config.save();
        minecraft.setScreen(parent);
    }
}
