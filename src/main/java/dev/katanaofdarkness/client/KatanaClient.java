package dev.katanaofdarkness.client;
import dev.katanaofdarkness.KatanaOfDarkness;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
public final class KatanaClient implements ClientModInitializer {
    private static KeyBinding shadow,dash,coin,siphon,ultimate;private boolean attackWasDown;private int xTicks;private boolean ultimateSent;
    @Override public void onInitializeClient(){shadow=key("key.darkkatana.shadow",GLFW.GLFW_KEY_Z);dash=key("key.darkkatana.dash",GLFW.GLFW_KEY_F);coin=key("key.darkkatana.coin",GLFW.GLFW_KEY_R);siphon=key("key.darkkatana.siphon",GLFW.GLFW_KEY_G);ultimate=key("key.darkkatana.ultimate",GLFW.GLFW_KEY_X);
        ClientTickEvents.END_CLIENT_TICK.register(client->{if(client.player==null||client.currentScreen!=null)return;while(shadow.wasPressed())send(0,0);while(dash.wasPressed())send(1,0);while(coin.wasPressed())send(2,0);while(siphon.wasPressed())send(4,0);boolean attack=client.options.attackKey.isPressed();if(attack&&!attackWasDown)send(5,0);attackWasDown=attack;if(ultimate.isPressed()){xTicks++;if(xTicks>=70&&!ultimateSent){send(6,0);ultimateSent=true;}}else{xTicks=0;ultimateSent=false;}});
    }
    private static KeyBinding key(String name,int code){return KeyBindingHelper.registerKeyBinding(new KeyBinding(name,InputUtil.Type.KEYSYM,code,"category.darkkatana"));}
    private static void send(int action,int argument){var b=PacketByteBufs.create();b.writeVarInt(action);b.writeVarInt(argument);ClientPlayNetworking.send(KatanaOfDarkness.ACTION_PACKET,b);}
}
