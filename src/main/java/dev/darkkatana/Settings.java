package dev.darkkatana;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.LiteralText;

import java.nio.file.Files;
import java.nio.file.Path;

/** Esc menu: damage up to x200 and cooldown down to 0. */
final class Settings {
    private static final float[] DAMAGE = {0.1f, 0.25f, 0.5f, 0.75f, 1, 1.25f, 1.5f, 1.75f, 2, 2.5f, 3, 4.5f, 5, 6, 7, 8, 9, 10,
        15, 20, 30, 50, 75, 100, 150, 200};
    private static final float[] COOLDOWN = {0, 0.15f, 0.25f, 0.5f, 0.75f, 1, 1.25f, 1.5f, 1.75f, 2, 2.5f, 3, 4.5f, 5, 6, 7, 8, 9, 10};
    private static int damage = 4, cooldown = 5;

    static void init() {
        load();
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof GameMenuScreen) {
                Screens.getButtons(screen).add(new ButtonWidget(6, 6, 110, 20, new LiteralText("Сила катаны"),
                    b -> client.setScreen(new Menu(screen))));
            }
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> send());
    }

    private static void send() {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeFloat(DAMAGE[damage]);
        buf.writeFloat(COOLDOWN[cooldown]);
        ClientPlayNetworking.send(DarkKatana.CONFIG, buf);
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("darkkatana.txt");
    }

    private static void load() {
        try {
            String[] parts = Files.readString(file()).trim().split(" ");
            damage = Math.floorMod(Integer.parseInt(parts[0]), DAMAGE.length);
            cooldown = Math.floorMod(Integer.parseInt(parts[1]), COOLDOWN.length);
        } catch (Exception ignored) {
            // first start: normal values
        }
    }

    private static void save() {
        try {
            Files.writeString(file(), damage + " " + cooldown);
        } catch (Exception ignored) {
            // still applies for this session
        }
        send();
    }

    private static class Menu extends Screen {
        private final Screen parent;

        Menu(Screen parent) {
            super(new LiteralText("Сила катаны"));
            this.parent = parent;
        }

        @Override
        protected void init() {
            int x = width / 2, y = height / 2 - 40;
            for (int row = 0; row < 2; row++) {
                boolean isDamage = row == 0;
                addDrawableChild(new ButtonWidget(x - 110, y + row * 30, 30, 20, new LiteralText("<"), b -> change(isDamage, -1)));
                addDrawableChild(new ButtonWidget(x + 80, y + row * 30, 30, 20, new LiteralText(">"), b -> change(isDamage, 1)));
            }
            addDrawableChild(new ButtonWidget(x - 50, y + 70, 100, 20, new LiteralText("Готово"),
                b -> MinecraftClient.getInstance().setScreen(parent)));
        }

        private void change(boolean isDamage, int step) {
            if (isDamage) damage = Math.max(0, Math.min(DAMAGE.length - 1, damage + step));
            else cooldown = Math.max(0, Math.min(COOLDOWN.length - 1, cooldown + step));
            save();
        }

        @Override
        public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
            renderBackground(matrices);
            int x = width / 2, y = height / 2 - 40;
            drawCenteredText(matrices, textRenderer, title, x, y - 25, 0xDDDDE8);
            drawCenteredText(matrices, textRenderer, new LiteralText("Урон: x" + DAMAGE[damage]), x, y + 6, 0xFFFFFF);
            drawCenteredText(matrices, textRenderer, new LiteralText("Перезарядка: x" + COOLDOWN[cooldown]), x, y + 36, 0xFFFFFF);
            super.render(matrices, mouseX, mouseY, delta);
        }
    }
}
