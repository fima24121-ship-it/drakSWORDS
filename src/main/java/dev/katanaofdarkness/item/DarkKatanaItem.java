package dev.katanaofdarkness.item;
import dev.katanaofdarkness.combat.CombatController;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
public final class DarkKatanaItem extends Item {
    public DarkKatanaItem(Settings settings) { super(settings); }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        if (!world.isClient) CombatController.toggleWeaponMode(user);
        return TypedActionResult.success(user.getStackInHand(hand), world.isClient);
    }
}
