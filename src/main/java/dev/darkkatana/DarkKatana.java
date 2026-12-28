package dev.darkkatana;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.util.registry.Registry;

public class DarkKatana implements ModInitializer {
    public static final Identifier ACT = new Identifier("darkkatana", "act");
    public static final Identifier CONFIG = new Identifier("darkkatana", "config");
    public static final Identifier FX = new Identifier("darkkatana", "fx");
    public static final Item KATANA = new Item(new Item.Settings().group(ItemGroup.COMBAT).maxCount(1)
        .rarity(Rarity.EPIC).fireproof());

    /** The item starts in gun mode; right click switches. */
    public static boolean katanaMode(ItemStack stack) {
        return !stack.hasNbt() || !stack.getNbt().contains("katana") || stack.getNbt().getBoolean("katana");
    }

    @Override
    public void onInitialize() {
        Registry.register(Registry.ITEM, new Identifier("darkkatana", "katana"), KATANA);
        AttackBlockCallback.EVENT.register((player, world, hand, pos, side) ->
            player.getMainHandStack().isOf(KATANA) ? ActionResult.FAIL : ActionResult.PASS);
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
            player.getMainHandStack().isOf(KATANA) ? ActionResult.FAIL : ActionResult.PASS);
        ServerPlayNetworking.registerGlobalReceiver(ACT, (server, player, handler, buf, sender) -> {
            int action = buf.readInt(), arg = buf.readInt();
            server.execute(() -> Game.act(player, action, arg));
        });
        ServerPlayNetworking.registerGlobalReceiver(CONFIG, (server, player, handler, buf, sender) -> {
            float damage = buf.readFloat(), cooldown = buf.readFloat();
            server.execute(() -> {
                if (server.isDedicated() && !player.hasPermissionLevel(2)) return;
                if (damage >= 0 && damage <= 200 && cooldown >= 0 && cooldown <= 10) Game.configure(player, damage, cooldown);
            });
        });
        ServerTickEvents.END_SERVER_TICK.register(Game::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Game.leave(handler.player));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Game.stop());
    }
}
