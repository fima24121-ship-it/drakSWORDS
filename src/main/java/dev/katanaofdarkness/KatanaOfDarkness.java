package dev.katanaofdarkness;

import dev.katanaofdarkness.combat.CombatController;
import dev.katanaofdarkness.item.DarkKatanaItem;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.registry.Registry;

public final class KatanaOfDarkness implements ModInitializer {
    public static final String MOD_ID = "darkkatana";
    public static final Identifier ACTION_PACKET = id("action");
    public static final Item KATANA = new DarkKatanaItem(new Item.Settings().group(ItemGroup.COMBAT).maxCount(1).fireproof());
    public static Identifier id(String path) { return new Identifier(MOD_ID, path); }
    @Override public void onInitialize() {
        Registry.register(Registry.ITEM, id("katana"), KATANA);
        ServerPlayNetworking.registerGlobalReceiver(ACTION_PACKET, (server, player, handler, buf, responseSender) -> {
            int action = buf.readVarInt(); int argument = buf.readVarInt();
            server.execute(() -> CombatController.handle(player, action, argument));
        });
        ServerTickEvents.END_SERVER_TICK.register(CombatController::tick);
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> player.getStackInHand(hand).isOf(KATANA) ? ActionResult.FAIL : ActionResult.PASS);
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> player.getStackInHand(hand).isOf(KATANA) ? ActionResult.FAIL : ActionResult.PASS);
    }
}
