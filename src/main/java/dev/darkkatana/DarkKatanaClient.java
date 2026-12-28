package dev.darkkatana;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.InputUtil;
import net.minecraft.network.PacketByteBuf;
import org.lwjgl.glfw.GLFW;

public class DarkKatanaClient implements ClientModInitializer {
    // Fixed keys, read directly so they never clash with other bindings.
    private static final int[] KEYS = {GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_X};
    private final boolean[] down = new boolean[3];
    private boolean useDown, attackDown, wasHolding, sentBits, gDown, ultimateSent;
    private int xHoldTicks;
    private int held;

    @Override
    public void onInitializeClient() {
        BuiltinItemRendererRegistry.INSTANCE.register(DarkKatana.KATANA, KatanaRenderer::render);
        WorldRenderEvents.AFTER_ENTITIES.register(Fx::render);
        Settings.init();
        ClientPlayNetworking.registerGlobalReceiver(DarkKatana.FX, (client, handler, buf, sender) -> {
            PacketByteBuf copy = PacketByteBufs.copy(buf);
            client.execute(() -> Fx.receive(copy));
        });

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            // F is a skill with the katana, so it must not swap hands.
            if (client.player != null && Fx.holding(client.player)) while (client.options.swapHandsKey.wasPressed()) { }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Fx.tick(client);
            boolean holding = client.player != null && Fx.holding(client.player);
            if (holding && !wasHolding) client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            if (!holding && wasHolding && client.options.getPerspective() != Perspective.FIRST_PERSON) {
                client.options.setPerspective(Perspective.FIRST_PERSON);
            }
            wasHolding = holding;
            if (!holding || client.currentScreen != null) {
                held = 0;
                return;
            }
            for (int i = 0; i < 3; i++) {
                boolean now = InputUtil.isKeyPressed(client.getWindow().getHandle(), KEYS[i]);
                if (now && !down[i]) send(i == 0 ? 0 : i == 1 ? 1 : 2, 0);
                down[i] = now;
            }
            boolean xNow = InputUtil.isKeyPressed(client.getWindow().getHandle(), GLFW.GLFW_KEY_X);
            if (xNow) {
                xHoldTicks++;
                if (xHoldTicks >= 70 && !ultimateSent) { send(7, 0); ultimateSent = true; }
            } else { xHoldTicks = 0; ultimateSent = false; }
            boolean gNow = InputUtil.isKeyPressed(client.getWindow().getHandle(), GLFW.GLFW_KEY_G);
            if (gNow && !gDown) send(6, 0);
            gDown = gNow;
            boolean use = client.options.useKey.isPressed();
            if (use && !useDown) send(3, 0);
            useDown = use;
            boolean attack = client.options.attackKey.isPressed();
            if (attack && (!attackDown || (!Fx.katanaMode(client.player) && held % 4 == 0 && held > 0))) send(4, 0);
            held = attack ? held + 1 : 0;
            attackDown = attack;
            if ((Fx.flags(client.player) & 1) != 0) { // shadow mode: report the walking keys
                int bits = (client.options.forwardKey.isPressed() ? 1 : 0) | (client.options.backKey.isPressed() ? 2 : 0)
                    | (client.options.leftKey.isPressed() ? 4 : 0) | (client.options.rightKey.isPressed() ? 8 : 0);
                send(5, bits);
                sentBits = true;
            } else if (sentBits) {
                send(5, 0);
                sentBits = false;
            }
        });

        HudRenderCallback.EVENT.register((matrices, delta) -> {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || !Fx.holding(client.player) || client.options.hudHidden) return;
            int w = client.getWindow().getScaledWidth(), h = client.getWindow().getScaledHeight();
            DrawableHelper.fill(matrices, w / 2 - 2, h / 2 - 2, w / 2 + 2, h / 2 + 2, 0xA0000000); // a dot, not a cross
            DrawableHelper.fill(matrices, w / 2 - 1, h / 2 - 1, w / 2 + 1, h / 2 + 1, 0xFFFFFFFF);
            boolean kat = Fx.katanaMode(client.player);
            int flags = Fx.flags(client.player);
            int x = w - 150, y = h - (kat ? 82 : 50);
            DrawableHelper.fill(matrices, x - 4, y - 14, w - 3, h - 4, 0xB0100010);
            DrawableHelper.fill(matrices, x - 4, y - 14, w - 3, y - 13, 0xFFB0B0C0);
            client.textRenderer.drawWithShadow(matrices, kat ? "КАТАНА" : "ПУШКА", x, y - 11, 0xDDDDE8);
            line(client, matrices, x, y, kat ? "F  Рывок" : "F  Монеты " + Fx.cd[3] + "/9", Fx.cd[kat ? 0 : 2]);
            if (kat) {
                line(client, matrices, x, y + 12, "X  Шары", Fx.cd[1]);
                client.textRenderer.drawWithShadow(matrices, "G  Теневой siphon", x, y + 36, 0xFF6666);
                client.textRenderer.drawWithShadow(matrices, "X  Удерживать 3.5с: Разлом", x, y + 48, 0xAAAAAA);
                client.textRenderer.drawWithShadow(matrices, "Z  Тень: " + ((flags & 1) != 0 ? "ВКЛ" : "выкл"), x, y + 24,
                    (flags & 1) != 0 ? 0x66FF88 : 0xAAAAAA);
            }
            client.textRenderer.drawWithShadow(matrices, "ПКМ  Режим", x, y + (kat ? 60 : 12), 0xAAAAAA);
        });
    }

    private static void line(MinecraftClient client, net.minecraft.client.util.math.MatrixStack m, int x, int y, String name, int cd) {
        int color = cd <= 0 ? 0x66FF88 : cd < 30 ? 0xFFD84A : 0xFF5555;
        client.textRenderer.drawWithShadow(m, name + (cd > 0 ? "  " + (cd / 20 + 1) + "с" : "  ✔"), x, y, color);
    }

    private static void send(int action, int arg) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(action);
        buf.writeInt(arg);
        ClientPlayNetworking.send(DarkKatana.ACT, buf);
    }
}
