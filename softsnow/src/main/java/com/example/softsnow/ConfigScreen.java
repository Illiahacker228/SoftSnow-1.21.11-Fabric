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
        int x = width / 2 - 110, y = 32;
        slider(x, y, "Высота снега", 1, 8, c.height, v -> c.height = v);
        slider(x, y += 22, "Радиус", 16, 64, c.radius, v -> c.radius = v);
        slider(x, y += 22, "След держится, сек", 10, 600, c.printSeconds, v -> c.printSeconds = v);
        toggle(x, y += 22, () -> "Следы: " + switch (c.prints) {
            case OFF -> "выкл"; case ME -> "только мои"; case PLAYERS -> "всех игроков"; case ALL -> "всех существ";
        }, () -> c.prints = Config.Prints.values()[(c.prints.ordinal() + 1) % 4]);
        toggle(x, y += 22, () -> "Форма: " + (c.drifts ? "сугробы" : "ровный"), () -> c.drifts = !c.drifts);
        toggle(x, y += 22, () -> "Падающий снег: " + switch (c.sky) {
            case OFF -> "нет"; case SNOWFALL -> "снегопад"; case BLIZZARD -> "метель";
        }, () -> c.sky = Config.Weather.values()[(c.sky.ordinal() + 1) % 3]);
        toggle(x, y += 22, () -> "Где снег: " + (c.coldOnly ? "холодные биомы" : "везде"), () -> c.coldOnly = !c.coldOnly);
        toggle(x, y += 22, () -> "Снег под травой: " + (c.underGrass ? "да" : "нет"), () -> c.underGrass = !c.underGrass);
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x, y + 24, 220, 20).build());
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
        graphics.drawCenteredString(font, title, width / 2, 16, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        Config.save();
        minecraft.setScreen(parent);
    }
}
